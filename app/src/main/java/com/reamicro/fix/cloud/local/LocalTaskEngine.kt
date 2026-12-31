package com.reamicro.fix.cloud.local

import com.reamicro.fix.cloud.root.RootNetworkInterruption
import com.reamicro.fix.reload.TaskCancellation
import org.json.JSONArray
import org.json.JSONObject

internal data class LocalTaskKey(val accountId: String, val taskType: String)

internal class LocalTaskEngine(
    private val store: LocalTaskRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val execute: ((String, JSONObject, JSONObject, JSONObject) -> CloudTaskLocalRunner.Outcome)? = null,
    private val onCompleted: (String, LocalTask, CloudTaskLocalRunner.Outcome) -> Unit = { _, _, _ -> },
    private val beforeExecute: (String, LocalTask, Int) -> Unit = { _, _, _ -> },
    private val onExecuting: (String, LocalTask, MerchantTransport, Int) -> Unit = { _, _, _, _ -> },
    private val onFinished: (String, LocalTask) -> Unit = { _, _ -> },
) {
    fun runDue(
        maxTasks: Int = 8, force: Boolean = false, requested: LocalTaskKey? = null,
        expectedAccountGeneration: String? = null,
        hostBatch: Boolean = false,
    ): List<LocalTaskRecord> {
        val results = mutableListOf<LocalTaskRecord>()
        val processed = mutableSetOf<LocalTaskKey>()
        if (Thread.currentThread().isInterrupted || !store.executionEnabled()) return results
        if (requested != null && expectedAccountGeneration != null &&
            store.accountGeneration(requested.accountId) != expectedAccountGeneration) return results
        val accountIds = store.accountIds().filter { requested == null || it == requested.accountId }
        while (results.size < maxTasks && !Thread.currentThread().isInterrupted && store.executionEnabled()) {
            val now = clock()
            val (key, task) = nextDue(accountIds, processed, hostBatch, requested, force, now) ?: break
            processed += key
            val accountGeneration = task.accountGeneration
            val current = store.get(key.accountId, task.taskType) ?: continue
            if (current.accountGeneration != accountGeneration || current.configUpdatedAt != task.configUpdatedAt ||
                current.enabled != task.enabled || current.requestPausedUntil > now ||
                (requested != null && expectedAccountGeneration != null && accountGeneration != expectedAccountGeneration)
            ) continue
            fun stillPresent() = store.get(key.accountId, task.taskType)?.accountGeneration == accountGeneration
            val stateInput = store.runtimeState(key.accountId, task.taskType)
            val retryAttempt = LocalTaskRetry.attempt(task, stateInput, now)
            val wait = if (requested != null || force) confirmedTaskWait(task, stateInput, now) else null
            if (wait != null && (requested == null || wait.observedReadSeconds == null)) continue
            val renewalOnly = task.renewsCourtyard && !hostBatch && !force && requested == null &&
                CourtyardCare.renewalOnly(task, stateInput, now)
            val localOutcome = when {
                // A manual check can report today's confirmed total without opening a network connection.
                wait?.observedReadSeconds != null -> AutoReadGoal.reached(stateInput, wait.observedReadSeconds, task.dailyReadGoalMinutes)
                task.taskType == CourtyardCare.TASK_TYPE && !task.renewsCourtyard -> CourtyardCare.deferredOutcome(stateInput, now)
                task.taskType == AutoReadTimeLock.TASK_TYPE && !task.randomReadDuration ->
                    AutoReadTimeLock.deferredOutcome(task.durationMinutes, stateInput, now)
                else -> null
            }
            val credentialResult = if (localOutcome == null) runCatching { store.token(key.accountId) } else Result.success("")
            val token = credentialResult.getOrDefault("")
            var stopAfterTask = false
            var cancelled = false
            try {
                var outcome = localOutcome ?: if (token.isBlank()) {
                    CloudTaskLocalRunner.Outcome("paused",
                        if (credentialResult.isFailure) "登录凭据无法解密，请重新导入该账号凭证" else "登录凭据缺失，请更新该账号凭证", stateInput)
                } else runCatching {
                    val active = TaskCancellation(checkActive = ::stillPresent, requestAllowed = {
                        val latest = store.get(key.accountId, task.taskType)
                        store.executionEnabled() && ((requested != null && !task.enabled) ||
                            latest?.enabled == true) && latest?.accountGeneration == accountGeneration &&
                            latest.configUpdatedAt == task.configUpdatedAt && latest.requestPausedUntil <= clock() &&
                            runCatching { store.token(key.accountId) == token }.getOrDefault(false)
                    })
                    try {
                        TaskCancellation.current()?.register(active::cancel).use {
                            active.run {
                                // Only actual business requests prepare the Root network.
                                if (!store.executionEnabled() || Thread.currentThread().isInterrupted) {
                                    throw InterruptedException("任务已停止，保留进度等待下次执行")
                                }
                                beforeExecute(key.accountId, task, retryAttempt)
                                active.check()
                                if (!store.executionEnabled() || Thread.currentThread().isInterrupted) {
                                    throw InterruptedException("任务已停止，保留进度等待下次执行")
                                }
                                fun running(transport: MerchantTransport) {
                                    runCatching { onExecuting(key.accountId, task, transport, retryAttempt) }
                                }
                                if (task.taskType != "traveling_merchant" || execute != null) running(MerchantTransport.NONE)
                                val credential = JSONObject().put("baseUrl", CloudTaskLocalRunner.REAMICRO_BASE_URL).put("token", token)
                                val request = localTaskRequest(task).apply {
                                    if (renewalOnly) put(CourtyardCare.RENEWAL_ONLY, true)
                                    if (hostBatch && task.taskType == CourtyardCare.TASK_TYPE) put(CourtyardCare.AT_LAUNCH, true)
                                    if (task.taskType == "yeshe_draw_card") {
                                        if (requested != null) put("manualDraw", true)
                                        else if (hostBatch || !task.drawAtCustomTime) put("drawRewardDate", AutoReadTimeLock.recordDate(now))
                                    }
                                    if (hostBatch && task.taskType == AutoReadTimeLock.TASK_TYPE) {
                                        put("hostReadOncePerDay", task.hostReadOncePerDay)
                                    }
                                }
                                if (execute != null) execute.invoke(task.taskType, stateInput, request, credential)
                                else CloudTaskLocalRunner.runTask(task.taskType, stateInput, request, credential, clock = clock, merchantRunning = ::running) { progress ->
                                    active.check()
                                    store.recordState(key.accountId, task.taskType, JSONObject(progress.toString())
                                        .put(LocalTaskRetry.KEY, retryAttempt)
                                        .put(LocalTaskRuntimeMerge.CONFIG_CONTEXT, task.configUpdatedAt)
                                        .put(LocalTaskRuntimeMerge.DRAW_CONTEXT, LocalTaskRuntimeMerge.drawScheduleContext(task))
                                        .put(LocalTaskRuntimeMerge.ACCOUNT_CONTEXT, accountGeneration))
                                }
                            }.also { active.check() }
                        }
                    } finally {
                        active.cancel()
                    }
                }.getOrElse {
                    stopAfterTask = it is InterruptedException || Thread.currentThread().isInterrupted ||
                        TaskCancellation.current()?.isCancelled == true || !store.executionEnabled()
                    cancelled = it is java.util.concurrent.CancellationException
                    // FileChannel.lock 不接受中断标记；只在提交本次进度期间暂时清除。
                    if (stopAfterTask) Thread.interrupted()
                    val saved = store.runtimeState(key.accountId, task.taskType)
                    if (it is RootNetworkInterruption && task.taskType == "traveling_merchant" &&
                        retryAttempt < LocalTaskRetry.LIMIT && !stopAfterTask
                    ) {
                        val delay = LocalTaskRetry.merchantQueryDelay(retryAttempt, it.routeChanged)
                        saved.put("nextRunAtOverride", clock() + delay)
                    }
                    if (LocalTaskRequests.pausesAccount(it)) {
                        CloudTaskLocalRunner.Outcome("paused", "阅微认证或限流 ${it.message}，本次任务已停止", saved, pauseAccount = true)
                    } else CloudTaskLocalRunner.Outcome("failed", it.message ?: "本地任务执行失败", saved,
                        notify = !stopAfterTask && !cancelled)
                }
                if (!stillPresent()) {
                    stopAfterTask = Thread.currentThread().isInterrupted ||
                        TaskCancellation.current()?.isCancelled == true
                    if (stopAfterTask) break
                    continue
                }
                if (Thread.currentThread().isInterrupted) {
                    stopAfterTask = true
                    Thread.interrupted()
                }
                if (stopAfterTask) {
                    outcome = outcome.copy(notify = false)
                } else if (requested != null && !outcome.notify && localOutcome == null && outcome.result != "failed") {
                    // A manual check should show its result even when background polls are silent.
                    outcome = outcome.copy(notify = true)
                }
                val finished = clock()
                val state = JSONObject(outcome.state.toString())
                if (outcome.pauseAccount) state.put(LocalTaskRequests.PAUSED_UNTIL, finished + LocalTaskRequests.PAUSE_MS)
                val override = state.optLong("nextRunAtOverride")
                state.remove("nextRunAtOverride")
                val pendingWish = task.taskType == "yeshe_draw_card" &&
                    state.optString(CloudTaskLocalRunner.KEY_WISH_PENDING_DATE) == AutoReadTimeLock.recordDate(finished)
                if (!stopAfterTask && !cancelled) {
                    outcome = LocalTaskRetry.complete(state, retryAttempt, outcome, pendingWish)
                }
                val stopped = LocalTaskRetry.stopped(state)
                val drawFinished = task.taskType == "yeshe_draw_card" && (outcome.result == "success" || pendingWish)
                val candidate = if (task.taskType == AutoReadTimeLock.TASK_TYPE && override <= 0L && outcome.result == "success") {
                    maxOf(AutoReadDuration.nextDailyAt(task, finished), wait?.until ?: 0L)
                } else if (drawFinished) {
                    if (task.drawAtCustomTime) nextDailyRunAt(task.timeOfDay, finished) else 0L
                } else nextLocalRunAt(task.taskType, task.timeOfDay, outcome.result, override, finished)
                val newDay = state.optInt(LocalTaskRetry.KEY) > 0 && LocalTaskRetry.crossesReset(task, now, candidate)
                if (newDay) state.put(LocalTaskRetry.KEY, 0)
                val next = if (stopped || newDay) {
                    if (task.taskType == CourtyardCare.TASK_TYPE) state.put(CourtyardCare.MATURITY_CHECK_AT, 0L)
                    LocalTaskRetry.nextCycle(task, now, hostBatch, renewalOnly)
                } else if (task.taskType == CourtyardCare.TASK_TYPE) {
                    val scheduled = if (localOutcome != null && !hostBatch) maxOf(candidate, task.nextRunAt) else candidate
                    val daily = nextDailyRunAt(task.timeOfDay, if (renewalOnly) now else finished)
                    val renewal = when {
                        hostBatch || !task.renewsCourtyard -> false
                        outcome.result == "success" -> override > 0L
                        // Retrying a failed daily sale must still include the care already due.
                        else -> renewalOnly || (CourtyardCare.hasPendingRenewal(task, state) &&
                            finished < CourtyardCare.dailyCareAt(task, finished))
                    }
                    val extra = renewal && scheduled < daily
                    if (!hostBatch) state.put(CourtyardCare.MATURITY_CHECK_AT, if (extra) scheduled else 0L)
                    when {
                        extra -> scheduled
                        outcome.result == "success" || renewal -> daily
                        else -> CourtyardCare.clampCareAt(scheduled, finished)
                    }
                } else if (outcome.result == "success" && (task.taskType == "yeshe_checkin" || task.taskType == "pawn")) {
                    // A manual run can complete today's task before its configured time.
                    confirmedTaskWait(task, state, finished)?.until ?: candidate
                } else AutoReadTimeLock.clampNextAt(task, state, candidate, finished)
                if (hostBatch) {
                    state.put(LocalTaskRequests.HOST_CHECK_AT, if (stopped || newDay) next else hostTaskCheckAt(task, outcome, candidate, finished))
                } else state.remove(LocalTaskRequests.HOST_CHECK_AT)
                state.put("nextRunAt", next)
                    .put("lastMessage", outcome.message).put("lastRunAt", finished)
                    .put(LocalTaskRuntimeMerge.DRAW_CONTEXT, LocalTaskRuntimeMerge.drawScheduleContext(task))
                    .put(LocalTaskRuntimeMerge.ACCOUNT_CONTEXT, accountGeneration)
                if (task.taskType == "yeshe_draw_card") state.put("drawPending", !drawFinished && !stopped && !newDay)
                    .put("drawScheduleVersion", LocalTaskRuntimeMerge.DRAW_SCHEDULE_VERSION)
                if (!hostBatch && task.taskType == CourtyardCare.TASK_TYPE) {
                    state.put(CourtyardCare.SCHEDULE_VERSION_KEY, CourtyardCare.SCHEDULE_VERSION)
                }
                val record = LocalTaskRecord(finished, task.taskType, outcome.result, outcome.message, outcome.detail.toString())
                store.recordExecution(key.accountId, task, state, record, outcome.notify)
                results += record
                if (!stopAfterTask) {
                    if (task.taskType == "yeshe_checkin") {
                        updateRewardDraw(key.accountId, store.taskSnapshots(key.accountId), hostBatch, finished)
                    }
                    runCatching { onCompleted(key.accountId, task, outcome) }
                }
                if (requested != null || stopAfterTask) break
            } finally {
                if (stillPresent()) runCatching { onFinished(key.accountId, task) }
                if (stopAfterTask) Thread.currentThread().interrupt()
            }
        }
        return results
    }

    private fun nextDue(
        accountIds: List<String>, processed: Set<LocalTaskKey>, hostBatch: Boolean,
        requested: LocalTaskKey?, force: Boolean, now: Long,
    ): Pair<LocalTaskKey, LocalTask>? {
        var selected: Pair<LocalTaskKey, LocalTask>? = null
        var priority = Long.MAX_VALUE
        for (accountId in accountIds) {
            // Read each account once. A migration or new reward can change its schedule during this pass.
            var snapshots = store.taskSnapshots(accountId)
            if (processed.isEmpty() && recoverTasks(accountId, snapshots, hostBatch, now)) {
                snapshots = store.taskSnapshots(accountId)
            }
            if (updateRewardDraw(accountId, snapshots, hostBatch, now)) {
                snapshots = store.taskSnapshots(accountId)
            }
            val checkin = snapshots.checkin()
            for ((task, state) in snapshots) {
                if (task.requestPausedUntil > now) continue
                val key = LocalTaskKey(accountId, task.taskType)
                if (key in processed) continue
                val ready = when {
                    hostBatch -> readyAtHostLaunch(task, state, checkin, now)
                    requested != null -> key == requested
                    !task.enabled -> false
                    force && !LocalTaskRetry.stopped(state) -> true
                    else -> nextLocalTaskAt(task, state, checkin, now)?.let { it <= now } == true
                }
                if (!ready) continue
                // The host must check today's lore before wishes and merchant blessings.
                val order = if (hostBatch) LocalTaskCredentials.taskTypes.indexOf(task.taskType).toLong() else task.nextRunAt
                if (selected == null || order < priority) {
                    selected = key to task
                    priority = order
                }
            }
        }
        return selected
    }

    private fun List<LocalTaskSnapshot>.checkin(): JSONObject =
        firstOrNull { it.task.taskType == "yeshe_checkin" }?.state ?: JSONObject()

    private fun recoverTasks(
        accountId: String, snapshots: List<LocalTaskSnapshot>, hostBatch: Boolean, now: Long,
    ): Boolean {
        var updated = false
        for ((task, runtime) in snapshots) {
            if (!task.enabled) continue
            val state = if (hostBatch) {
                recoveredAutomationState(task.taskType, runtime, now)
            } else {
                recoverDraw(task, runtime, snapshots, now)
                    ?: recoveredAutoReadSchedule(task, runtime, now)
                    ?: recoveredCourtyardSchedule(task, runtime, now)
                    ?: recoveredAutomationState(task.taskType, runtime, now)
            } ?: continue
            store.recordState(accountId, task.taskType, state
                .put(LocalTaskRuntimeMerge.CONFIG_CONTEXT, task.configUpdatedAt)
                .put(LocalTaskRuntimeMerge.DRAW_CONTEXT, LocalTaskRuntimeMerge.drawScheduleContext(task))
                .put(LocalTaskRuntimeMerge.ACCOUNT_CONTEXT, task.accountGeneration))
            updated = true
        }
        return updated
    }

    private fun recoverDraw(
        task: LocalTask, runtime: JSONObject, snapshots: List<LocalTaskSnapshot>, now: Long,
    ): JSONObject? {
        if (task.taskType != "yeshe_draw_card") return null
        val pending = runtime.optBoolean("drawPending")
        val initialize = LocalTaskRuntimeMerge.needsDrawTriggerInitialization(task, runtime)
        val valid = if (task.drawAtCustomTime) task.nextRunAt > 0L else task.nextRunAt == 0L
        if (!initialize && (pending || (valid &&
            runtime.optInt("drawScheduleVersion") >= LocalTaskRuntimeMerge.DRAW_SCHEDULE_VERSION))) return null
        val next = when {
            pending -> task.nextRunAt.takeIf { it > 0L } ?: (now + 60_000L)
            task.drawAtCustomTime -> task.nextRunAt.takeIf { it > 0L } ?: nextDailyRunAt(task.timeOfDay, now)
            else -> 0L
        }
        val state = JSONObject().put("drawScheduleVersion", LocalTaskRuntimeMerge.DRAW_SCHEDULE_VERSION)
            .put("nextRunAt", next)
        if (!initialize) return state
        // Changing the trigger waits for a new reward without replaying an old one.
        val checkin = snapshots.checkin()
        val oldReward = !pending && checkin.optString("claimCompletedDate") == AutoReadTimeLock.recordDate(now) &&
            checkin.optLong("claimCompletedAt") <= task.scheduleUpdatedAt
        return state.put(LocalTaskRuntimeMerge.DRAW_TRIGGER_CONTEXT, LocalTaskRuntimeMerge.drawScheduleContext(task))
            .put("drawPending", pending)
            .put("drawRewardLoreId", if (oldReward) checkin.optLong("claimLoreId") else runtime.optLong("drawRewardLoreId"))
    }

    private fun updateRewardDraw(
        accountId: String, snapshots: List<LocalTaskSnapshot>, hostBatch: Boolean, now: Long,
    ): Boolean {
        val (draw, state) = snapshots.firstOrNull { it.task.taskType == "yeshe_draw_card" } ?: return false
        if (!draw.enabled || (!hostBatch && draw.drawAtCustomTime)) return false
        val checkin = snapshots.checkin()
        // A retry inherited from a previous day or an old schedule needs a current reward.
        val pending = if (state.optBoolean("drawPending") && claimedLoreIdToday(checkin, now) <= 0L) {
            JSONObject().put("drawPending", false).put("nextRunAt", 0L)
        } else pendingRewardDrawState(checkin, state, now) ?: return false
        store.recordState(accountId, draw.taskType, pending
            .put(LocalTaskRuntimeMerge.CONFIG_CONTEXT, draw.configUpdatedAt)
            .put(LocalTaskRuntimeMerge.ACCOUNT_CONTEXT, draw.accountGeneration))
        return true
    }
}

internal fun localTaskRequest(task: LocalTask): JSONObject = JSONObject().apply {
    put("blessingType", task.blessingType)
    when (task.taskType) {
        "cloud_auto_read" -> {
            put("durationMinutes", task.durationMinutes)
            put(AutoReadDuration.RANDOM, task.randomReadDuration)
            put(AutoReadDuration.MIN, task.minReadDurationMinutes)
            put(AutoReadDuration.MAX, task.maxReadDurationMinutes)
            put(AutoReadGoal.ENABLED, task.stopAtReadGoal)
            put(AutoReadGoal.MINUTES, task.dailyReadGoalMinutes)
            if (task.books.isNotEmpty()) {
                put("books", task.books.toTaskBooksJson())
                put("bookLimit", task.books.size)
            }
        }
        "yeshe_draw_card" -> put("dailyLimit", task.dailyDrawLimit)
        "pawn" -> put("forbiddenPawnPropIds", JSONArray(task.forbiddenPawnPropIds.sorted()))
        CourtyardCare.TASK_TYPE -> {
            put(LocalTaskStore.KEY_COURTYARD_WATERING, task.courtyardWateringEnabled)
            put(LocalTaskStore.KEY_COURTYARD_FEEDING, task.courtyardFeedingEnabled)
            put(LocalTaskStore.KEY_COURTYARD_RENEW_FLOWERS, task.courtyardRenewFlowers)
            put(LocalTaskStore.KEY_COURTYARD_RENEW_FISH, task.courtyardRenewFish)
        }
        "traveling_merchant" -> {
            put("merchantAutoComplete", task.merchantAutoComplete)
            if (task.merchantCityCode.isNotBlank()) put("merchantCityCode", task.merchantCityCode)
            if (task.merchantPrincipal > 0L) put("merchantPrincipal", task.merchantPrincipal)
            put("merchantTransportId", task.merchantTransportId)
        }
    }
}

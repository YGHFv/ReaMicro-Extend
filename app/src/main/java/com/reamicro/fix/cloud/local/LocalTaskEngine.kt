package com.reamicro.fix.cloud.local

import org.json.JSONArray
import org.json.JSONObject
import com.reamicro.fix.reload.TaskCancellation

internal data class LocalTaskKey(val accountId: String, val taskType: String)

internal class LocalTaskEngine(
    private val store: LocalTaskRepository,
    private val clock: () -> Long = System::currentTimeMillis,
    private val execute: ((String, JSONObject, JSONObject, JSONObject) -> CloudTaskLocalRunner.Outcome)? = null,
    private val onCompleted: (String, LocalTask, CloudTaskLocalRunner.Outcome) -> Unit = { _, _, _ -> },
    private val beforeExecute: (String, LocalTask) -> Unit = { _, _ -> },
    private val onExecuting: (String, LocalTask, MerchantTransport) -> Unit = { _, _, _ -> },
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
        recoverTasks(accountIds, hostBatch)
        while (results.size < maxTasks && !Thread.currentThread().isInterrupted && store.executionEnabled()) {
            val now = clock()
            updateRewardDraws(accountIds, hostBatch, now)
            val candidates = accountIds.flatMap { accountId ->
                val generation = store.accountGeneration(accountId)
                store.list(accountId).map { Triple(LocalTaskKey(accountId, it.taskType), it, generation) }
            }.filter { (key, task) ->
                when {
                    key in processed || task.requestPausedUntil > now -> false
                    hostBatch -> store.readyAtHostLaunch(key.accountId, task, now)
                    requested != null -> key == requested
                    else -> task.enabled && (force || nextLocalTaskAt(
                        task, store.runtimeState(key.accountId, task.taskType), JSONObject(), now,
                    )?.let { it <= now } == true)
                }
            }
            val nextTask = if (hostBatch) {
                // Check today's lore before wishes and merchant blessings, regardless of old schedule times.
                candidates.minByOrNull { LocalTaskCredentials.taskTypes.indexOf(it.second.taskType) }
            } else candidates.minByOrNull { it.second.nextRunAt }
            val (key, task, accountGeneration) = nextTask ?: break
            processed += key
            if (store.accountGeneration(key.accountId) != accountGeneration ||
                (requested != null && expectedAccountGeneration != null && accountGeneration != expectedAccountGeneration)
            ) continue
            val stateInput = store.runtimeState(key.accountId, task.taskType)
            val wait = if (requested != null || force) confirmedTaskWait(task, stateInput, now) else null
            if (wait != null && (requested == null || wait.observedReadSeconds == null)) continue
            val maturity = stateInput.optLong(CourtyardCare.MATURITY_CHECK_AT)
            val renewalOnly = task.renewsCourtyard && !hostBatch && !force && requested == null &&
                maturity in 1L..now && now < nextDailyRunAt(task.timeOfDay, maturity - 1L)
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
            try {
                var outcome = localOutcome ?: if (token.isBlank()) {
                    CloudTaskLocalRunner.Outcome("paused",
                        if (credentialResult.isFailure) "登录凭据无法解密，请重新导入该账号凭证" else "登录凭据缺失，请更新该账号凭证", stateInput)
                } else runCatching {
                    val active = TaskCancellation(checkActive = {
                        store.get(key.accountId, task.taskType) != null &&
                            store.accountGeneration(key.accountId) == accountGeneration
                    }, requestAllowed = {
                        val current = store.get(key.accountId, task.taskType)
                        store.executionEnabled() && ((requested != null && !task.enabled) ||
                            current?.enabled == true) &&
                            current?.configUpdatedAt == task.configUpdatedAt && current.requestPausedUntil <= clock() &&
                            runCatching { store.token(key.accountId) == token }.getOrDefault(false)
                    })
                    try {
                        TaskCancellation.current()?.register(active::cancel).use {
                            active.run {
                                // Only actual business requests prepare the Root network.
                                if (!store.executionEnabled() || Thread.currentThread().isInterrupted) {
                                    throw InterruptedException("任务已停止，保留进度等待下次执行")
                                }
                                beforeExecute(key.accountId, task)
                                active.check()
                                if (!store.executionEnabled() || Thread.currentThread().isInterrupted) {
                                    throw InterruptedException("任务已停止，保留进度等待下次执行")
                                }
                                fun running(transport: MerchantTransport) {
                                    runCatching { onExecuting(key.accountId, task, transport) }
                                }
                                if (task.taskType != "traveling_merchant" || execute != null) running(MerchantTransport.NONE)
                                val credential = JSONObject().put("baseUrl", CloudTaskLocalRunner.REAMICRO_BASE_URL).put("token", token)
                                val request = localTaskRequest(task).apply {
                                    if (renewalOnly) put(CourtyardCare.RENEWAL_ONLY, true)
                                    if (hostBatch && task.taskType == CourtyardCare.TASK_TYPE) put(CourtyardCare.AT_LAUNCH, true)
                                    if (task.taskType == "yeshe_draw_card" && requested == null && (hostBatch || !task.drawAtCustomTime)) {
                                        put("drawRewardDate", AutoReadTimeLock.recordDate(now))
                                    }
                                    if (task.taskType == "traveling_merchant" && task.blessingType.isNotBlank()) {
                                        val lore = store.runtimeState(key.accountId, "yeshe_checkin")
                                        val loreId = lore.opt("claimLoreId")?.toString()?.toLongOrNull() ?: 0L
                                        if (loreId > 0L) {
                                            put("merchantLoreDate", lore.optString("lastCheckinDate"))
                                        }
                                    }
                                    if (hostBatch && task.taskType == AutoReadTimeLock.TASK_TYPE) {
                                        put("hostReadOncePerDay", task.hostReadOncePerDay)
                                    }
                                }
                                if (execute != null) execute.invoke(task.taskType, stateInput, request, credential)
                                else CloudTaskLocalRunner.runTask(task.taskType, stateInput, request, credential, clock = clock, merchantRunning = ::running) { progress ->
                                    active.check()
                                    store.recordState(key.accountId, task.taskType, JSONObject(progress.toString())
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
                    // FileChannel.lock 不接受中断标记；只在提交本次进度期间暂时清除。
                    if (stopAfterTask) Thread.interrupted()
                    val saved = store.runtimeState(key.accountId, task.taskType)
                    if (LocalTaskRequests.pausesAccount(it)) {
                        CloudTaskLocalRunner.Outcome("paused", "阅微认证或限流 ${it.message}，本次任务已停止", saved, pauseAccount = true)
                    } else CloudTaskLocalRunner.Outcome("failed", it.message ?: "本地任务执行失败", saved,
                        notify = !stopAfterTask && it !is java.util.concurrent.CancellationException)
                }
                if (store.get(key.accountId, task.taskType) == null ||
                    store.accountGeneration(key.accountId) != accountGeneration
                ) {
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
                val candidate = if (task.taskType == AutoReadTimeLock.TASK_TYPE && override <= 0L && outcome.result == "success") {
                    maxOf(AutoReadDuration.nextDailyAt(task, finished), wait?.until ?: 0L)
                } else if (task.taskType == "yeshe_draw_card" && !task.drawAtCustomTime && outcome.result == "success") {
                    0L
                } else nextLocalRunAt(task.taskType, task.timeOfDay, outcome.result, override, finished)
                if (hostBatch) {
                    state.put(LocalTaskRequests.HOST_CHECK_AT, hostTaskCheckAt(task, outcome, candidate, finished))
                } else state.remove(LocalTaskRequests.HOST_CHECK_AT)
                val next = if (task.taskType == CourtyardCare.TASK_TYPE) {
                    val scheduled = if (localOutcome != null && !hostBatch) maxOf(candidate, task.nextRunAt) else candidate
                    val daily = nextDailyRunAt(task.timeOfDay, if (renewalOnly) now else finished)
                    val renewal = when {
                        hostBatch || !task.renewsCourtyard -> false
                        outcome.result == "success" -> override > 0L
                        else -> renewalOnly || CourtyardCare.hasPendingRenewal(task, state)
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
                state.put("nextRunAt", next)
                    .put("lastMessage", outcome.message).put("lastRunAt", finished)
                    .put(LocalTaskRuntimeMerge.DRAW_CONTEXT, LocalTaskRuntimeMerge.drawScheduleContext(task))
                    .put(LocalTaskRuntimeMerge.ACCOUNT_CONTEXT, accountGeneration)
                if (task.taskType == "yeshe_draw_card") state.put("drawPending", outcome.result != "success")
                    .put("drawScheduleVersion", LocalTaskRuntimeMerge.DRAW_SCHEDULE_VERSION)
                if (!hostBatch && task.taskType == CourtyardCare.TASK_TYPE) {
                    state.put(CourtyardCare.SCHEDULE_VERSION_KEY, CourtyardCare.SCHEDULE_VERSION)
                }
                val record = LocalTaskRecord(finished, task.taskType, outcome.result, outcome.message, outcome.detail.toString())
                store.recordExecution(key.accountId, task, state, record, outcome.notify)
                results += record
                if (!stopAfterTask) {
                    updateRewardDraws(listOf(key.accountId), hostBatch, finished)
                    runCatching { onCompleted(key.accountId, task, outcome) }
                }
                if (requested != null || stopAfterTask) break
            } finally {
                if (store.get(key.accountId, task.taskType) != null &&
                    store.accountGeneration(key.accountId) == accountGeneration) runCatching { onFinished(key.accountId, task) }
                if (stopAfterTask) Thread.currentThread().interrupt()
            }
        }
        return results
    }

    private fun recoverTasks(accountIds: List<String>, hostBatch: Boolean) {
        for (accountId in accountIds) {
            val generation = store.accountGeneration(accountId)
            for (task in store.list(accountId).filter { it.enabled }) {
                val runtime = store.runtimeState(accountId, task.taskType)
                val state = if (!hostBatch && LocalTaskRuntimeMerge.needsDrawTriggerInitialization(task, runtime)) {
                    val checkin = store.runtimeState(accountId, "yeshe_checkin")
                    val pending = runtime.optBoolean("drawPending")
                    // Enabling or changing the trigger waits for a new reward, without replaying an old one.
                    JSONObject().put(LocalTaskRuntimeMerge.DRAW_TRIGGER_CONTEXT, LocalTaskRuntimeMerge.drawScheduleContext(task))
                        .put("drawScheduleVersion", LocalTaskRuntimeMerge.DRAW_SCHEDULE_VERSION)
                        .put("drawPending", pending)
                        .put("drawRewardLoreId", checkin.optLong("claimLoreId")
                            .takeIf { !pending && checkin.optString("claimCompletedDate") == AutoReadTimeLock.recordDate(clock()) &&
                                checkin.optLong("claimCompletedAt") <= task.scheduleUpdatedAt }
                            ?: runtime.optLong("drawRewardLoreId"))
                        .put("nextRunAt", if (pending) task.nextRunAt.takeIf { it > 0L } ?: (clock() + 60_000L)
                        else if (task.drawAtCustomTime) {
                            task.nextRunAt.takeIf { it > 0L } ?: nextDailyRunAt(task.timeOfDay, clock())
                        } else 0L)
                } else if (!hostBatch && task.taskType == "yeshe_draw_card" && !runtime.optBoolean("drawPending") &&
                    (runtime.optInt("drawScheduleVersion") < LocalTaskRuntimeMerge.DRAW_SCHEDULE_VERSION ||
                        (if (task.drawAtCustomTime) task.nextRunAt <= 0L else task.nextRunAt != 0L))) {
                    JSONObject().put("drawScheduleVersion", LocalTaskRuntimeMerge.DRAW_SCHEDULE_VERSION)
                        .put("nextRunAt", if (task.drawAtCustomTime) {
                            task.nextRunAt.takeIf { it > 0L } ?: nextDailyRunAt(task.timeOfDay, clock())
                        } else 0L)
                } else if (!hostBatch) {
                    recoveredAutoReadSchedule(task, runtime, clock())
                        ?: recoveredCourtyardSchedule(task, runtime, clock())
                        ?: recoveredAutomationState(task.taskType, runtime, clock())
                        ?: continue
                } else {
                    recoveredAutomationState(task.taskType, runtime, clock()) ?: continue
                }
                store.recordState(accountId, task.taskType, state
                    .put(LocalTaskRuntimeMerge.CONFIG_CONTEXT, task.configUpdatedAt)
                    .put(LocalTaskRuntimeMerge.DRAW_CONTEXT, LocalTaskRuntimeMerge.drawScheduleContext(task))
                    .put(LocalTaskRuntimeMerge.ACCOUNT_CONTEXT, generation))
            }
        }
    }

    private fun updateRewardDraws(accountIds: List<String>, hostBatch: Boolean, now: Long) {
        for (accountId in accountIds) {
            val generation = store.accountGeneration(accountId)
            val draw = store.get(accountId, "yeshe_draw_card")?.takeIf { it.enabled && (hostBatch || !it.drawAtCustomTime) } ?: continue
            val checkin = store.runtimeState(accountId, "yeshe_checkin")
            val state = store.runtimeState(accountId, draw.taskType)
            // A retry inherited from a previous day or an old schedule needs a current reward.
            val pending = if (state.optBoolean("drawPending") && claimedLoreIdToday(checkin, now) <= 0L) {
                JSONObject().put("drawPending", false).put("nextRunAt", 0L)
            } else pendingRewardDrawState(checkin, state, now) ?: continue
            store.recordState(accountId, draw.taskType, pending
                .put(LocalTaskRuntimeMerge.CONFIG_CONTEXT, draw.configUpdatedAt)
                .put(LocalTaskRuntimeMerge.ACCOUNT_CONTEXT, generation))
        }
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
                put("books", JSONArray(task.books.map { JSONObject().put("bookId", it.bookId).put("name", it.name) }))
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

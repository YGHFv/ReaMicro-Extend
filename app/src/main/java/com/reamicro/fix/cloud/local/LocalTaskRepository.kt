package com.reamicro.fix.cloud.local

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

private val taskZone = ZoneId.of("Asia/Shanghai")

data class LocalTaskSnapshot(val task: LocalTask, val state: JSONObject)

interface LocalTaskRepository {
    fun accountIds(): List<String>
    fun list(accountId: String): List<LocalTask>
    fun get(accountId: String, taskType: String): LocalTask? =
        list(accountId).firstOrNull { it.taskType == taskType }?.copy(accountGeneration = accountGeneration(accountId))
    fun taskSnapshots(accountId: String): List<LocalTaskSnapshot> {
        val generation = accountGeneration(accountId)
        return list(accountId).map { task ->
            LocalTaskSnapshot(task.copy(accountGeneration = generation), runtimeState(accountId, task.taskType))
        }
    }
    fun token(accountId: String): String
    fun accountGeneration(accountId: String): String = ""
    fun runtimeState(accountId: String, taskType: String): JSONObject
    fun recordState(accountId: String, taskType: String, state: JSONObject)
    fun recordExecution(accountId: String, task: LocalTask, state: JSONObject, record: LocalTaskRecord, notify: Boolean = true)
    fun executionEnabled(): Boolean = true
}

internal inline fun <T> JSONObject.mapLocalTasks(transform: (LocalTask, JSONObject) -> T): List<T> {
    val tasks = optJSONObject("tasks") ?: return emptyList()
    val pausedUntil = accountRequestPauseUntil()
    val generation = optString("accountGeneration")
    val result = ArrayList<T>(tasks.length())
    for (type in tasks.keys()) {
        val raw = tasks.optJSONObject(type) ?: continue
        result.add(transform(localTaskFromJson(type, raw, pausedUntil, generation), raw))
    }
    return result
}

internal fun JSONObject.localTask(taskType: String): LocalTask? {
    val raw = optJSONObject("tasks")?.optJSONObject(taskType) ?: return null
    return localTaskFromJson(taskType, raw, accountRequestPauseUntil(), optString("accountGeneration"))
}

internal fun localTaskFromJson(
    taskType: String, obj: JSONObject, pausedUntil: Long = 0L, accountGeneration: String = "",
): LocalTask {
    val duration = obj.optInt("durationMinutes", 30).coerceIn(1, 720)
    val randomDuration = obj.optBoolean(AutoReadDuration.RANDOM)
    fun readBound(key: String): Int = if (!obj.has(key)) duration
        else (obj.opt(key) as? Number)?.toString()?.toIntOrNull() ?: 0
    val minDuration = readBound(AutoReadDuration.MIN)
    val maxDuration = readBound(AutoReadDuration.MAX)
    return LocalTask(
        taskType = taskType,
        enabled = obj.optBoolean("enabled", false),
        timeOfDay = obj.optString("timeOfDay", "00:05").ifBlank { "00:05" }.let {
            when {
                taskType == CourtyardCare.TASK_TYPE -> CourtyardCare.safeTime(it)
                taskType == AutoReadTimeLock.TASK_TYPE && !randomDuration -> AutoReadTimeLock.safeTime(it, duration)
                else -> it
            }
        },
        durationMinutes = duration,
        randomReadDuration = randomDuration,
        minReadDurationMinutes = minDuration,
        maxReadDurationMinutes = maxDuration,
        stopAtReadGoal = obj.optBoolean(AutoReadGoal.ENABLED),
        dailyReadGoalMinutes = if (obj.has(AutoReadGoal.MINUTES)) readBound(AutoReadGoal.MINUTES) else AutoReadGoal.DEFAULT_MINUTES,
        dailyDrawLimit = obj.optInt("dailyLimit", 3).coerceIn(0, 20),
        drawAtCustomTime = obj.optBoolean("drawAtCustomTime", false),
        hostReadOncePerDay = obj.optBoolean("hostReadOncePerDay", true),
        courtyardWateringEnabled = obj.opt(LocalTaskStore.KEY_COURTYARD_WATERING) == true,
        courtyardFeedingEnabled = obj.opt(LocalTaskStore.KEY_COURTYARD_FEEDING) == true,
        courtyardRenewFlowers = obj.opt(LocalTaskStore.KEY_COURTYARD_RENEW_FLOWERS) == true,
        courtyardRenewFish = obj.opt(LocalTaskStore.KEY_COURTYARD_RENEW_FISH) == true,
        courtyardFlowerMatureAt = obj.optLong(CourtyardCare.FLOWER_MATURE_AT),
        courtyardFishMatureAt = obj.optLong(CourtyardCare.FISH_MATURE_AT),
        books = obj.optJSONArray("books")?.taskBooks().orEmpty(),
        merchantAutoComplete = obj.optBoolean("merchantAutoComplete", false),
        merchantCityCode = obj.optString("merchantCityCode"),
        merchantPrincipal = obj.optLong("merchantPrincipal", 0L).coerceAtLeast(0L),
        merchantTransportId = obj.optLong("merchantTransportId", 0L).coerceAtLeast(0L),
        merchantTransportType = obj.optString(MerchantTransport.TYPE),
        merchantTransportRental = obj.optBoolean(MerchantTransport.IS_RENTAL),

        forbiddenPawnPropIds = localPawnProtectionIds(obj),
        blessingType = obj.optString("blessingType").trim().uppercase(),
        nextRunAt = obj.optLong("nextRunAt", 0L),
        lastMessage = obj.optString("lastMessage"),
        lastRunAt = obj.optLong("lastRunAt", 0L),
        configUpdatedAt = obj.optLong("configUpdatedAt", 0L),
        accountGeneration = accountGeneration,
        scheduleUpdatedAt = obj.optLong(LocalTaskRuntimeMerge.SCHEDULE_UPDATED_AT),
        requestPausedUntil = pausedUntil,
    )
}

internal fun localPawnProtectionIds(config: JSONObject): Set<String> {
    val array = config.optJSONArray(LocalTaskStore.KEY_FORBIDDEN_PAWN_PROP_IDS)
        ?: return CloudTaskLocalRunner.PROHIBITED_PAWN_PROP_HINTS.keys
    val selected = (0 until array.length()).mapNotNull { index ->
        array.optString(index).trim().takeIf { it.isNotEmpty() }
    }.toSet()
    // Only the unchanged old default expands. New saves record a version so an explicit opt-out persists.
    val legacyDefault = setOf("11", "12", "13", "14", "15", "16", "17", "18", "name:青圭")
    return if (config.optInt(LocalTaskStore.KEY_PAWN_PROTECTION_VERSION) < 1 && selected == legacyDefault) {
        CloudTaskLocalRunner.PROHIBITED_PAWN_PROP_HINTS.keys
    } else selected
}

/** Compose and Root task switches own the full workflow; host preferences stay independent. */
internal fun normalizeModuleMerchantConfig(account: JSONObject): JSONObject = account.apply {
    optJSONObject("tasks")?.optJSONObject("traveling_merchant")?.put("merchantAutoComplete", true)
}

internal fun applyLocalTaskExecution(
    current: JSONObject, task: LocalTask, state: JSONObject, now: Long = System.currentTimeMillis(),
) {
    LocalTaskRuntimeMerge.complete(current, task.configUpdatedAt, state, now)
    if (task.taskType == "traveling_merchant" && state.optLong(LocalTaskStore.KEY_LAST_RUN_AT) >= current.optLong(LocalTaskStore.KEY_LAST_RUN_AT)) {
        MerchantTransport.applyRestore(current, state, task)
    }
}

internal fun appendLocalTaskRecord(root: JSONObject, record: LocalTaskRecord) {
    val records = root.optJSONArray("records") ?: JSONArray()
    records.put(JSONObject().put("at", record.at).put("taskType", record.taskType)
        .put("result", record.result).put("message", record.message).put("detail", record.detail))
    val trimmed = JSONArray()
    for (index in (records.length() - LocalTaskStore.MAX_RECORDS).coerceAtLeast(0) until records.length()) {
        trimmed.put(records.get(index))
    }
    root.put("records", trimmed)
}

internal fun localTaskRuntimeState(task: JSONObject, copyNested: Boolean = false): JSONObject = JSONObject().apply {
    for (key in task.keys()) {
        val value = when {
            key in LocalTaskStore.RUNTIME_STATE_KEYS -> task.get(key)
            key == MerchantTransport.BEFORE_RENTAL -> task.optJSONObject(key) ?: continue
            else -> continue
        }
        // Root keeps the parsed account under a file lock. No mutable child may escape it.
        put(key, when {
            copyNested && value is JSONObject -> JSONObject(value.toString())
            copyNested && value is JSONArray -> JSONArray(value.toString())
            else -> value
        })
    }
}

internal fun claimedLoreIdToday(checkin: JSONObject, now: Long): Long {
    val today = AutoReadTimeLock.recordDate(now)
    val loreDate = checkin.optString("lastCheckinDate")
    if (checkin.optString("claimCompletedDate") != today || (loreDate.isNotBlank() && loreDate != today)) return 0L
    return checkin.optLong("claimLoreId")
}

internal fun pendingRewardDrawState(checkin: JSONObject, draw: JSONObject, now: Long): JSONObject? {
    val loreId = claimedLoreIdToday(checkin, now)
    if (loreId <= 0L || draw.optLong("drawRewardLoreId") == loreId) return null
    return JSONObject().put("drawRewardLoreId", loreId).put("drawPending", true).put("nextRunAt", now)
        .put(LocalTaskRetry.KEY, 0)
}

internal fun localTaskClaimCompletedAt(previous: JSONObject, previouslyClaimed: Boolean, claimed: Boolean, serverAt: Long, now: Long): Long {
    if (!claimed) return 0L
    if (previouslyClaimed) {
        // Re-querying an already claimed reward is not a new reward event, including legacy records without a timestamp.
        return previous.optLong("claimCompletedAt")
    }
    return serverAt.takeIf { it > 0L } ?: now
}

/** Only the standalone schedule uses the configured daily time; host batches run at launch. */
internal fun recoveredCourtyardSchedule(task: LocalTask, state: JSONObject, now: Long): JSONObject? {
    if (task.taskType != CourtyardCare.TASK_TYPE || !task.enabled || LocalTaskRetry.stopped(state)) return null
    val version = state.optInt(CourtyardCare.SCHEDULE_VERSION_KEY)
    val migrating = version < CourtyardCare.SCHEDULE_VERSION
    val oldCheck = state.optLong(CourtyardCare.MATURITY_CHECK_AT)
    // Only legacy runs lack a retry decision. A failed lookup already has its own next deadline.
    val needsTimes = !state.has(LocalTaskRetry.KEY) && !state.has(CourtyardCare.FLOWER_MATURE_AT) &&
        !state.has(CourtyardCare.FISH_MATURE_AT) && task.lastRunAt > 0L && oldCheck <= 0L
    // Version 1 rounded overnight maturity to 06:00, sometimes merging it with the daily run.
    val knownMaturity = (task.courtyardRenewFlowers && task.courtyardFlowerMatureAt > 0L) ||
        (task.courtyardRenewFish && task.courtyardFishMatureAt > 0L)
    val planMaturity = task.renewsCourtyard &&
        (task.configUpdatedAt > task.lastRunAt || needsTimes || (migrating && knownMaturity))
    if (!migrating && !planMaturity) return null
    val retryDelay = task.nextRunAt - task.lastRunAt
    val pending = CourtyardCare.hasPendingWork(state)
    val retry = task.lastRunAt > 0L && oldCheck != task.nextRunAt && retryDelay in
        setOf(CloudTaskLocalRunner.TASK_RETRY_INTERVAL_MS, 3_600_000L)
    val next = when {
        task.nextRunAt <= 0L -> nextDailyRunAt(CourtyardCare.safeTime(task.timeOfDay), now)
        version >= 1 || pending || retry -> task.nextRunAt
        else -> {
            // Keep the intended day so an already missed daily run remains due after upgrading.
            val start = Instant.ofEpochMilli(task.nextRunAt).atZone(taskZone)
                .toLocalDate().atStartOfDay(taskZone).toInstant().toEpochMilli()
            nextDailyRunAt(CourtyardCare.safeTime(task.timeOfDay), start - 1L)
        }
    }
    val scheduled = CourtyardCare.scheduledAt(task, state, next, now)
    if (planMaturity && !retry && scheduled > now && (!pending || knownMaturity)) {
        CourtyardCare.planMaturity(task, state, scheduled, now)?.let { return it }
    }
    if (!migrating) return null
    return JSONObject().put(LocalTaskStore.KEY_NEXT_RUN_AT, scheduled)
        .put(CourtyardCare.SCHEDULE_VERSION_KEY, CourtyardCare.SCHEDULE_VERSION)
}

internal fun nextLocalTaskAt(task: LocalTask, state: JSONObject, checkin: JSONObject, now: Long): Long? {
    if (!task.enabled) return null
    val scheduled = scheduledTaskAt(task, state, checkin, now) ?: return null
    val wait = confirmedTaskWait(task, state, now)
    return maxOf(scheduled, task.requestPausedUntil, wait?.until ?: 0L)
}

private fun scheduledTaskAt(task: LocalTask, state: JSONObject, checkin: JSONObject, now: Long): Long? {
    // A delayed retry may wake several days later. Use the plan for the day of wake-up.
    if (state.optInt(LocalTaskRetry.KEY) != 0 && task.lastRunAt > 0L &&
        (task.taskType != "yeshe_draw_card" || task.drawAtCustomTime) &&
        LocalTaskRetry.crossesReset(task, task.lastRunAt, now)) {
        val today = Instant.ofEpochMilli(now).atZone(taskZone).toLocalDate().atStartOfDay(taskZone)
        return maxOf(task.nextRunAt, LocalTaskRetry.dailyAt(task, today.toInstant().toEpochMilli()))
    }
    if (LocalTaskRetry.stopped(state) && task.taskType != "yeshe_draw_card") {
        if (task.taskType == "traveling_merchant") return null
        return task.nextRunAt.takeIf { it > 0L }
    }
    if (task.taskType == CourtyardCare.TASK_TYPE && task.nextRunAt <= 0L &&
        state.optInt(CourtyardCare.SCHEDULE_VERSION_KEY) < CourtyardCare.SCHEDULE_VERSION) return now
    if (task.taskType == "yeshe_draw_card") {
        if (LocalTaskRuntimeMerge.needsDrawTriggerInitialization(task, state)) return now
        if (!task.drawAtCustomTime) {
            if (pendingRewardDrawState(checkin, state, now) != null) return now
            if (!state.optBoolean("drawPending")) return null
        }
        // Wake once to persist the legacy schedule; recomputing a future time on every read skips its first run.
        if (!state.optBoolean("drawPending") && task.nextRunAt <= 0L) return now
    }
    val autoReadRecovery = recoveredAutoReadSchedule(task, state, now)
    if (autoReadRecovery != null) {
        return autoReadRecovery.optLong(LocalTaskStore.KEY_NEXT_RUN_AT).coerceAtLeast(1L)
    }
    val next = task.nextRunAt.coerceAtLeast(1L)
    if (task.taskType == CourtyardCare.TASK_TYPE) {
        return recoveredCourtyardSchedule(task, state, now)?.getLong(LocalTaskStore.KEY_NEXT_RUN_AT)
            ?: CourtyardCare.scheduledAt(task, state, next, now)
    }
    return AutoReadTimeLock.clampNextAt(task, state, next, now)
}

internal fun mergeLocalTaskSnapshot(current: JSONObject?, incoming: JSONObject): JSONObject =
    LocalTaskRuntimeMerge.snapshot(current, incoming)

/** Root snapshots can update an imported account, but cannot recreate it after deletion. */
internal fun applyExistingLocalTaskAccountSnapshot(current: JSONObject?, incoming: JSONObject) {
    if (current == null || current.optString("accountGeneration") != incoming.optString("accountGeneration")) return
    val tasks = incoming.optJSONObject("tasks") ?: return
    val existing = current.optJSONObject("tasks") ?: JSONObject().also { current.put("tasks", it) }
    tasks.keys().forEach { type ->
        val task = tasks.optJSONObject(type) ?: return@forEach
        existing.put(type, mergeLocalTaskSnapshot(existing.optJSONObject(type), task))
    }
    applyLocalTaskRecordsSnapshot(current, incoming)
}

internal fun localTaskAccountStateCurrent(account: JSONObject, state: JSONObject): Boolean =
    !state.has(LocalTaskRuntimeMerge.ACCOUNT_CONTEXT) ||
        state.optString(LocalTaskRuntimeMerge.ACCOUNT_CONTEXT) == account.optString("accountGeneration")

internal fun rescheduleLocalTasks(store: LocalTaskRepository, now: Long): Int {
    var updated = 0
    for (accountId in store.accountIds()) {
        val snapshots = store.taskSnapshots(accountId)
        val checkin = snapshots.firstOrNull { it.task.taskType == "yeshe_checkin" }?.state ?: JSONObject()
        for ((task, state) in snapshots) {
            val generation = task.accountGeneration
            if (LocalTaskRetry.stopped(state)) continue
            val autoReadRecovery = recoveredAutoReadSchedule(task, state, now)
            if (autoReadRecovery != null) {
                store.recordState(accountId, task.taskType, autoReadRecovery
                    .put(LocalTaskRuntimeMerge.CONFIG_CONTEXT, task.configUpdatedAt)
                    .put(LocalTaskRuntimeMerge.ACCOUNT_CONTEXT, generation))
                updated++
                continue
            }
            val courtyardRecovery = recoveredCourtyardSchedule(task, state, now)
            val effectiveNext = courtyardRecovery?.getLong(LocalTaskStore.KEY_NEXT_RUN_AT)
                ?: nextLocalTaskAt(task, state, checkin, now) ?: continue
            val pendingClaim = if (task.taskType == "yeshe_checkin" &&
                state.optString("claimCompletedDate").isBlank()
            ) state.optLong("claimDueAt") else 0L
            val candidate = if (task.taskType == "yeshe_draw_card" &&
                (state.optBoolean("drawPending") || !task.drawAtCustomTime)) {
                effectiveNext.coerceAtLeast(now)
            } else if (task.taskType == CourtyardCare.TASK_TYPE) {
                if (effectiveNext <= now) now + 60_000L else effectiveNext
            } else if (task.taskType == AutoReadTimeLock.TASK_TYPE) {
                val daily = AutoReadDuration.nextDailyAt(task, now)
                minOf(task.nextRunAt.takeIf { it > 0L } ?: daily, daily).coerceAtLeast(now)
            } else rescheduledNextRunAt(task.taskType, task.timeOfDay, task.nextRunAt.takeIf { it > 0L }, now, pendingClaim)
            val next = if (task.taskType == CourtyardCare.TASK_TYPE) {
                val plan = courtyardRecovery?.takeIf { it.has(CourtyardCare.MATURITY_CHECK_AT) } ?: state
                CourtyardCare.scheduledAt(task, plan, candidate, now)
            } else maxOf(AutoReadTimeLock.clampNextAt(task, state, candidate, now),
                confirmedTaskWait(task, state, now)?.until ?: 0L)
            if (next == task.nextRunAt && courtyardRecovery == null) continue
            store.recordState(accountId, task.taskType, (courtyardRecovery ?: JSONObject()).put("nextRunAt", next)
                .put(LocalTaskRuntimeMerge.CONFIG_CONTEXT, task.configUpdatedAt)
                .put(LocalTaskRuntimeMerge.ACCOUNT_CONTEXT, generation))
            updated++
        }
    }
    return updated
}

// Keep today and the previous six task days. Expiry must not advance a user's manual clear marker.
internal fun expiredTaskRecordsThrough(now: Long = System.currentTimeMillis()): Long =
    Instant.ofEpochMilli(now).atZone(taskZone).toLocalDate().minusDays(6)
        .atStartOfDay(taskZone).toInstant().toEpochMilli() - 1L

internal fun pruneLocalTaskRecords(account: JSONObject, through: Long = expiredTaskRecordsThrough()): Boolean {
    val records = account.optJSONArray("records") ?: return false
    if ((0 until records.length()).all { (records.optJSONObject(it)?.optLong("at") ?: 0L) > through }) return false
    val remaining = JSONArray()
    for (index in 0 until records.length()) {
        val record = records.optJSONObject(index) ?: continue
        if (record.optLong("at") > through) remaining.put(record)
    }
    account.put("records", remaining)
    return true
}

internal fun clearLocalTaskRecordsBefore(account: JSONObject, clearedAt: Long) {
    if (clearedAt <= account.optLong("recordsClearedAt")) return
    account.put("recordsClearedAt", clearedAt)
    pruneLocalTaskRecords(account, clearedAt)
}

internal fun applyLocalTaskRecordsSnapshot(current: JSONObject, incoming: JSONObject) {
    val restoredAt = current.optLong(LocalTaskAccountBundle.RECORDS_IMPORTED_AT)
    val restoredHistory = if ((restoredAt > 0L || incoming.optBoolean("recordsMerge")) && incoming.optJSONArray("records") != null) {
        // Apply new tombstones to the already restored baseline independently of raw module history.
        JSONObject(current.toString()).also { baseline ->
            val deletionOnly = JSONObject(incoming.toString()).apply { remove("records") }
            applyLocalTaskRecordDeletionsSnapshot(baseline, deletionOnly)
        }.optJSONArray("records")
    } else null
    val incomingClear = incoming.optLong("recordsClearedAt").takeIf { restoredAt <= 0L || it >= restoredAt } ?: 0L
    val clearedAt = maxOf(current.optLong("recordsClearedAt"), incomingClear)
    applyLocalTaskRecordDeletionsSnapshot(current, incoming)
    if (restoredHistory != null) current.put("records", mergeRestoredLocalTaskRecords(
        restoredHistory, current.optJSONArray("records") ?: JSONArray(), restoredAt,
    ))
    current.remove("recordsClearedAt")
    clearLocalTaskRecordsBefore(current, clearedAt)
}

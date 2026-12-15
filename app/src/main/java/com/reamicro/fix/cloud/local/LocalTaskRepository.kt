package com.reamicro.fix.cloud.local

import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId

interface LocalTaskRepository {
    fun accountIds(): List<String>
    fun list(accountId: String): List<LocalTask>
    fun get(accountId: String, taskType: String): LocalTask? = list(accountId).firstOrNull { it.taskType == taskType }
    fun token(accountId: String): String
    fun accountGeneration(accountId: String): String = ""
    fun runtimeState(accountId: String, taskType: String): JSONObject
    fun recordState(accountId: String, taskType: String, state: JSONObject)
    fun recordExecution(accountId: String, task: LocalTask, state: JSONObject, record: LocalTaskRecord, notify: Boolean = true)
    fun executionEnabled(): Boolean = true
}

internal fun localTaskFromJson(taskType: String, obj: JSONObject): LocalTask {
    val duration = obj.optInt("durationMinutes", 30).coerceIn(1, 720)
    val randomDuration = obj.optBoolean(AutoReadDuration.RANDOM)
    fun readBound(key: String): Int = if (!obj.has(key)) duration
        else (obj.opt(key) as? Number)?.toString()?.toIntOrNull() ?: 0
    val minDuration = readBound(AutoReadDuration.MIN)
    val maxDuration = readBound(AutoReadDuration.MAX)
    val booksJson = obj.optJSONArray("books") ?: JSONArray()
    val books = (0 until booksJson.length()).mapNotNull { index ->
        val item = booksJson.optJSONObject(index) ?: return@mapNotNull null
        val bookId = item.optLong("bookId", 0L)
        if (bookId <= 0L) null else LocalTaskBook(bookId, item.optString("name"))
    }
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
        dailyDrawLimit = obj.optInt("dailyLimit", 3).coerceIn(0, 20),
        drawAtCustomTime = obj.optBoolean("drawAtCustomTime", false),
        hostReadOncePerDay = obj.optBoolean("hostReadOncePerDay", true),
        courtyardWateringEnabled = obj.opt(LocalTaskStore.KEY_COURTYARD_WATERING) == true,
        courtyardFeedingEnabled = obj.opt(LocalTaskStore.KEY_COURTYARD_FEEDING) == true,
        books = books,
        merchantAutoComplete = obj.optBoolean("merchantAutoComplete", false),
        merchantCityCode = obj.optString("merchantCityCode"),
        merchantPrincipal = obj.optLong("merchantPrincipal", 0L).coerceAtLeast(0L),
        merchantTransportId = obj.optLong("merchantTransportId", 0L).coerceAtLeast(0L),
        merchantTransportType = obj.optString(MerchantTransport.TYPE),

        forbiddenPawnPropIds = localPawnProtectionIds(obj),
        blessingType = obj.optString("blessingType").trim().uppercase(),
        nextRunAt = obj.optLong("nextRunAt", 0L),
        lastMessage = obj.optString("lastMessage"),
        lastRunAt = obj.optLong("lastRunAt", 0L),
        configUpdatedAt = obj.optLong("configUpdatedAt", 0L),
        scheduleUpdatedAt = obj.optLong(LocalTaskRuntimeMerge.SCHEDULE_UPDATED_AT),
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
) = LocalTaskRuntimeMerge.complete(current, task.configUpdatedAt, state, now)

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

internal fun localTaskRuntimeState(task: JSONObject): JSONObject = JSONObject().apply {
    for (key in LocalTaskStore.RUNTIME_STATE_KEYS) if (task.has(key)) put(key, task.get(key))
}

internal fun pendingRewardDrawState(checkin: JSONObject, draw: JSONObject, now: Long): JSONObject? {
    val today = Instant.ofEpochMilli(now).atZone(ZoneId.of("Asia/Shanghai")).toLocalDate().toString()
    val loreId = checkin.optLong("claimLoreId")
    if (loreId <= 0L || checkin.optString("claimCompletedDate") != today || draw.optLong("drawRewardLoreId") == loreId) return null
    return JSONObject().put("drawRewardLoreId", loreId).put("drawPending", true).put("nextRunAt", now)
}

internal fun localTaskClaimCompletedAt(previous: JSONObject, loreId: Long, claimed: Boolean, serverAt: Long, now: Long): Long {
    if (!claimed) return 0L
    if (previous.optLong("claimLoreId") == loreId && previous.optString("claimCompletedDate").isNotBlank()) {
        // Re-querying an already claimed reward is not a new reward event, including legacy records without a timestamp.
        return previous.optLong("claimCompletedAt")
    }
    return serverAt.takeIf { it > 0L } ?: now
}

/** Only the standalone schedule uses the configured daily time; host batches run at launch. */
internal fun recoveredCourtyardSchedule(task: LocalTask, state: JSONObject, now: Long): JSONObject? {
    if (task.taskType != CourtyardCare.TASK_TYPE || !task.enabled ||
        state.optInt(CourtyardCare.SCHEDULE_VERSION_KEY) >= CourtyardCare.SCHEDULE_VERSION) return null
    val retryDelay = task.nextRunAt - task.lastRunAt
    val pending = (state.optJSONObject(CourtyardCare.PENDING)?.length() ?: 0) > 0
    val retry = task.lastRunAt > 0L && retryDelay in
        setOf(CloudTaskLocalRunner.TASK_RETRY_INTERVAL_MS, 3_600_000L)
    val next = when {
        pending || retry -> task.nextRunAt
        task.nextRunAt <= 0L -> nextDailyRunAt(CourtyardCare.safeTime(task.timeOfDay), now)
        else -> {
            // Keep the intended day so an already missed daily run remains due after upgrading.
            val start = Instant.ofEpochMilli(task.nextRunAt).atZone(ZoneId.of("Asia/Shanghai"))
                .toLocalDate().atStartOfDay(ZoneId.of("Asia/Shanghai")).toInstant().toEpochMilli()
            nextDailyRunAt(CourtyardCare.safeTime(task.timeOfDay), start - 1L)
        }
    }
    return JSONObject().put(LocalTaskStore.KEY_NEXT_RUN_AT, CourtyardCare.clampNextAt(next, now))
        .put(CourtyardCare.SCHEDULE_VERSION_KEY, CourtyardCare.SCHEDULE_VERSION)
}

internal fun nextLocalTaskAt(task: LocalTask, state: JSONObject, checkin: JSONObject, now: Long): Long? {
    if (!task.enabled) return null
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
    val next = recoveredCourtyardSchedule(task, state, now)?.getLong(LocalTaskStore.KEY_NEXT_RUN_AT) ?: task.nextRunAt
    if (task.taskType == CourtyardCare.TASK_TYPE) return CourtyardCare.clampNextAt(next.coerceAtLeast(1L), now)
    return AutoReadTimeLock.clampNextAt(task, state, next.coerceAtLeast(1L), now)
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
        val generation = store.accountGeneration(accountId)
        val checkin = store.runtimeState(accountId, "yeshe_checkin")
        for (task in store.list(accountId)) {
            val state = store.runtimeState(accountId, task.taskType)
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
            val next = if (task.taskType == CourtyardCare.TASK_TYPE) CourtyardCare.clampNextAt(candidate, now)
                else AutoReadTimeLock.clampNextAt(task, state, candidate, now)
            if (next == task.nextRunAt && courtyardRecovery == null) continue
            store.recordState(accountId, task.taskType, (courtyardRecovery ?: JSONObject()).put("nextRunAt", next)
                .put(LocalTaskRuntimeMerge.CONFIG_CONTEXT, task.configUpdatedAt)
                .put(LocalTaskRuntimeMerge.ACCOUNT_CONTEXT, generation))
            updated++
        }
    }
    return updated
}

internal fun clearLocalTaskRecordsBefore(account: JSONObject, clearedAt: Long) {
    if (clearedAt <= account.optLong("recordsClearedAt")) return
    account.put("recordsClearedAt", clearedAt)
    val records = account.optJSONArray("records") ?: JSONArray()
    val remaining = JSONArray()
    for (index in 0 until records.length()) {
        val record = records.optJSONObject(index) ?: continue
        if (record.optLong("at") > clearedAt) remaining.put(record)
    }
    account.put("records", remaining)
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

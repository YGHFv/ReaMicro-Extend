package com.reamicro.fix.cloud.local

import org.json.JSONObject

/** Configuration generations and runtime writes advance independently. */
internal object LocalTaskRuntimeMerge {
    const val UPDATED_AT = "runtimeUpdatedAt"
    const val SCHEDULE_UPDATED_AT = "scheduleUpdatedAt"
    const val DRAW_TRIGGER_CONTEXT = "drawTriggerContext"
    const val DRAW_SCHEDULE_VERSION = 2
    private val drawTriggerKeys = setOf("drawPending", "drawRewardLoreId", "drawScheduleVersion", DRAW_TRIGGER_CONTEXT)

    // A writer's captured configuration is context, never a persisted runtime field.
    const val CONFIG_CONTEXT = "_runtimeConfigUpdatedAt"
    const val ACCOUNT_CONTEXT = "_runtimeAccountGeneration"
    const val DRAW_CONTEXT = "_runtimeDrawSchedule"

    fun drawScheduleContext(task: LocalTask): String =
        "${task.scheduleUpdatedAt}:${if (task.drawAtCustomTime) task.timeOfDay else ""}"

    private fun drawScheduleContext(task: JSONObject): String {
        val time = if (task.optBoolean("drawAtCustomTime")) task.optString("timeOfDay").ifBlank { "00:05" } else ""
        return "${task.optLong(SCHEDULE_UPDATED_AT)}:$time"
    }

    fun needsDrawTriggerInitialization(task: LocalTask, state: JSONObject): Boolean =
        task.taskType == "yeshe_draw_card" && task.scheduleUpdatedAt > 0L &&
            state.optString(DRAW_TRIGGER_CONTEXT) != drawScheduleContext(task)

    fun configurationChanged(taskType: String, current: JSONObject, incoming: JSONObject): Boolean {
        fun configuration(value: JSONObject) = localTaskFromJson(taskType, value).copy(
            nextRunAt = 0L, lastRunAt = 0L, lastMessage = "", configUpdatedAt = 0L,
            courtyardFlowerMatureAt = 0L, courtyardFishMatureAt = 0L,
        )
        return configuration(current) != configuration(incoming)
    }

    fun scheduleSettingsChanged(taskType: String, current: JSONObject?, incoming: JSONObject): Boolean {
        if (current == null) return true
        val before = localTaskFromJson(taskType, current)
        val after = localTaskFromJson(taskType, incoming)
        return before.enabled != after.enabled || when (taskType) {
            "traveling_merchant" -> false
            "yeshe_draw_card" -> drawScheduleContext(before.copy(scheduleUpdatedAt = 0L)) !=
                drawScheduleContext(after.copy(scheduleUpdatedAt = 0L))
            else -> before.timeOfDay != after.timeOfDay
        }
    }

    private fun revision(state: JSONObject): Long =
        maxOf(state.optLong(UPDATED_AT), state.optLong(LocalTaskStore.KEY_LAST_RUN_AT), 0L)

    fun stamp(state: JSONObject, now: Long) {
        val previous = revision(state)
        state.put(UPDATED_AT, maxOf(now, if (previous == Long.MAX_VALUE) previous else previous + 1L))
    }

    private fun disabledNext(state: JSONObject): Boolean {
        if (state.optBoolean("enabled") || state.optLong(LocalTaskStore.KEY_NEXT_RUN_AT) == 0L) return false
        state.put(LocalTaskStore.KEY_NEXT_RUN_AT, 0L)
        return true
    }

    private fun mergePawnCatalog(target: JSONObject, vararg sources: JSONObject) {
        val key = CloudTaskLocalRunner.KEY_PAWN_PROP_CATALOG
        val merged = JSONObject(target.optJSONObject(key)?.toString() ?: "{}")
        for (source in sources) {
            val catalog = source.optJSONObject(key) ?: continue
            catalog.keys().forEach { id -> merged.put(id, catalog.get(id)) }
        }
        if (merged.length() > 0) target.put(key, merged)
    }

    private fun copyRuntime(
        target: JSONObject, source: JSONObject, includeNext: Boolean, replaceMissing: Boolean = false,
        includeHistory: Boolean = true, includeDrawTrigger: Boolean = true, includeRetry: Boolean = includeNext,
    ): Boolean {
        var written = false
        for (key in LocalTaskStore.RUNTIME_STATE_KEYS) {
            if (key == UPDATED_AT || key == CloudTaskLocalRunner.KEY_PAWN_PROP_CATALOG ||
                (!includeNext && (key == LocalTaskStore.KEY_NEXT_RUN_AT || key == LocalTaskRequests.HOST_CHECK_AT ||
                    key == CourtyardCare.SCHEDULE_VERSION_KEY || key == CourtyardCare.MATURITY_CHECK_AT ||
                    key == AutoReadDuration.SCHEDULE_VERSION_KEY))) continue
            if (!includeDrawTrigger && key in drawTriggerKeys) continue
            if (key == LocalTaskRetry.KEY && (!includeRetry || !includeHistory)) continue
            if (!includeHistory && key in setOf(LocalTaskStore.KEY_LAST_RUN_AT, LocalTaskStore.KEY_LAST_MESSAGE)) continue
            if (source.has(key)) {
                target.put(key, source.get(key))
                written = true
            } else if (replaceMissing) target.remove(key)
        }
        return written
    }

    fun patch(current: JSONObject, state: JSONObject, now: Long = System.currentTimeMillis()) {
        // Catalog discovery must not make stale execution counters look newer than Root's progress.
        mergePawnCatalog(current, state)
        val configuration = if (state.has(CONFIG_CONTEXT)) state.optLong(CONFIG_CONTEXT)
            else current.optLong(LocalTaskStore.KEY_CONFIG_UPDATED_AT)
        val includeNext = current.optBoolean("enabled") &&
            current.optLong(LocalTaskStore.KEY_CONFIG_UPDATED_AT) <= configuration
        // Checkpoints may carry the run's initial history alongside new progress.
        // Preserve later completed history while still recording actual new counters.
        val includeHistory = !state.has(LocalTaskStore.KEY_LAST_RUN_AT) ||
            state.optLong(LocalTaskStore.KEY_LAST_RUN_AT) >= current.optLong(LocalTaskStore.KEY_LAST_RUN_AT)
        val sameDrawTrigger = current.optLong(LocalTaskStore.KEY_CONFIG_UPDATED_AT) <= configuration ||
            (state.has(DRAW_CONTEXT) && state.optString(DRAW_CONTEXT) == drawScheduleContext(current))
        val written = copyRuntime(current, state, includeNext, includeHistory = includeHistory,
            includeDrawTrigger = sameDrawTrigger, includeRetry = current.optLong(LocalTaskStore.KEY_CONFIG_UPDATED_AT) <= configuration)
        val disabled = disabledNext(current)
        // A supplied timestamp cannot turn an old state into a newly written runtime.
        if (written || disabled) stamp(current, now)
    }

    fun complete(current: JSONObject, configuration: Long, state: JSONObject, now: Long = System.currentTimeMillis()) {
        if (state.has(LocalTaskStore.KEY_LAST_RUN_AT) &&
            state.optLong(LocalTaskStore.KEY_LAST_RUN_AT) < current.optLong(LocalTaskStore.KEY_LAST_RUN_AT)) {
            if (disabledNext(current)) stamp(current, now)
            return
        }
        patch(current, JSONObject(state.toString()).put(CONFIG_CONTEXT, configuration), now)
    }

    fun schedule(current: JSONObject, taskType: String, now: Long, previous: JSONObject? = null) {
        current.remove(LocalTaskRequests.HOST_CHECK_AT)
        current.remove(LocalTaskRetry.KEY)
        val task = localTaskFromJson(taskType, current)
        val before = previous?.let { localTaskFromJson(taskType, it) }
        val sameSchedule = before != null && before.scheduleUpdatedAt == task.scheduleUpdatedAt &&
            !scheduleSettingsChanged(taskType, previous, current)
        val keepPrevious = before?.enabled == true && before.nextRunAt > 0L && !LocalTaskRetry.stopped(previous) &&
            (sameSchedule || hasPendingWork(taskType, current, now))
        val candidate = when {
            !task.enabled -> 0L
            keepPrevious -> before.nextRunAt
            taskType == AutoReadTimeLock.TASK_TYPE ->
                AutoReadDuration.nextDailyAt(task, now)
            taskType == "yeshe_draw_card" ->
                if (current.optBoolean("drawPending")) now + 60_000L
                else if (task.drawAtCustomTime) nextDailyRunAt(task.timeOfDay, now) else 0L
            taskType == "traveling_merchant" ->
                maxOf(now + 60_000L, current.optLong(LocalTaskStore.KEY_MERCHANT_END_TIME) + 60_000L,
                    current.optLong("merchantPausedUntil"))
            taskType == "yeshe_checkin" && hasPendingWork(taskType, current, now) ->
                current.optLong("claimDueAt").takeIf { it > now } ?: (now + 60_000L)
            else -> nextDailyRunAt(task.timeOfDay, now)
        }
        current.put(LocalTaskStore.KEY_NEXT_RUN_AT, when {
            !task.enabled -> 0L
            taskType == CourtyardCare.TASK_TYPE -> {
                val maturity = current.optLong(CourtyardCare.MATURITY_CHECK_AT)
                val next = when {
                    maturity <= 0L || maturity != before?.nextRunAt -> candidate
                    task.renewsCourtyard -> minOf(candidate, maturity)
                    else -> nextDailyRunAt(task.timeOfDay, now)
                }
                if (maturity > 0L && next != maturity) current.put(CourtyardCare.MATURITY_CHECK_AT, 0L)
                CourtyardCare.scheduledAt(task, current, next, now)
            }
            else -> AutoReadTimeLock.clampNextAt(task, current, candidate, now)
        })
        if (taskType == AutoReadTimeLock.TASK_TYPE && task.enabled && !keepPrevious) {
            current.put(AutoReadDuration.SCHEDULE_VERSION_KEY, AutoReadDuration.SCHEDULE_VERSION)
        }
        if (taskType == "yeshe_draw_card") current.put("drawScheduleVersion", DRAW_SCHEDULE_VERSION)
        // Config revisions own this schedule; saving config must not outrank newer execution progress.
    }

    private fun hasPendingWork(taskType: String, state: JSONObject, now: Long): Boolean = when (taskType) {
        "yeshe_draw_card" -> state.optBoolean("drawPending")
        "yeshe_checkin" -> state.optLong("claimLoreId") > 0L &&
            state.optString("lastCheckinDate") == AutoReadTimeLock.recordDate(now) &&
            state.optString("claimCompletedDate") != AutoReadTimeLock.recordDate(now)
        AutoReadTimeLock.TASK_TYPE -> (state.optJSONObject(CloudTaskLocalRunner.KEY_READ_PENDING_BATCH)?.length() ?: 0) > 0 ||
            state.optJSONObject(AutoReadDuration.SELECTION)?.optString("date") == AutoReadTimeLock.recordDate(now)
        CourtyardCare.TASK_TYPE -> CourtyardCare.hasPendingWork(state)
        else -> false
    }

    fun snapshot(current: JSONObject?, incoming: JSONObject): JSONObject {
        if (current == null) return JSONObject(incoming.toString()).also { disabledNext(it) }
        val newerConfiguration = incoming.optLong(LocalTaskStore.KEY_CONFIG_UPDATED_AT) >
            current.optLong(LocalTaskStore.KEY_CONFIG_UPDATED_AT)
        val newerRuntime = revision(incoming) > revision(current)
        val sameDrawTrigger = drawScheduleContext(current) == drawScheduleContext(incoming)
        val sameSchedule = current.optLong(SCHEDULE_UPDATED_AT) == incoming.optLong(SCHEDULE_UPDATED_AT) &&
            !scheduleSettingsChanged(incoming.optString("taskType", current.optString("taskType")), current, incoming)
        val merged = JSONObject((if (newerConfiguration) incoming else current).toString())

        if (newerConfiguration) {
            // A changed schedule belongs to its new configuration; option-only edits keep newer runtime deadlines.
            if (!newerRuntime) {
                copyRuntime(merged, current, includeNext = sameSchedule && !LocalTaskRetry.stopped(current),
                    replaceMissing = true, includeDrawTrigger = sameDrawTrigger || current.optBoolean("drawPending"),
                    includeRetry = false)
                merged.remove(UPDATED_AT)
                if (current.has(UPDATED_AT)) merged.put(UPDATED_AT, current.get(UPDATED_AT))
            }
        } else if (newerRuntime) {
            copyRuntime(merged, incoming,
                includeNext = incoming.optLong(LocalTaskStore.KEY_CONFIG_UPDATED_AT) ==
                    current.optLong(LocalTaskStore.KEY_CONFIG_UPDATED_AT), replaceMissing = true,
                includeDrawTrigger = sameDrawTrigger)
            merged.remove(UPDATED_AT)
            if (incoming.has(UPDATED_AT)) merged.put(UPDATED_AT, incoming.get(UPDATED_AT))
        }
        if (newerRuntime) mergePawnCatalog(merged, current, incoming)
        else mergePawnCatalog(merged, incoming, current)
        disabledNext(merged)
        // Snapshot arrival is not a runtime event; retain the source's revision.
        return merged
    }
}

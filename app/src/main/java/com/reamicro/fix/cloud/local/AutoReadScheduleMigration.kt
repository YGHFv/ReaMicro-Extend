package com.reamicro.fix.cloud.local

import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import kotlin.math.abs

/** One-time correction for fixed auto-read timestamps written in the device's old local zone. */
internal fun recoveredAutoReadSchedule(task: LocalTask, state: JSONObject, now: Long): JSONObject? {
    if (task.taskType != AutoReadTimeLock.TASK_TYPE || !task.enabled || LocalTaskRetry.stopped(state) ||
        state.optInt(AutoReadDuration.SCHEDULE_VERSION_KEY) >= AutoReadDuration.SCHEDULE_VERSION
    ) return null

    val pendingBatch = (state.optJSONObject(CloudTaskLocalRunner.KEY_READ_PENDING_BATCH)?.length() ?: 0) > 0
    val retryDelay = task.nextRunAt - task.lastRunAt
    val retry = task.lastRunAt > 0L && retryDelay in setOf(
        CloudTaskLocalRunner.TASK_RETRY_INTERVAL_MS,
        3_600_000L,
    )
    val timeLockPaused = task.lastMessage.startsWith("自动阅读时间锁")
    val preserveDeadline = pendingBatch || retry

    val next = when {
        // Old time locks used device midnight. Their absolute deadline must move with the lock.
        timeLockPaused -> AutoReadDuration.timeLockMinutes(task, state, now)?.let { duration ->
            AutoReadTimeLock.deferredOutcome(duration, state, now)?.state?.optLong("nextRunAtOverride")
        } ?: now
        preserveDeadline -> task.nextRunAt.takeIf { it > 0L } ?: now
        // Preserve overdue plans. A schedule migration must not move historical due work to tomorrow.
        task.nextRunAt > 0L && task.nextRunAt <= now -> task.nextRunAt
        task.randomReadDuration -> task.nextRunAt.takeIf { it > 0L }
            ?: AutoReadDuration.nextDailyAt(task, now)
        task.nextRunAt > 0L && isBeijingDailySchedule(task, task.nextRunAt) -> task.nextRunAt
        else -> AutoReadDuration.nextDailyAt(task, now)
    }
    val resolvedNext = if (preserveDeadline) next else AutoReadTimeLock.clampNextAt(task, state, next, now)
    return JSONObject()
        .put(LocalTaskStore.KEY_NEXT_RUN_AT, resolvedNext)
        .put(AutoReadDuration.SCHEDULE_VERSION_KEY, AutoReadDuration.SCHEDULE_VERSION)
}

private fun isBeijingDailySchedule(task: LocalTask, scheduledAt: Long): Boolean {
    val zone = ZoneId.of("Asia/Shanghai")
    val date = Instant.ofEpochMilli(scheduledAt).atZone(zone).toLocalDate()
    return (-1L..1L).any { dayOffset ->
        val dayStart = date.plusDays(dayOffset).atStartOfDay(zone).toInstant().toEpochMilli()
        val expected = AutoReadDuration.nextDailyAt(task, dayStart - 1L)
        abs(expected - scheduledAt) <= 60_000L
    }
}

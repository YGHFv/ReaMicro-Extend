package com.reamicro.fix.cloud.local

import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal const val HOST_READ_ATTEMPT_DATE = "hostReadAttemptDate"

internal fun hostReadAlreadyAttempted(state: JSONObject, now: Long): Boolean =
    state.optString(HOST_READ_ATTEMPT_DATE) == AutoReadTimeLock.recordDate(now) ||
        AutoReadTimeLock.usedSeconds(state, now) > 0

internal object AutoReadTimeLock {
    const val TASK_TYPE = "cloud_auto_read"
    const val EXTRA_SECONDS = "dailyReadExtraSeconds"

    private val beijingZone = ZoneId.of("Asia/Shanghai")

    fun minutesOfDay(time: String): Int {
        val parts = time.trim().split(':')
        val hour = (parts.getOrNull(0)?.toIntOrNull() ?: 0).coerceIn(0, 23)
        val minute = (parts.getOrNull(1)?.toIntOrNull() ?: 0).coerceIn(0, 59)
        return hour * 60 + minute
    }

    fun formatTime(minutes: Int): String =
        (minutes / 60).toString().padStart(2, '0') + ":" + (minutes % 60).toString().padStart(2, '0')

    fun safeTime(time: String, durationMinutes: Int): String =
        formatTime(maxOf(minutesOfDay(time), durationMinutes.coerceIn(1, 720)))

    fun recordDate(now: Long): String = Instant.ofEpochMilli(now).atZone(beijingZone).toLocalDate().toString()

    fun usedSeconds(state: JSONObject, now: Long): Int =
        if (state.optString("dailyReadDate") == recordDate(now)) {
            state.optInt("dailyReadMinutes", 0).coerceIn(0, 1_440) * 60 + state.optInt(EXTRA_SECONDS).coerceIn(0, 59)
        } else 0

    fun usedMinutes(state: JSONObject, now: Long): Int = usedSeconds(state, now) / 60

    fun formatDuration(seconds: Int): String = when {
        seconds % 60 == 0 -> "${seconds / 60} 分钟"
        seconds < 60 -> "$seconds 秒"
        else -> "${seconds / 60} 分钟 ${seconds % 60} 秒"
    }

    fun unlockAt(durationMinutes: Int, usedMinutes: Int, now: Long): Long =
        unlockAtSeconds(durationMinutes.coerceIn(1, 720) * 60, usedMinutes.coerceIn(0, 1_440) * 60, now)

    private fun unlockAtSeconds(duration: Int, used: Int, now: Long): Long {
        val day = Instant.ofEpochMilli(now).atZone(beijingZone).toLocalDate()
        val dayStart = day.atStartOfDay(beijingZone).toInstant().toEpochMilli()
        return dayStart + (used + duration) * 1_000L
    }

    fun nextDailyAt(time: String, durationMinutes: Int, now: Long): Long =
        nextDailyRunAt(safeTime(time, durationMinutes), now)

    fun clampNextAt(task: LocalTask, state: JSONObject, candidate: Long, now: Long): Long {
        if (task.taskType != TASK_TYPE) return candidate
        val at = maxOf(candidate, now)
        val used = usedSeconds(state, at)
        if (used >= 720 * 60) return candidate
        val duration = AutoReadDuration.timeLockMinutes(task, state, at) ?: return candidate
        return maxOf(candidate, unlockAtSeconds(minOf(duration * 60, 720 * 60 - used), used, at))
    }

    fun deferredOutcome(
        durationMinutes: Int,
        state: JSONObject,
        now: Long,
        dailyLimit: Int = 720,
    ): CloudTaskLocalRunner.Outcome? {
        val used = usedSeconds(state, now)
        if (used >= dailyLimit * 60) return null
        val amount = minOf(durationMinutes.coerceIn(1, 720) * 60, dailyLimit * 60 - used)
        val unlock = maxOf(unlockAtSeconds(amount, used, now), unlockAt(durationMinutes, 0, now))
        if (now >= unlock) return null
        val next = JSONObject(state.toString()).put("nextRunAtOverride", unlock)
        val formatted = Instant.ofEpochMilli(unlock).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("MM-dd HH:mm"))
        return CloudTaskLocalRunner.Outcome(
            "paused", "自动阅读时间锁：今日已记 ${formatDuration(used)}，本次 ${formatDuration(amount)}，需等到 $formatted",
            next, notify = false, retry = false,
        )
    }
}

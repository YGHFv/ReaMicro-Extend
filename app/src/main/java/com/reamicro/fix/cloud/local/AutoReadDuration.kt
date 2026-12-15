package com.reamicro.fix.cloud.local

import org.json.JSONArray
import org.json.JSONObject

internal object AutoReadDuration {
    const val RANDOM = "randomReadDuration"
    const val MIN = "minReadDurationMinutes"
    const val MAX = "maxReadDurationMinutes"
    const val SELECTION = "readDurationSelection"
    const val SCHEDULE_VERSION_KEY = "autoReadScheduleVersion"
    const val SCHEDULE_VERSION = 1

    fun range(request: JSONObject): IntRange {
        val fixed = request.optInt("durationMinutes", 30).coerceIn(1, 720)
        if (!request.optBoolean(RANDOM)) return fixed..fixed
        fun bound(key: String): Int? = (request.opt(key) as? Number)?.toString()?.toIntOrNull()
        val min = bound(MIN)
        val max = bound(MAX)
        require(min != null && max != null && min in 1..720 && max in min..720) {
            "随机阅读区间应为 1–720 分钟，最短时长不能大于最长时长"
        }
        return min..max
    }

    fun context(request: JSONObject): String = JSONArray().put(request.optBoolean(RANDOM))
        .put(range(request).first).put(range(request).last)
        .put(request.optInt("dailyLimitMinutes", 720).coerceIn(1, 1_440))
        .put(request.optInt("bookLimit", 10).coerceIn(1, 10))
        .put(request.optJSONArray("books")?.toString() ?: "[]")
        .put(request.optInt("recentLimit", 1).coerceIn(1, 10)).toString()

    fun savedMinutes(state: JSONObject, request: JSONObject, now: Long): Int? {
        if (!request.optBoolean(RANDOM)) return null
        val saved = state.optJSONObject(SELECTION) ?: return null
        if (saved.optString("date") != AutoReadTimeLock.recordDate(now) ||
            saved.optString("context") != context(request)) return null
        return saved.optInt("minutes").takeIf { it in range(request) }
    }

    fun select(state: JSONObject, request: JSONObject, now: Long, choose: (IntRange) -> Int): Int {
        val range = range(request)
        if (!request.optBoolean(RANDOM)) {
            state.put(SELECTION, JSONObject())
            return range.first
        }
        savedMinutes(state, request, now)?.let { return it }
        val minutes = choose(range)
        require(minutes in range) { "随机阅读时长超出配置区间" }
        state.put(SELECTION, JSONObject().put("date", AutoReadTimeLock.recordDate(now))
            .put("context", context(request)).put("minutes", minutes))
        return minutes
    }

    fun nextDailyAt(task: LocalTask, now: Long): Long = if (task.randomReadDuration) {
        nextDailyRunAt(task.timeOfDay, now)
    } else AutoReadTimeLock.nextDailyAt(task.timeOfDay, task.durationMinutes, now)

    fun timeLockMinutes(task: LocalTask, state: JSONObject, now: Long): Int? = if (task.randomReadDuration) {
        runCatching { savedMinutes(state, localTaskRequest(task), now) }.getOrNull()
    } else task.durationMinutes.coerceIn(1, 720)
}

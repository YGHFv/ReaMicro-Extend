package com.reamicro.fix.cloud.local

import org.json.JSONObject
import java.time.LocalDate

internal object AutoReadGoal {
    const val ENABLED = "stopAtReadGoal"
    const val MINUTES = "dailyReadGoalMinutes"
    const val DEFAULT_MINUTES = 60
    val RANGE = 1..1_440
    const val OBSERVED_SECONDS = "dailyReadObservedSeconds"
    const val UNCONFIRMED_SECONDS = "unconfirmedSeconds"

    fun parseMinutes(text: String): Int? = text.trim().toIntOrNull()?.takeIf { it in RANGE }

    fun reached(state: JSONObject, observedSeconds: Int, goalMinutes: Int): CloudTaskLocalRunner.Outcome {
        val total = AutoReadTimeLock.formatDuration(observedSeconds)
        state.put(CloudTaskLocalRunner.KEY_READ_PENDING_BATCH, JSONObject()).put(AutoReadDuration.SELECTION, JSONObject())
        return CloudTaskLocalRunner.Outcome(
            "success", "今日阅读已达标，累计 $total（目标 $goalMinutes 分钟），本次无需上报", state,
            detail = JSONObject().put("今日累计", total).put("每日目标", "$goalMinutes 分钟"),
        )
    }

    // DayDuration.duration is the total displayed in the host's monthly chart, in seconds.
    private fun JSONObject.durationSeconds(): Long = nonNegativeLongOrNull("duration") ?: error("阅读时长无效")

    fun querySeconds(today: String, post: (String, JSONObject, () -> Unit) -> JSONObject): Int {
        val date = LocalDate.parse(today)
        val body = JSONObject().put("year", date.year).put("month", date.monthValue)
        val data = CloudTaskLocalRunner.automationData(post("rest/statistic/get-month-read-duration", body) {})
        val days = data.optJSONArray("days") ?: error("缺少每日阅读统计")
        val records = mutableMapOf<Int, JSONObject>()
        val validDays = 1L..date.lengthOfMonth().toLong()
        for (index in 0 until days.length()) {
            val item = days.getJSONObject(index)
            val day = item.nonNegativeLongOrNull("day")?.takeIf { it in validDays }?.toInt()
                ?: error("阅读统计日期无效")
            check(records.put(day, item) == null) { "阅读统计日期重复" }
        }
        records[date.dayOfMonth]?.let { return it.durationSeconds().coerceAtMost(86_400L).toInt() }
        // A sparse month can omit zero days. Only trust it when the listed days account for the total.
        val durations = records.values.map { it.durationSeconds() }
        check(data.nonNegativeLongOrNull("totalDuration") == durations.fold(0L, Math::addExact) &&
            data.nonNegativeLongOrNull("readDays") == durations.count { it > 0L }.toLong()) { "缺少今日阅读统计" }
        return 0
    }
}

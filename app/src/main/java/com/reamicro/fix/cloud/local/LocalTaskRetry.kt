package com.reamicro.fix.cloud.local

import org.json.JSONObject

/** Stored with the task's deadline. Zero starts a new run, 1..LIMIT identify its next retry. */
internal object LocalTaskRetry {
    const val KEY = "nextRetryAttempt"
    const val LIMIT = 5
    private const val STOPPED = -1

    fun attempt(task: LocalTask, state: JSONObject, now: Long): Int {
        val attempt = state.optInt(KEY).coerceIn(0, LIMIT)
        if (attempt == 0 || task.lastRunAt <= 0L) return attempt
        return if (crossesReset(task, task.lastRunAt, now)) 0 else attempt
    }

    fun stopped(state: JSONObject): Boolean = state.optInt(KEY) == STOPPED

    // 同一网络也可能在深睡恢复时断流。连续切网才继续缩短间隔，最后两次留给较长的断网。
    fun merchantQueryDelay(attempt: Int, routeChanged: Boolean): Long = when {
        attempt == 0 -> 5_000L
        routeChanged && attempt == 1 -> 10_000L
        routeChanged && attempt == 2 -> 20_000L
        else -> CloudTaskLocalRunner.TASK_RETRY_INTERVAL_MS
    }

    fun crossesReset(task: LocalTask, started: Long, at: Long): Boolean =
        task.taskType != "traveling_merchant" && at >= resetAt(task, started)

    private fun resetAt(task: LocalTask, now: Long): Long =
        nextDailyRunAt(if (task.taskType == CourtyardCare.TASK_TYPE) CourtyardCare.MIN_TIME else "00:00", now)

    fun complete(
        state: JSONObject,
        attempt: Int,
        outcome: CloudTaskLocalRunner.Outcome,
        needsManualConfirmation: Boolean,
    ): CloudTaskLocalRunner.Outcome {
        // A time lock can defer the first run of a new day after yesterday's retries stopped.
        if (outcome.result == "paused" && !outcome.retry) {
            state.put(KEY, attempt)
            return outcome
        }
        val exhausted = outcome.retry && attempt == LIMIT
        val next = when {
            exhausted -> STOPPED
            !outcome.retry || needsManualConfirmation -> 0
            else -> attempt + 1
        }
        // A zero must also reach repositories that merge partial progress instead of replacing it.
        state.put(KEY, next)
        val notice = TaskRetryNotice.forAttempt(attempt, exhausted) ?: return outcome
        return outcome.copy(
            result = if (exhausted && outcome.result == "success") "failed" else outcome.result,
            message = notice.prefix + outcome.message,
            notify = true,
        )
    }

    /** A merchant trip has no independent daily trigger. A new lore reward arms its own wish. */
    fun nextCycle(task: LocalTask, now: Long, hostBatch: Boolean, renewalOnly: Boolean): Long {
        if (task.taskType == "traveling_merchant" ||
            (task.taskType == "yeshe_draw_card" && (hostBatch || !task.drawAtCustomTime))) return 0L
        val reset = resetAt(task, now)
        if (hostBatch) return reset
        if (renewalOnly) return nextDailyRunAt(task.timeOfDay, now)
        return dailyAt(task, reset)
    }

    fun dailyAt(task: LocalTask, start: Long): Long =
        if (task.taskType == AutoReadTimeLock.TASK_TYPE) AutoReadDuration.nextDailyAt(task, start - 1L)
        else nextDailyRunAt(task.timeOfDay, start - 1L)
}

/** Records and previously queued notifications both carry the same user-visible prefix. */
internal class TaskRetryNotice private constructor(val number: Int, val stopped: Boolean) {
    val title = "第 $number 次重试"
    private val marker = if (stopped) "${title}已达上限，已停止重试。" else "$title（最多 ${LocalTaskRetry.LIMIT} 次）·"
    val prefix = if (stopped) marker else "$marker "
    val shortText = if (stopped) "${number}次已停" else "重试$number/${LocalTaskRetry.LIMIT}"

    companion object {
        private val retries = List(LocalTaskRetry.LIMIT) { TaskRetryNotice(it + 1, false) }
        private val limit = TaskRetryNotice(LocalTaskRetry.LIMIT, true)

        fun forAttempt(number: Int, stopped: Boolean = false): TaskRetryNotice? =
            if (stopped) limit else retries.getOrNull(number - 1)

        fun from(message: String): TaskRetryNotice? {
            if (!message.startsWith("第 ")) return null
            if (message.startsWith(limit.prefix)) return limit
            return retries.firstOrNull { message.startsWith(it.prefix) || message == it.marker }
        }
    }
}

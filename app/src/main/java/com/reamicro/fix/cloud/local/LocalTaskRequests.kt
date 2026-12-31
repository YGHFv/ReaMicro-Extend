package com.reamicro.fix.cloud.local

import android.net.Network
import com.reamicro.fix.association.network.HttpResponseException
import com.reamicro.fix.cloud.root.RootDirectNetwork
import com.reamicro.fix.reload.TaskCancellation
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** Shared by task execution and the account and task editors in this process. */
internal object LocalTaskRequests {
    const val PAUSED_UNTIL = "taskRequestsPausedUntil"
    const val HOST_CHECK_AT = "hostTaskCheckAt"
    const val PAWN_EXHAUSTED_DATE = "pawnExhaustedDate"
    const val PAUSE_MS = 3_600_000L
    val pauseCodes = setOf(401, 403, 429)
    private val interval = TimeUnit.MILLISECONDS.toNanos(1_100L)
    private var lastStart = System.nanoTime() - interval

    // Claim a start time only after waiting. Cancellation must precede any mutation checkpoint.
    @Synchronized
    fun awaitTurn(beforeSend: () -> Unit): Network? {
        TaskCancellation.checkCurrent()
        val remaining = interval - (System.nanoTime() - lastStart)
        if (remaining > 0L) TimeUnit.NANOSECONDS.sleep(remaining)
        TaskCancellation.checkRequestCurrent()
        // 限速等待期间可能切网。联网复核完成后再校验配置、持久化出发或祈禳记录。
        val network = RootDirectNetwork.forRequest()
        if (network != null) TaskCancellation.checkRequestCurrent()
        beforeSend()
        lastStart = System.nanoTime()
        return network
    }

    fun pausesAccount(error: Throwable): Boolean =
        error is HttpResponseException && error.statusCode in pauseCodes
}

private val INTEGER_LITERAL = Regex("-?[0-9]+(?:[eE][+-]?[0-9]+)?")

// The host accepts quoted integers and integral exponents. JSONObject may decode the latter
// as floating point. Reject fractions and values outside the exact integer range.
internal fun JSONObject.nonNegativeLongOrNull(key: String): Long? {
    val literal = when (val raw = opt(key)) {
        is Long -> return raw.takeIf { it >= 0L }
        is Int -> return raw.toLong().takeIf { it >= 0L }
        is String -> raw.takeIf(INTEGER_LITERAL::matches)
        is Double -> raw.takeIf { it in 0.0..9_007_199_254_740_991.0 }?.toString()
        is Float -> raw.takeIf { it in 0f..16_777_215f }?.toString()
        is Number -> raw.toString()
        else -> null
    }
    return literal?.toBigDecimalOrNull()?.let { runCatching { it.longValueExact() }.getOrNull() }
        ?.takeIf { it >= 0L }
}

/** Editor lookups have no task revision. Also honor pauses from disabled tasks and older records. */
internal fun JSONObject.accountRequestPauseUntil(): Long {
    val tasks = optJSONObject("tasks")
    val taskPause = tasks?.keys()?.asSequence()?.maxOfOrNull { type ->
        tasks.optJSONObject(type)?.optLong(LocalTaskRequests.PAUSED_UNTIL) ?: 0L
    } ?: 0L
    return maxOf(optLong(LocalTaskRequests.PAUSED_UNTIL), taskPause)
}

internal data class LocalTaskWait(val until: Long, val message: String, val observedReadSeconds: Int? = null)

internal fun requestPauseMessage(requestPausedUntil: Long, now: Long): String? = if (requestPausedUntil > now) {
    "阅微认证或限流，账号任务已暂停至 ${CourtyardCare.formatBeijingMinute(requestPausedUntil)}（北京时间）"
} else null

/** Only confirmed server state can suppress a manual check. */
internal fun confirmedTaskWait(task: LocalTask, state: JSONObject, now: Long): LocalTaskWait? {
    fun tomorrow(message: String, observedReadSeconds: Int? = null): LocalTaskWait {
        val midnight = nextDailyRunAt("00:00", now)
        return LocalTaskWait(nextDailyRunAt(task.timeOfDay, midnight - 1L), message, observedReadSeconds)
    }
    return when (task.taskType) {
        "yeshe_checkin" -> {
            val due = state.optLong("claimDueAt")
            when {
                claimedLoreIdToday(state, now) > 0L -> tomorrow("今日轶闻奖励已领取")
                due > now && state.optLong("claimLoreId") > 0L && state.optString("claimCompletedDate").isBlank() &&
                    state.optString("lastCheckinDate") == AutoReadTimeLock.recordDate(now) ->
                    LocalTaskWait(due, "轶闻奖励将于 ${CourtyardCare.formatBeijingMinute(due)} 解锁")
                else -> null
            }
        }
        "traveling_merchant" -> {
            val trip = state.optLong(LocalTaskStore.KEY_MERCHANT_ACTIVE_TRIP)
            val end = state.optLong(LocalTaskStore.KEY_MERCHANT_END_TIME)
            if (end > now && trip > 0L && trip != state.optLong(LocalTaskStore.KEY_MERCHANT_SETTLED_TRIP) &&
                trip != state.optLong(CloudTaskLocalRunner.KEY_MERCHANT_NOTIFIED_TRIP) &&
                !MerchantDeparture.startUnconfirmed(state)) {
                LocalTaskWait(end, "行商进行中，预计 ${CourtyardCare.formatBeijingMinute(end)} 结束")
            } else null
        }
        "pawn" -> if (state.optString(LocalTaskRequests.PAWN_EXHAUSTED_DATE) == AutoReadTimeLock.recordDate(now)) {
            tomorrow("今日可典当次数已用完")
        } else null
        AutoReadTimeLock.TASK_TYPE -> {
            val used = AutoReadTimeLock.usedSeconds(state, now)
            val observed = if (state.optString("dailyReadDate") == AutoReadTimeLock.recordDate(now)) {
                maxOf(used, state.optInt(AutoReadGoal.OBSERVED_SECONDS).coerceIn(0, 86_400))
            } else 0
            when {
                task.stopAtReadGoal && task.dailyReadGoalMinutes in AutoReadGoal.RANGE &&
                    observed >= task.dailyReadGoalMinutes * 60 -> tomorrow("今日阅读已达 ${task.dailyReadGoalMinutes} 分钟目标", observed)
                used >= 720 * 60 -> tomorrow("今日已达到 720 分钟上限")
                else -> null
            }
        }
        else -> null
    }
}

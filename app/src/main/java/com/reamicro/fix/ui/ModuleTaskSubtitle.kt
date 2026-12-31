package com.reamicro.fix.ui

import android.content.Context
import com.reamicro.fix.R
import com.reamicro.fix.cloud.local.LocalTask
import com.reamicro.fix.cloud.local.LocalTaskRecord
import com.reamicro.fix.cloud.local.LocalTaskRetry
import com.reamicro.fix.cloud.local.LocalTaskStore
import com.reamicro.fix.cloud.local.MerchantTransport
import com.reamicro.fix.cloud.local.AutoReadTimeLock
import com.reamicro.fix.cloud.local.CourtyardCare
import com.reamicro.fix.hook.CloudAutomationTaskSpec
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Formats an already read task without reading Activity state or rereading its account records. */
internal fun moduleTaskSubtitle(
    context: Context,
    task: LocalTask,
    spec: CloudAutomationTaskSpec?,
    state: JSONObject,
    records: List<LocalTaskRecord>,
    effectiveNextRunAt: Long = task.nextRunAt,
): String {
    fun text(id: Int, vararg args: Any): String =
        if (args.isEmpty()) context.getString(id) else context.getString(id, *args)
    fun time(at: Long) =
        SimpleDateFormat("MM-dd HH:mm:ss", context.resources.configuration.locales[0]).format(Date(at))
    val nextLine = when {
        !task.enabled -> text(R.string.status_not_enabled)
        task.taskType == "traveling_merchant" && LocalTaskRetry.stopped(state) -> text(R.string.result_paused)
        task.taskType == "yeshe_draw_card" && !task.drawAtCustomTime && effectiveNextRunAt <= 0L ->
            text(R.string.task_wish_waiting_lore)
        else -> {
            val next = when {
                effectiveNextRunAt <= 0L -> text(R.string.status_pending_schedule)
                task.taskType == CourtyardCare.TASK_TYPE -> CourtyardCare.formatBeijingTime(effectiveNextRunAt)
                else -> time(effectiveNextRunAt)
            }
            if (spec?.merchant == true) {
                val tripEnd = if (state.has(LocalTaskStore.KEY_MERCHANT_END_TIME)) {
                    state.optLong(LocalTaskStore.KEY_MERCHANT_END_TIME).takeIf { it > 0L }?.let(::time)
                } else {
                    records.firstOrNull { it.taskType == task.taskType }?.detail
                        ?.let { runCatching { JSONObject(it) }.getOrNull() }
                        ?.optString("行程")?.substringAfter(" → ", "")?.takeIf { it.isNotBlank() }
                }
                val poll = text(R.string.task_next_check, next)
                if (tripEnd == null) poll else text(R.string.task_merchant_next, poll, tripEnd)
            } else if (task.taskType == CourtyardCare.TASK_TYPE && effectiveNextRunAt > 0L) {
                text(R.string.task_next_check, next)
            } else text(R.string.task_next_run, next)
        }
    }
    return buildString {
        if (spec?.merchant == true && !task.lastMessage.contains("租借「")) {
            MerchantTransport.rental(state, task.merchantTransportId)?.let {
                appendLine(text(R.string.merchant_rental_remaining, it.optString("name"), it.optLong("rentalUses")))
            }
        }
        if (task.taskType == CourtyardCare.TASK_TYPE) {
            val selected = listOfNotNull(
                text(R.string.task_courtyard_watering).takeIf { task.courtyardWateringEnabled },
                text(R.string.task_courtyard_feeding).takeIf { task.courtyardFeedingEnabled },
                text(R.string.task_courtyard_renew_flowers).takeIf { task.courtyardRenewFlowers },
                text(R.string.task_courtyard_renew_fish).takeIf { task.courtyardRenewFish },
            )
            append(selected.joinToString(" · ").ifEmpty { text(R.string.task_courtyard_none) })
            append('\n')
            val maturities = listOfNotNull(
                task.courtyardFlowerMatureAt.takeIf { it > 0L }?.let {
                    text(R.string.task_courtyard_flowers_mature_at, CourtyardCare.formatBeijingMinute(it))
                },
                task.courtyardFishMatureAt.takeIf { it > 0L }?.let {
                    text(R.string.task_courtyard_fish_mature_at, CourtyardCare.formatBeijingMinute(it))
                },
            )
            if (maturities.isNotEmpty()) {
                appendLine(maturities.joinToString(" · "))
            }
        }
        if (task.taskType == "yeshe_draw_card") {
            append(if (task.drawAtCustomTime) text(R.string.task_wish_daily_time, task.timeOfDay)
                else text(R.string.task_wish_trigger))
            append('\n')
        }
        if (task.taskType == AutoReadTimeLock.TASK_TYPE) {
            append(if (task.randomReadDuration) text(R.string.task_auto_read_random_config,
                task.minReadDurationMinutes, task.maxReadDurationMinutes, task.timeOfDay)
                else text(R.string.task_auto_read_config, task.durationMinutes, task.timeOfDay))
            if (task.stopAtReadGoal) append(" · ").append(text(R.string.auto_read_goal_summary, task.dailyReadGoalMinutes))
            append('\n')
        }
        if (!spec?.blessingOptions.isNullOrEmpty()) {
            val label = when (task.blessingType.trim().uppercase(Locale.ROOT)) {
                "LUCK" -> text(R.string.blessing_luck)
                "SAFETY" -> text(R.string.blessing_safety)
                "WEALTH" -> text(R.string.blessing_wealth)
                "" -> text(R.string.blessing_none)
                else -> task.blessingType
            }
            append(text(R.string.task_blessing_summary, label))
            append('\n')
        }
        append(nextLine)
        val last = if (task.taskType == CourtyardCare.TASK_TYPE) CourtyardCare.lastAction(task) else task.lastMessage
        if (last.isNotBlank()) {
            append('\n')
            append(text(R.string.task_last_execution, last))
        }
    }
}

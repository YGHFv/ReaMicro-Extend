package com.reamicro.fix.notification

import androidx.annotation.StringRes
import com.reamicro.fix.R
import com.reamicro.fix.cloud.local.CourtyardCare
import com.reamicro.fix.cloud.local.LocalTaskRunner
import java.net.URLEncoder

// The selected journey affects the progress icon. The settlement identifies its own prize.
internal enum class MerchantPreviewResult(@StringRes val label: Int, val settlement: String) {
    TREASURE(R.string.merchant_preview_treasure, "【获得宝物】斟鄩兽骨卜片 · 徽墨×1"),
    HORSE(R.string.merchant_preview_reward_horse, "【获得马】蒙古马 · 徽墨×1"),
    SHIP(R.string.merchant_preview_reward_ship, "【获得船】鸟船 · 檀香×1"),
    RENTAL(R.string.merchant_preview_rental, "珊瑚买卖 · 收益 +101 · 竹纸×1"),
    FALLBACK(R.string.merchant_preview_fallback, "木材贩运 · 亏损 -19 · 朱砂×1");

    val message: String get() = buildString {
        append(settlement).append("，已领取行商奖励")
        if (this@MerchantPreviewResult == FALLBACK) append("，租借次数已耗尽，改用蒙古马，城池 楼兰，本金 55 铜")
        append("，已开启新行商")
        if (this@MerchantPreviewResult == RENTAL) append("，租借「扬帆船」剩余 2 次")
        append("，结束时间 04-12 18:30")
    }
}

internal data class TaskResultSample(val text: String, val items: String = "")

internal val courtyardCareSample = TaskResultSample("浇灌花圃：发生变异（第1棵：观赏草 → 黄野花，5/7 次）；投食锦鲤：未变异（红白，5/7 次）")

internal fun taskResultSample(taskType: String, merchantResult: MerchantPreviewResult): TaskResultSample = when (taskType) {
    "traveling_merchant" -> TaskResultSample(merchantResult.message)
    CourtyardCare.TASK_TYPE -> TaskResultSample("已出售整批花卉；已出售整批锦鲤；已补种花卉（100 铜钱）；已购买鱼苗（120 铜钱）")
    "pawn" -> TaskResultSample("典当「蓖麻」3 件，获得铜钱 15 文")
    "yeshe_checkin" -> TaskResultSample(
        "轶闻奖励已领取 · 已祈禳：求运（彩筹 x3、铜钱 x7、阅历 x4）",
        """[{"name":"彩筹","count":3},{"name":"铜钱","count":7},{"name":"阅历","count":4}]""",
    )
    "cloud_auto_read" -> TaskResultSample("随机每本 15 分钟；诡秘之主、道诡异仙 · 30 分钟")
    else -> error("没有该任务的通知示例：$taskType")
}

internal fun taskResultTitle(
    taskType: String, text: String, result: String, defaultTitle: String = LocalTaskRunner.localTaskTitle(taskType),
): String = if (taskType == CourtyardCare.TASK_TYPE && CourtyardCare.hasSale(text)) {
    if (result == "success") "庭院售卖" else "庭院售卖 · 后续操作异常"
} else defaultTitle

internal fun notificationTaskType(type: String, title: String): String {
    if (type.isNotBlank()) return type
    return when (title.substringAfterLast(" · ").removeSuffix("异常")) {
        "自动行商", "行商" -> "traveling_merchant"
        "庭院养护", "庭院售卖" -> CourtyardCare.TASK_TYPE
        else -> type
    }
}

internal fun taskRecordsUri(accountId: String): String =
    "reamicro://task-records/" + URLEncoder.encode(accountId.ifBlank { "all" }, "UTF-8")

internal fun taskProgressTag(accountId: String, taskType: String): String =
    "task-progress:${accountId.length}:$accountId:${taskType.length}:$taskType"

/** Promoted result islands are ungrouped; retain the account explicitly for deletion cleanup. */
internal fun taskNotificationBelongsToAccount(
    tag: String?, group: String?, notificationAccountId: String?, accountId: String,
): Boolean = accountId.isNotBlank() && (
    tag?.startsWith("task-progress:${accountId.length}:$accountId:") == true ||
        ((tag?.startsWith("ksu_") == true || tag?.startsWith("local_") == true) &&
            (notificationAccountId == accountId || group == "reamicro.tasks.$accountId"))
    )

internal fun taskProgressPhaseRank(phase: String): Int? = when (phase) {
    "waking" -> 0
    "running" -> 1
    "finished" -> 2
    else -> null
}

internal fun taskProgressEventAccepted(previousAt: Long, previousRank: Int, at: Long, rank: Int): Boolean =
    at > previousAt || (at == previousAt && rank >= previousRank)

/** Phase retries keep their run; a new waking/running event after the previous cycle starts another. */
internal fun taskProgressRunAt(previousRunAt: Long, previousAt: Long, previousRank: Int, at: Long, rank: Int): Long =
    if (previousRunAt <= 0L || (at > previousAt && rank <= previousRank)) at else previousRunAt

internal fun taskNotificationTitle(title: String, accountId: String, accountLabel: String): String =
    if (accountId.isBlank()) title else "${accountLabel.ifBlank { accountId }} · $title"

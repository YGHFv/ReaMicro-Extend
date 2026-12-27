package com.reamicro.fix.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Looper
import android.provider.Settings
import android.text.SpannableStringBuilder
import androidx.annotation.RequiresApi
import androidx.core.app.NotificationCompat
import com.reamicro.fix.cloud.local.MerchantTransport
import com.reamicro.fix.logging.ModuleAndroidLog
import com.reamicro.fix.ui.ModuleLauncherIcons
import com.reamicro.fix.ui.ModuleThemeValues
import java.util.concurrent.atomic.AtomicInteger

internal enum class LiveSegmentRole {
    Primary,
    Tertiary,
    Success,
    Paused,
    Error,
}

internal data class LiveProgressSegment(
    val weight: Int,
    val role: LiveSegmentRole,
)

internal data class LiveProgressPoint(
    val position: Int,
    val role: LiveSegmentRole,
)

internal data class OnlineDownloadLiveSpec(
    val segments: List<LiveProgressSegment>,
    val points: List<LiveProgressPoint>,
    val progressInTotal: Int,
    val failedSegmentIndex: Int?,
    val shortText: String,
    val isFailed: Boolean,
    val isPaused: Boolean,
    val hasPending: Boolean,
    val importConfirmed: Boolean,
    val isCancelled: Boolean,
    val isSuccess: Boolean,
    val isIndeterminate: Boolean,
    val badgeKind: NotificationBadgeKind,
    val accentHex: String,
    val batchBookStep: IslandStatusCopy.BatchBookStep?,
    val bookshelfResult: BookshelfProgressResult?,
) {
    // A successful save on pause can report 100 even when chapters are still missing.
    val showLiveProgress: Boolean
        get() = !hasPending && (progressInTotal in 1..99 || (!isPaused && !isCancelled && !isFailed))
}

internal data class TaskProgressLiveSpec(
    val segments: List<LiveProgressSegment>,
    val points: List<LiveProgressPoint>,
    val progressInTotal: Int,
    val shortText: String,
    val statusText: String,
    val isIndeterminate: Boolean = false,
    val badgeKind: NotificationBadgeKind = NotificationBadgeKind.TASK_RUN,
)

internal data class HotReloadLiveSpec(
    val segments: List<LiveProgressSegment>,
    val points: List<LiveProgressPoint>,
    val progressInTotal: Int,
    val shortText: String,
    val isIndeterminate: Boolean = false,
    val badgeKind: NotificationBadgeKind = NotificationBadgeKind.HOT_RELOAD,
)

internal object LiveNotificationRenderer {
    const val DOWNLOAD_CHANNEL_ID = "reamicro_online_completion_download"
    const val LIVE_CHANNEL_ID = "reamicro_live_updates_v2"
    private const val LEGACY_MUTED_LIVE_CHANNEL_ID = "reamicro_live_activity"
    const val LIVE_CHANNEL_NAME = "实时活动与超级岛"
    const val ACTION_OPEN_MODULE = "com.reamicro.fix.OPEN_MODULE_HOME"

    private const val MODULE_MAIN_ACTIVITY = "${CloudTaskNotifications.MODULE_PACKAGE_NAME}.ui.ModuleMainActivity"

    private const val BRAND_PRIMARY_LIGHT = 0xFF006EFF.toInt()
    private const val BRAND_PRIMARY_DARK = 0xFF66A6FF.toInt()
    private const val COLOR_SUCCESS_LIGHT = 0xFF1A9862.toInt()
    private const val COLOR_SUCCESS_DARK = 0xFF6DD5A5.toInt()
    private const val COLOR_PAUSED_LIGHT = 0xFFD47614.toInt()
    private const val COLOR_PAUSED_DARK = 0xFFFFB764.toInt()
    private const val COLOR_ERROR_LIGHT = 0xFFB3261E.toInt()
    private const val COLOR_ERROR_DARK = 0xFFF2B8B5.toInt()

    private const val HEX_PRIMARY = "#006EFF"
    private const val HEX_TERTIARY = "#6C5CD6"
    private const val HEX_SUCCESS = "#1A9862"
    private const val HEX_PAUSED = "#D47614"
    private const val HEX_ERROR = "#D93025"
    private const val HEX_SLATE = "#64748B"
    private const val DOWNLOAD_PAUSE_ACTION = "miui.focus.action_dl_pause"
    private const val DOWNLOAD_CANCEL_ACTION = "miui.focus.action_dl_cancel"
    private const val DOWNLOAD_OPEN_ACTION = "miui.focus.action_dl_open"

    const val DOWNLOAD_PREVIEW_BOOK = "诡秘之主"
    const val DOWNLOAD_PREVIEW_STEP_MILLIS = 2_200L

    data class DownloadPreviewStep(
        val progress: Int,
        val status: String,
        val previewDurationMs: Long,
        val done: Boolean = false,
        val forceFloat: Boolean = false,
    )

    val downloadPreviewSteps = listOf(
        DownloadPreviewStep(0, "准备下载", previewDurationMs = 1_900L, forceFloat = true),
        DownloadPreviewStep(16, "解析章节目录", previewDurationMs = 2_000L),
        DownloadPreviewStep(44, "下载章节 141/320", previewDurationMs = 1_900L),
        DownloadPreviewStep(86, "正在导入完整章节", previewDurationMs = 1_900L),
        DownloadPreviewStep(100, "已导入阅微", previewDurationMs = 3_100L, done = true, forceFloat = true),
    )

    internal data class IslandHintSummary(
        val title: String,
        val tag: String,
        val tagAccentHex: String,
    )

    internal data class BookshelfIslandPresentation(
        val content: String,
        val hintTitle: String,
        val hintTag: String,
    )

    private val CHAPTER_COUNT_REGEX = Regex("(?:下载|重试)?(?:新增)?章节\\s*(\\d+)\\s*/\\s*(\\d+)")
    private val PREVIEW_SEQUENCE = AtomicInteger(0)
    private const val ANDROID_17_API_LEVEL = 37
    private const val LIVE_CHIP_MAX_CHARS = 7

    fun ensureLiveChannel(manager: NotificationManager) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        // Remove legacy muted channel so Android 16 / HyperOS treats live channel as full HIGH importance.
        if (manager.getNotificationChannel(LEGACY_MUTED_LIVE_CHANNEL_ID) != null) {
            try {
                manager.deleteNotificationChannel(LEGACY_MUTED_LIVE_CHANNEL_ID)
            } catch (_: Throwable) {
                // Ignore channel cleanup failure on restricted ROM builds.
            }
        }
        val existing = manager.getNotificationChannel(LIVE_CHANNEL_ID)
        if (existing != null) return
        val channel = NotificationChannel(
            LIVE_CHANNEL_ID,
            LIVE_CHANNEL_NAME,
            NotificationManager.IMPORTANCE_HIGH,
        ).apply {
            description = "用于 Android 16+ 原生实时更新与小米超级岛的统一通道"
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    fun openModuleIntent(context: Context, requestCode: Int = 4301): PendingIntent {
        val intent = Intent(ACTION_OPEN_MODULE).apply {
            component = ComponentName(CloudTaskNotifications.MODULE_PACKAGE_NAME, MODULE_MAIN_ACTIVITY)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun openTaskRecordsIntent(context: Context, accountId: String, requestCode: Int = 4401): PendingIntent {
        val intent = Intent(CloudTaskNotifications.ACTION_OPEN_RECORDS).apply {
            component = ComponentName(CloudTaskNotifications.MODULE_PACKAGE_NAME, MODULE_MAIN_ACTIVITY)
            data = Uri.parse(taskRecordsUri(accountId))
            putExtra(CloudTaskNotifications.EXTRA_ACCOUNT_ID, accountId)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    fun promotionSettingsIntent(context: Context): Intent? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return null
        return Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).apply {
            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        }
    }

    fun onlineDownloadLiveSpec(progress: Int, status: String, done: Boolean): OnlineDownloadLiveSpec {
        val compact = status.replace(Regex("\\s+"), " ").trim()
        val pct = progress.coerceIn(0, 100)
        val bookshelf = if (done) BookshelfProgressResult.parse(compact) else null
        val partiallyImported = done && isPartiallyImportedDownload(compact)
        val isPaused = bookshelf?.let { it.title.contains("暂停") || it.title.contains("待下载") }
            ?: (compact.startsWith("已暂停") || compact.startsWith("更新已暂停"))
        val isCancelled = bookshelf?.title?.contains("停止") ?: onlineCompletionWasCancelled(compact)
        val isFailed = bookshelf?.title?.contains("未完成") ?: (partiallyImported || compact.startsWith("失败：") ||
            (done && !isPaused && !isCancelled && compact.contains("失败") && !compact.startsWith("已导入")))
        val batchBookStep = if (done) null else IslandStatusCopy.parseBatchBookStep(compact)
        val isImported = batchBookStep == null && onlineCompletionConfirmsImport(compact)
        val hasPending = done && bookshelf == null && !isFailed && !isPaused && !isCancelled &&
            IslandStatusCopy.pendingChapterCount(compact) > 0
        val isSuccess = (done || isImported) && !isFailed && !isPaused && !isCancelled && !hasPending

        val failedSegmentIndex = when {
            !isFailed -> null
            partiallyImported -> 2
            compact.contains("导入") || compact.contains("生成") -> 3
            compact.contains("目录") -> 1
            compact.contains("详情") -> 0
            else -> 2
        }

        val shortText = when {
            bookshelf != null -> HyperFocusProtocolV3.compactIslandRightLabel(bookshelfReportShortText(bookshelf.title, bookshelf.summary))
            partiallyImported || (isFailed && !compact.startsWith("失败：") && IslandStatusCopy.pendingChapterCount(compact) > 0) -> "部分失败"
            isFailed -> "下载失败"
            isPaused -> "已暂停"
            isCancelled -> "已取消"
            hasPending -> "待下载"
            batchBookStep != null -> "$pct%"
            isImported -> "已导入"
            isSuccess -> "已完成"
            compact.contains("导入") -> "导入中"
            compact.contains("生成") -> "生成中"
            compact.contains("重试") -> if (pct > 0) "$pct%" else "重试中"
            compact.contains("目录") -> "解析中"
            compact.contains("详情") || compact.contains("准备") -> "准备中"
            pct > 0 -> "$pct%"
            else -> "准备中"
        }

        val segments = when {
            isSuccess -> listOf(
                LiveProgressSegment(10, LiveSegmentRole.Success),
                LiveProgressSegment(10, LiveSegmentRole.Success),
                LiveProgressSegment(60, LiveSegmentRole.Success),
                LiveProgressSegment(20, LiveSegmentRole.Success),
            )
            isPaused || hasPending -> listOf(
                LiveProgressSegment(10, LiveSegmentRole.Tertiary),
                LiveProgressSegment(10, LiveSegmentRole.Tertiary),
                LiveProgressSegment(60, LiveSegmentRole.Paused),
                LiveProgressSegment(20, LiveSegmentRole.Paused),
            )
            else -> listOf(
                LiveProgressSegment(10, LiveSegmentRole.Tertiary),
                LiveProgressSegment(10, LiveSegmentRole.Tertiary),
                LiveProgressSegment(60, LiveSegmentRole.Primary),
                LiveProgressSegment(20, LiveSegmentRole.Primary),
            )
        }
        val points = listOf(
            LiveProgressPoint(10, if (isSuccess) LiveSegmentRole.Success else LiveSegmentRole.Tertiary),
            LiveProgressPoint(20, if (isSuccess) LiveSegmentRole.Success else LiveSegmentRole.Primary),
            LiveProgressPoint(80, if (isFailed && failedSegmentIndex == 3) LiveSegmentRole.Error else LiveSegmentRole.Success),
        )

        val accentHex = when {
            isFailed -> HEX_ERROR
            isPaused || hasPending -> HEX_PAUSED
            isSuccess -> HEX_SUCCESS
            else -> HEX_PRIMARY
        }

        val isInitializing = !done && !isFailed && !isPaused && !isCancelled && !isSuccess &&
            pct == 0 && !CHAPTER_COUNT_REGEX.containsMatchIn(compact) && !compact.contains("目录")

        val badgeKind = when {
            isFailed -> NotificationBadgeKind.ERROR
            isPaused || isCancelled || hasPending -> NotificationBadgeKind.PAUSED
            isSuccess -> NotificationBadgeKind.SUCCESS
            compact.contains("导入") || compact.contains("生成") -> NotificationBadgeKind.IMPORT
            compact.contains("目录") -> NotificationBadgeKind.TOC
            else -> NotificationBadgeKind.DOWNLOAD
        }

        return OnlineDownloadLiveSpec(
            segments = segments,
            points = points,
            // OnlineProgressState already tracks overall progress, including the first partial import.
            progressInTotal = if (isSuccess) 100 else pct,
            failedSegmentIndex = failedSegmentIndex,
            shortText = shortText,
            isFailed = isFailed,
            isPaused = isPaused,
            hasPending = hasPending,
            importConfirmed = isImported,
            isCancelled = isCancelled,
            isSuccess = isSuccess,
            isIndeterminate = isInitializing,
            badgeKind = badgeKind,
            accentHex = accentHex,
            batchBookStep = batchBookStep,
            bookshelfResult = bookshelf,
        )
    }

    fun onlineDownloadIslandShortText(
        progress: Int,
        status: String,
        done: Boolean,
        spec: OnlineDownloadLiveSpec = onlineDownloadLiveSpec(progress, status, done),
        bookName: String = "",
        notificationKey: String = "",
    ): String = IslandStatusCopy.onlineIslandShortText(progress, status, done, spec, bookName, notificationKey)

    /**
     * Rich Android 16+ Live Activity status-bar chip copy (<=7 chars per Android 16 `setShortCriticalText`),
     * conveying concrete stage + progress without over-abbreviating.
     */
    fun onlineDownloadLiveChipText(
        progress: Int,
        status: String,
        done: Boolean,
        bookName: String = "",
        notificationKey: String = "",
    ): String {
        val compact = status.replace(Regex("\\s+"), " ").trim()
        val pct = progress.coerceIn(0, 100)
        val spec = onlineDownloadLiveSpec(progress, status, done)
        val step = downloadStepLabel(compact)
        return when {
            spec.bookshelfResult != null || spec.isFailed -> spec.shortText
            !done && IslandStatusCopy.isPausingInFlight(compact) -> "暂停中"
            !done && compact.startsWith("正在取消") -> "取消中"
            spec.isPaused -> if (pct in 1..99) "暂停 $pct%" else "下载暂停"
            spec.isCancelled -> "下载取消"
            spec.hasPending -> spec.shortText
            spec.batchBookStep != null || (!done && isBookshelfBatchContext(bookName, compact, notificationKey)) -> "书架 $pct%"
            done || spec.isSuccess -> "下载完成"
            step != null -> step
            compact.contains("导入") -> "导入书架"
            compact.contains("生成") -> "生成书籍"
            compact.contains("重试") -> if (pct > 0) "重试 $pct%" else "章节重试"
            compact.contains("目录") -> "解析目录"
            compact.contains("详情") || compact.contains("准备") -> "准备下载"
            pct > 0 -> "下载 $pct%"
            else -> "准备下载"
        }
    }

    /** Rich Android 16+ Live Activity sub-header aligned with `在线下载` / `书架更新` naming. */
    fun onlineDownloadLiveSubText(
        status: String,
        done: Boolean,
        bookName: String = "",
        notificationKey: String = "",
    ): String {
        val compact = status.replace(Regex("\\s+"), " ").trim()
        if (done && BookshelfProgressResult.parse(compact) != null) return "书架更新"
        if (!done && isBookshelfBatchContext(bookName, compact, notificationKey)) return "书架更新"
        if (done || compact.startsWith("失败：") || compact.startsWith("已暂停") ||
            compact.startsWith("更新已暂停") || onlineCompletionWasCancelled(compact) ||
            compact.startsWith("已导入") || compact.contains("已导入阅微")
        ) {
            return "在线下载"
        }
        val step = downloadStepLabel(compact)
        return when {
            IslandStatusCopy.isPausingInFlight(compact) -> "在线下载 · 正在暂停"
            compact.startsWith("正在取消") -> "在线下载 · 正在取消"
            step != null -> "在线下载 · $step"
            compact.contains("导入") || compact.contains("生成") -> "在线下载 · 导入书架"
            compact.contains("重试") -> "在线下载 · 重试下载"
            CHAPTER_COUNT_REGEX.containsMatchIn(compact) -> "在线下载 · 章节下载"
            compact.contains("目录") -> "在线下载 · 获取目录"
            compact.contains("详情") || compact.contains("准备") -> "在线下载 · 获取信息"
            else -> "在线下载"
        }
    }

    /** High-information Android 16+ Live Activity body text showing chapter remaining / stage detail. */
    fun onlineDownloadLiveBodyText(
        status: String,
        progress: Int,
        done: Boolean,
        bookName: String = "",
        notificationKey: String = "",
    ): String {
        val compact = status.replace(Regex("\\s+"), " ").trim()
        val pct = progress.coerceIn(0, 100)
        val spec = onlineDownloadLiveSpec(progress, status, done)
        return when {
            spec.bookshelfResult != null -> spec.bookshelfResult.summary
            spec.isFailed -> compact.removePrefix("失败：").trim().ifBlank { "下载中断，点击查看原因" }
            !done && IslandStatusCopy.isPausingInFlight(compact) -> compact.ifBlank { "正在暂停 · 保存已完成章节" }
            !done && compact.startsWith("正在取消") -> compact
            spec.isPaused || spec.isCancelled -> onlineCompletionDownloadText(bookName, compact, pct, done).toString()
            spec.batchBookStep != null -> compact
            !done && isBookshelfBatchContext(bookName, compact, notificationKey) -> compact.ifBlank { "正在检查书架更新 · $pct%" }
            spec.hasPending -> compact
            done || spec.isSuccess -> onlineCompletionDownloadText(bookName, compact, pct, true).toString()
            downloadStepLabel(compact) != null -> compact
            else -> {
                val match = CHAPTER_COUNT_REGEX.find(compact)
                when {
                    match != null -> {
                        val cur = match.groupValues[1].toIntOrNull() ?: 0
                        val total = match.groupValues[2].toIntOrNull() ?: 0
                        val remaining = (total - cur).coerceAtLeast(0)
                        val verb = if (compact.contains("重试")) "正在重试第" else "正在下载第"
                        val detail = if (total > 0 && remaining > 0) {
                            "$verb $cur / $total 章 · 剩余 $remaining 章"
                        } else {
                            "$verb ${match.groupValues[1]} / ${match.groupValues[2]} 章"
                        }
                        detail + failedCountLabel(compact)
                    }
                    compact.contains("导入") || compact.contains("生成") -> "正在整理并导入阅微书架"
                    compact.contains("目录") -> "正在获取全书目录，准备下载章节"
                    compact.contains("详情") || compact.contains("准备") -> "正在获取书籍信息"
                    pct > 0 -> "正在下载章节 · 已完成 $pct%"
                    else -> "正在准备下载"
                }
            }
        }
    }

    fun onlineDownloadProgressTitle(
        progress: Int,
        status: String,
        done: Boolean,
        spec: OnlineDownloadLiveSpec = onlineDownloadLiveSpec(progress, status, done),
    ): String {
        if (done || spec.isFailed || spec.isPaused || spec.isCancelled || spec.isSuccess) {
            return spec.shortText
        }
        val compact = status.replace(Regex("\\s+"), " ").trim()
        if (IslandStatusCopy.isPausingInFlight(compact)) return "暂停中 · ${progress.coerceIn(0, 100)}%"
        if (compact.startsWith("正在取消")) return "取消中 · ${progress.coerceIn(0, 100)}%"
        spec.batchBookStep?.let { return "${it.bookProgress}本 · ${spec.progressInTotal}%" }
        Regex("已检查\\s*([\\d/]+)\\s*本").find(compact)?.let {
            return "${it.groupValues[1]}本 · ${progress.coerceIn(0, 100)}%"
        }
        val match = CHAPTER_COUNT_REGEX.find(compact)
        return if (match != null) {
            "${match.groupValues[1]}/${match.groupValues[2]} · ${progress.coerceIn(0, 100)}%"
        } else {
            "${spec.shortText} · ${progress.coerceIn(0, 100)}%"
        }
    }

    fun compactIslandLeftLabel(raw: String, fallback: String): String {
        val candidate = HyperFocusProtocolV3.compactIslandLabel(raw)
        return candidate.ifEmpty { HyperFocusProtocolV3.compactIslandLabel(fallback) }
    }

    fun taskProgressLiveSpec(phase: String): TaskProgressLiveSpec {
        val waking = phase == "waking"
        return TaskProgressLiveSpec(
            segments = listOf(
                LiveProgressSegment(30, LiveSegmentRole.Tertiary),
                LiveProgressSegment(70, LiveSegmentRole.Primary),
            ),
            points = listOf(LiveProgressPoint(30, LiveSegmentRole.Primary)),
            progressInTotal = if (waking) 30 else 70,
            shortText = if (waking) "唤醒中" else "执行中",
            statusText = if (waking) "已启动，正在准备运行环境" else "正在执行自动化任务",
            isIndeterminate = waking,
            badgeKind = NotificationBadgeKind.TASK_RUN,
        )
    }

    fun taskProgressLiveChipText(taskType: String, phase: String): String {
        val waking = phase == "waking"
        val prefix = when (taskType) {
            "yeshe_checkin" -> "轶闻"
            "yeshe_draw_card" -> "祈愿"
            "cloud_auto_read" -> "阅读"
            "traveling_merchant" -> "行商"
            "pawn" -> "典当"
            "courtyard_care" -> "庭院"
            else -> "任务"
        }
        if (waking) return "${prefix}准备"
        return when (taskType) {
            "yeshe_checkin" -> "轶闻领奖"
            "yeshe_draw_card" -> "自动祈愿"
            "cloud_auto_read" -> "上报时长"
            "traveling_merchant" -> "行程处理"
            "pawn" -> "期物典当"
            "courtyard_care" -> "庭院养护"
            else -> "${prefix}执行"
        }
    }

    fun taskProgressLiveBodyText(taskType: String, phase: String): String =
        IslandStatusCopy.taskProgressContent(phase, taskType)

    fun hotReloadLiveChipText(finished: Boolean, progress: Int = if (finished) 100 else 45): String =
        if (finished) "重载完成" else "热重载 ${progress.coerceIn(1, 99)}%"

    fun hotReloadLiveBodyText(finished: Boolean, message: String): String =
        message.trim().ifBlank {
            if (finished) "模块更新已完成，点击返回阅微"
            else "正在更新模块，请稍候"
        }

    fun taskIslandLeftLabel(taskType: String): String = when (taskType) {
        "yeshe_checkin" -> "每日轶闻"
        "yeshe_draw_card" -> "自动祈愿"
        "cloud_auto_read" -> "自动阅读"
        "traveling_merchant" -> "自动行商"
        "pawn" -> "期物典当"
        "courtyard_care" -> "庭院养护"
        else -> "自动任务"
    }

    fun taskResultShortText(taskType: String, result: String, text: String): String =
        IslandStatusCopy.presentTaskResult(taskType, result, text).shortText

    fun bookshelfReportShortText(title: String, summary: String): String =
        IslandStatusCopy.bookshelfShortText(title, summary)

    /**
     * Clips [raw] cleanly to fit Xiaomi HyperOS 3 expanded Super Island single-line `iconTextInfo`
     * width (`maxCjkUnits` full-width characters, where ASCII counts as 0.5 full-width unit).
     */
    fun compactIslandSingleLine(raw: String, maxCjkUnits: Int = 12): String {
        val cleaned = raw.replace(Regex("\\s+"), " ").trim()
        if (cleaned.isEmpty()) return ""
        val maxHalfUnits = (maxCjkUnits * 2).coerceAtLeast(2)
        var units = 0
        val out = StringBuilder(cleaned.length)
        var i = 0
        while (i < cleaned.length) {
            val ch = cleaned[i]
            val step = if (ch.code in 0x20..0x7E) 1 else 2
            if (units + step > maxHalfUnits) {
                while (out.isNotEmpty() && units + 2 > maxHalfUnits) {
                    val last = out[out.length - 1]
                    units -= if (last.code in 0x20..0x7E) 1 else 2
                    out.deleteCharAt(out.length - 1)
                }
                return out.toString().trimEnd(' ', '·', '，', ',', '、', '：', ':') + "…"
            }
            out.append(ch)
            units += step
            i++
        }
        return out.toString()
    }

    fun onlineDownloadIslandContent(
        status: String,
        progress: Int,
        done: Boolean,
        compactTwoButtonLayout: Boolean,
        spec: OnlineDownloadLiveSpec = onlineDownloadLiveSpec(progress, status, done),
        bookName: String = "",
        notificationKey: String = "",
    ): String = IslandStatusCopy.onlineIslandContent(
        status, progress, done, compactTwoButtonLayout, spec, bookName, notificationKey,
    )

    fun taskProgressIslandContent(phase: String, taskType: String = ""): String =
        IslandStatusCopy.taskProgressContent(phase, taskType)

    fun taskResultIslandContent(
        taskType: String,
        result: String,
        content: String,
        itemsJson: String,
    ): String = IslandStatusCopy.presentTaskResult(taskType, result, content, itemsJson).content

    fun hotReloadIslandContent(finished: Boolean, canReturnToHost: Boolean = true): String = when {
        finished && canReturnToHost -> "更新已完成，可返回阅微"
        finished -> "更新已完成，可进入模块查看"
        else -> "正在加载新版本，请稍候"
    }

    fun bookshelfIslandPresentation(title: String, summary: String): BookshelfIslandPresentation =
        IslandStatusCopy.bookshelfPresentation(title, summary)

    fun onlineDownloadIslandHint(
        spec: OnlineDownloadLiveSpec,
        progress: Int,
        status: String = "",
    ): IslandHintSummary = IslandStatusCopy.onlineIslandHint(spec, progress, status)

    fun taskResultIslandAccentHex(result: String, taskType: String, text: String): String =
        IslandStatusCopy.presentTaskResult(taskType, result, text).accentHex

    fun taskResultIslandHint(
        taskType: String,
        result: String,
        content: String,
        itemsJson: String,
    ): IslandHintSummary = IslandStatusCopy.presentTaskResult(taskType, result, content, itemsJson).hint

    fun hotReloadLiveSpec(finished: Boolean): HotReloadLiveSpec = HotReloadLiveSpec(
        segments = listOf(
            LiveProgressSegment(50, LiveSegmentRole.Primary),
            LiveProgressSegment(50, if (finished) LiveSegmentRole.Success else LiveSegmentRole.Tertiary),
        ),
        points = listOf(LiveProgressPoint(50, if (finished) LiveSegmentRole.Success else LiveSegmentRole.Primary)),
        progressInTotal = if (finished) 100 else 45,
        shortText = if (finished) "已重载" else "热重载",
        isIndeterminate = false,
        badgeKind = if (finished) NotificationBadgeKind.SUCCESS else NotificationBadgeKind.HOT_RELOAD,
    )

    fun ensureDownloadChannel(manager: NotificationManager, style: NotificationStyle): String {
        if (style != NotificationStyle.STANDARD) {
            ensureLiveChannel(manager)
            return LIVE_CHANNEL_ID
        }
        manager.createNotificationChannel(
            NotificationChannel(DOWNLOAD_CHANNEL_ID, "在线补全", NotificationManager.IMPORTANCE_LOW),
        )
        return DOWNLOAD_CHANNEL_ID
    }

    fun buildOnlineCompletionNotification(
        context: Context,
        config: NotificationStyleConfig,
        channelId: String,
        id: Int,
        key: String,
        cancellable: Boolean,
        bookName: String,
        status: String,
        progress: Int,
        done: Boolean,
        isForegroundService: Boolean,
        forceFloat: Boolean? = null,
        customPauseIntent: PendingIntent? = null,
        customCancelIntent: PendingIntent? = null,
        deleteIntent: PendingIntent? = null,
    ): Notification {
        val style = config.style
        val builder = Notification.Builder(context, channelId)
        if (isForegroundService && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
        }

        val spec = onlineDownloadLiveSpec(progress, status, done)
        val finished = done || spec.isSuccess
        val isDark = isDarkMode(context)
        val keepPromotedOngoing = !finished
        val showActiveProgress = !finished && !spec.isFailed && !spec.isPaused && !spec.isCancelled
        val isBatch = isBookshelfBatchContext(bookName, status, key)
        val pausing = showActiveProgress && IslandStatusCopy.isPausingInFlight(status)
        val cancelling = showActiveProgress && status.trimStart().startsWith("正在取消")
        val effectiveBadgeKind = when {
            pausing || cancelling || spec.hasPending -> NotificationBadgeKind.PAUSED
            isBatch && showActiveProgress -> NotificationBadgeKind.BOOKSHELF
            else -> spec.badgeKind
        }
        val effectiveGlyphMotion = IslandGlyphMotion.forBadge(effectiveBadgeKind)
        val semanticAccentHex = when {
            spec.bookshelfResult != null -> BookshelfUpdateNotifications.islandPayload(
                spec.bookshelfResult.title,
                spec.bookshelfResult.summary,
                outerGlow = false,
            ).accentHex
            spec.isCancelled || cancelling -> HEX_SLATE
            spec.isFailed -> HEX_ERROR
            spec.isPaused || pausing || spec.hasPending -> HEX_PAUSED
            isBatch && showActiveProgress -> IslandStatusCopy.HEX_BOOKSHELF
            spec.isSuccess -> HEX_SUCCESS
            else -> null
        }
        val stateAccentColor = semanticAccentHex?.let { resolveSemanticAccentColor(it, isDark) }
            ?: resolveAppAccentColor(context, isDark)
        val titleText = onlineCompletionDownloadTitle(bookName, progress, status, finished)
        val contentText = onlineCompletionDownloadText(bookName, status, progress, finished)
        val stageSubText = onlineCompletionStageSubText(status, finished, bookName, key)
        val bigText = onlineCompletionDownloadBigText(bookName, status, progress, finished, key)
        val moduleTapIntent = openModuleIntent(context, requestCode = 4300 + (id and 0xFF))

        builder
            .setReaMicroSmallIcon()
            .setContentTitle(titleText)
            .setContentText(contentText)
            .setSubText(stageSubText)
            .setColor(stateAccentColor)
            .setLargeIcon(
                NotificationBadgeIcons.renderLargeBadgeIcon(
                    kind = effectiveBadgeKind,
                    accentColor = stateAccentColor,
                    isDark = isDark,
                    slot = if (style == NotificationStyle.LIVE_ACTIVITY) {
                        NotificationIconSlot.LIVE_CARD_BADGE
                    } else {
                        NotificationIconSlot.STANDARD_LARGE_BADGE
                    },
                    context = context,
                    glyphMotion = effectiveGlyphMotion,
                ),
            )
            .setContentIntent(moduleTapIntent)
            .setOnlyAlertOnce(forceFloat != true && !finished)
            .setOngoing(keepPromotedOngoing)
            .setShowWhen(true)
            .setAutoCancel(finished)
            .setTimeoutAfter(onlineCompletionTimeoutMillis(finished, status, config.downloadAutoClearSeconds))
        if (deleteIntent != null) {
            builder.setDeleteIntent(deleteIntent)
        } else {
            NotificationDismissals.attach(context, builder, NotificationDismissals.downloadToken(id, key))
        }

        val pausePi = customPauseIntent ?: OnlineCompletionNotificationActions.pauseIntent(context, id, key)
        val cancelPi = customCancelIntent ?: OnlineCompletionNotificationActions.cancelIntent(context, id, key)

        if (showActiveProgress && cancellable && !cancelling) {
            if (!pausing) {
                builder.addAction(Notification.Action.Builder(null, "暂停", pausePi).build())
            }
            builder.addAction(Notification.Action.Builder(null, "取消", cancelPi).build())
        } else if (finished && style != NotificationStyle.MI_ISLAND) {
            builder.addAction(Notification.Action.Builder(null, "进入模块", moduleTapIntent).build())
        }

        when (style) {
            NotificationStyle.STANDARD -> {
                builder.setStyle(Notification.BigTextStyle().bigText(bigText).setSummaryText(stageSubText))
                if (showActiveProgress) {
                    builder.setProgress(100, progress, spec.isIndeterminate)
                }
            }
            NotificationStyle.LIVE_ACTIVITY -> applyOnlineDownloadLiveStyle(
                context = context,
                builder = builder,
                config = config,
                spec = spec,
                stateAccentColor = semanticAccentHex?.let { stateAccentColor },
                effectiveBadgeKind = effectiveBadgeKind,
                glyphMotion = effectiveGlyphMotion,
                bookName = bookName,
                notificationKey = key,
                status = status,
                done = finished,
                titleText = titleText,
                bigText = bigText,
                progress = progress,
                keepPromotedOngoing = keepPromotedOngoing,
                showActiveProgress = showActiveProgress,
            )
            NotificationStyle.MI_ISLAND -> {
                if (showActiveProgress) builder.setProgress(100, progress, false)
                val payload = onlineDownloadIslandPayload(
                    bookName, status, progress, done, cancellable, config.miIslandOuterGlow, forceFloat,
                    spec = spec, ticker = titleText.toString(), notificationKey = key,
                )
                val bindings = payload.actions.map { action ->
                    val intent = when (action.key) {
                        DOWNLOAD_PAUSE_ACTION -> pausePi
                        DOWNLOAD_CANCEL_ACTION -> cancelPi
                        DOWNLOAD_OPEN_ACTION -> moduleTapIntent
                        else -> error("Unknown download action ${action.key}")
                    }
                    HyperFocusProtocolV3.ActionBinding(action, intent)
                }
                builder.addExtras(HyperFocusProtocolV3.buildExtrasBundle(context, payload, bindings))
            }
        }
        val built = builder.build()
        if (style == NotificationStyle.LIVE_ACTIVITY && Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            com.reamicro.fix.logging.ModuleAndroidLog.legacy(
                "ReaMicroNotify",
                "live notification built style=$style promotable=${built.hasPromotableCharacteristics()} ongoing=$keepPromotedOngoing progress=$progress",
            )
        }
        return built
    }

    private fun applyOnlineDownloadLiveStyle(
        context: Context,
        builder: Notification.Builder,
        config: NotificationStyleConfig,
        spec: OnlineDownloadLiveSpec,
        stateAccentColor: Int?,
        effectiveBadgeKind: NotificationBadgeKind,
        glyphMotion: IslandGlyphMotion,
        bookName: String,
        notificationKey: String,
        status: String,
        done: Boolean,
        titleText: CharSequence,
        bigText: CharSequence,
        progress: Int,
        keepPromotedOngoing: Boolean,
        showActiveProgress: Boolean,
    ) {
        val liveSubText = onlineDownloadLiveSubText(status, done, bookName, notificationKey)
        val liveBodyText = onlineDownloadLiveBodyText(status, progress, done, bookName, notificationKey)
        val liveChipText = onlineDownloadLiveChipText(progress, status, done, bookName, notificationKey)
        if (!spec.showLiveProgress) {
            applyAndroid16TerminalLiveStyle(
                context = context,
                builder = builder,
                contentText = liveBodyText,
                expandedText = bigText,
                summarySubText = liveSubText,
                dynamicColor = config.liveActivityDynamicColor,
                accentColor = stateAccentColor ?: resolveAppAccentColor(context, isDarkMode(context), config.liveActivityDynamicColor),
                badgeKind = effectiveBadgeKind,
                glyphMotion = glyphMotion,
                titleText = titleText,
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            builder
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setContentText(liveBodyText)
            val titleRole = when {
                spec.isFailed -> LiveSegmentRole.Error
                spec.isPaused || spec.isCancelled -> LiveSegmentRole.Paused
                spec.isSuccess -> LiveSegmentRole.Success
                else -> LiveSegmentRole.Primary
            }
            applyAndroid16ProgressStyle(
                context = context,
                builder = builder,
                segments = spec.segments,
                points = spec.points,
                progressInTotal = spec.progressInTotal,
                failedSegmentIndex = spec.failedSegmentIndex,
                shortText = liveChipText,
                isOngoing = keepPromotedOngoing,
                dynamicColor = config.liveActivityDynamicColor,
                fallbackBrandColor = stateAccentColor,
                subText = liveSubText,
                titleText = titleText,
                semanticTitleRole = titleRole,
                isIndeterminate = spec.isIndeterminate,
                badgeKind = effectiveBadgeKind,
                glyphMotion = glyphMotion,
            )
        } else {
            builder.setStyle(Notification.BigTextStyle().bigText(bigText).setSummaryText(liveSubText))
            if (showActiveProgress) {
                builder.setProgress(100, progress, spec.isIndeterminate)
            }
        }
    }

    internal fun onlineDownloadIslandPayload(
        bookName: String,
        status: String,
        progress: Int,
        done: Boolean,
        cancellable: Boolean,
        outerGlow: Boolean,
        forceFloat: Boolean? = null,
        spec: OnlineDownloadLiveSpec = onlineDownloadLiveSpec(progress, status, done),
        ticker: String = "",
        notificationKey: String = "",
    ): HyperFocusProtocolV3.Payload {
        spec.bookshelfResult?.let { result ->
            return BookshelfUpdateNotifications.islandPayload(result.title, result.summary, outerGlow, DOWNLOAD_OPEN_ACTION)
                .copy(enableFloat = forceFloat ?: true, islandFirstFloat = forceFloat ?: true)
        }
        val finished = done || spec.isSuccess
        val showActiveProgress = !finished && !spec.isFailed && !spec.isPaused && !spec.isCancelled
        val hasDownloadControls = showActiveProgress && cancellable
        val cleanBook = bookName.replace(Regex("\\s+"), " ").trim().ifBlank { "在线补全" }
        val isBatch = IslandStatusCopy.isBookshelfBatch(cleanBook, notificationKey)
        val pausing = showActiveProgress && IslandStatusCopy.isPausingInFlight(status)
        val cancelling = showActiveProgress && status.trimStart().startsWith("正在取消")
        val hasPending = spec.hasPending
        val accentHex = when {
            spec.isCancelled || cancelling -> HEX_SLATE
            pausing || hasPending -> HEX_PAUSED
            isBatch && showActiveProgress -> IslandStatusCopy.HEX_BOOKSHELF
            else -> spec.accentHex
        }
        val badgeKind = when {
            pausing || cancelling || hasPending -> NotificationBadgeKind.PAUSED
            isBatch && showActiveProgress -> NotificationBadgeKind.BOOKSHELF
            else -> spec.badgeKind
        }
        val islandContent = onlineDownloadIslandContent(
            status,
            progress,
            done,
            compactTwoButtonLayout = hasDownloadControls,
            spec = spec,
            bookName = cleanBook,
            notificationKey = notificationKey,
        )
        val percentText = "${progress.coerceIn(0, 100)}%"
        val bodyShowsPercent = Regex("(?<!\\d)${Regex.escape(percentText)}(?!\\d)").containsMatchIn(islandContent)
        val batchStep = spec.batchBookStep
        val secondaryText = when {
            !showActiveProgress -> ""
            batchStep != null -> "${batchStep.bookProgress}本"
            progress > 0 && !bodyShowsPercent -> percentText
            else -> ""
        }
        val payload = HyperFocusProtocolV3.Payload(
            title = cleanBook,
            content = islandContent,
            shortText = onlineDownloadIslandShortText(progress, status, done, spec, cleanBook, notificationKey),
            subContent = secondaryText,
            islandLeftText = IslandStatusCopy.onlineIslandLeftLabel(cleanBook, status, notificationKey),
            ticker = ticker.ifBlank { onlineCompletionDownloadTitle(bookName, progress, status, finished).toString() },
            progress = spec.progressInTotal.takeIf { showActiveProgress },
            isOngoing = showActiveProgress,
            outerGlow = outerGlow,
            enableFloat = forceFloat ?: finished,
            islandFirstFloat = forceFloat ?: !showActiveProgress,
            accentHex = accentHex,
            badgeKind = badgeKind,
            business = if (isBatch) "reamicro_bookshelf" else "reamicro_download",
        )
        if (hasDownloadControls) {
            return payload.copy(
                template = HyperFocusProtocolV3.CardTemplate.PROGRESS_ACTIONS,
                actions = listOf(
                    HyperFocusProtocolV3.ActionSpec(
                        key = DOWNLOAD_PAUSE_ACTION,
                        title = "暂停",
                        accentHex = accentHex,
                        iconKind = HyperFocusProtocolV3.ActionIconKind.PAUSE,
                        isProgressButton = true,
                    ),
                    HyperFocusProtocolV3.ActionSpec(
                        key = DOWNLOAD_CANCEL_ACTION,
                        title = "取消",
                        iconKind = HyperFocusProtocolV3.ActionIconKind.CANCEL,
                    ),
                ),
            )
        }
        if (showActiveProgress) {
            return payload.copy(
                template = HyperFocusProtocolV3.CardTemplate.MULTI_PROGRESS,
                progressTitle = onlineDownloadProgressTitle(progress, status, done, spec),
                progressPoints = 4,
            )
        }
        val hint = onlineDownloadIslandHint(spec, progress, status)
        return payload.copy(
            template = HyperFocusProtocolV3.CardTemplate.HINT_ACTION,
            hintTitle = hint.title,
            hintTag = hint.tag,
            hintTagAccentHex = hint.tagAccentHex,
            highlightShortText = spec.isSuccess || spec.isFailed || spec.isPaused || spec.isCancelled || hasPending,
            actions = listOf(
                HyperFocusProtocolV3.ActionSpec(
                    key = DOWNLOAD_OPEN_ACTION,
                    title = "进入模块",
                    highlighted = true,
                    accentHex = accentHex,
                    iconKind = HyperFocusProtocolV3.ActionIconKind.OPEN,
                    useLauncherIcon = true,
                ),
            ),
        )
    }

    @RequiresApi(Build.VERSION_CODES.BAKLAVA)
    fun applyAndroid16ProgressStyle(
        context: Context,
        builder: Notification.Builder,
        segments: List<LiveProgressSegment>,
        progressInTotal: Int,
        failedSegmentIndex: Int?,
        shortText: String,
        isOngoing: Boolean,
        dynamicColor: Boolean,
        fallbackBrandColor: Int? = null,
        points: List<LiveProgressPoint> = emptyList(),
        subText: String? = null,
        titleText: CharSequence? = null,
        semanticTitleRole: LiveSegmentRole? = null,
        isIndeterminate: Boolean = false,
        badgeKind: NotificationBadgeKind = NotificationBadgeKind.DOWNLOAD,
        glyphMotion: IslandGlyphMotion? = null,
    ) {
        val isDark = isDarkMode(context)
        val useSemanticApi = dynamicColor && fallbackBrandColor == null && Build.VERSION.SDK_INT >= ANDROID_17_API_LEVEL
        val trackerColor = fallbackBrandColor ?: resolveAppAccentColor(context, isDark, dynamicColor)
        val totalWeight = segments.sumOf { it.weight.coerceAtLeast(1) }.coerceAtLeast(1)

        val nativeSegments = segments.mapIndexed { index, seg ->
            val effectiveRole = if (index == failedSegmentIndex) LiveSegmentRole.Error else seg.role
            Notification.ProgressStyle.Segment(seg.weight.coerceAtLeast(1)).apply {
                setId(index + 1)
                if (useSemanticApi) {
                    applySegmentSemanticStyle(this, effectiveRole)
                } else {
                    setColor(resolveRoleColor(effectiveRole, trackerColor, isDark))
                }
            }
        }
        val nativePoints = points.mapIndexedNotNull { index, pt ->
            val pos = pt.position
            if (pos <= 0 || pos >= totalWeight) return@mapIndexedNotNull null
            Notification.ProgressStyle.Point(pos).apply {
                setId(100 + index + 1)
                if (useSemanticApi) {
                    applyPointSemanticStyle(this, pt.role)
                } else {
                    setColor(resolveRoleColor(pt.role, trackerColor, isDark))
                }
            }
        }

        val clampedProgress = progressInTotal.coerceIn(0, totalWeight)
        val style = Notification.ProgressStyle()
            .setProgressSegments(nativeSegments)
            .setProgressPoints(nativePoints)
            .setStyledByProgress(true)

        if (isIndeterminate) {
            style.setProgressIndeterminate(true)
        } else {
            style
                .setProgress(clampedProgress)
                .setProgressTrackerIcon(
                    NotificationBadgeIcons.renderProgressTrackerIcon(
                        kind = badgeKind,
                        accentColor = trackerColor,
                        isDark = isDark,
                        context = context,
                        glyphMotion = glyphMotion,
                    ),
                )
                .setProgressEndIcon(
                    NotificationBadgeIcons.renderProgressEndIcon(
                        accentColor = trackerColor,
                        isDark = isDark,
                        reached = clampedProgress >= totalWeight,
                    ),
                )
        }

        builder
            .setStyle(style)
            .setColor(trackerColor)
            .setColorized(false)
            .setShowWhen(true)
            .setLargeIcon(
                NotificationBadgeIcons.renderLargeBadgeIcon(
                    kind = badgeKind,
                    accentColor = trackerColor,
                    isDark = isDark,
                    slot = NotificationIconSlot.LIVE_CARD_BADGE,
                    context = context,
                    glyphMotion = glyphMotion,
                ),
            )
        // Android 16.0 supports the AndroidX extra. The framework setter requires 16.1.
        builder.extras.putBoolean(NotificationCompat.EXTRA_REQUEST_PROMOTED_ONGOING, isOngoing)
        if (isOngoing && shortText.isNotBlank()) {
            builder.setShortCriticalText(shortText.take(LIVE_CHIP_MAX_CHARS))
        }
        if (!subText.isNullOrBlank()) {
            builder.setSubText(subText)
        }
        if (useSemanticApi && semanticTitleRole != null && !titleText.isNullOrBlank()) {
            applySemanticTitleAnnotation(builder, titleText, semanticTitleRole)
        }
    }

    /**
     * Applies native Android 16+ `BigTextStyle` presentation for settled/one-shot notifications
     * under [NotificationStyle.LIVE_ACTIVITY]: keeps the flat `LIVE_CARD_BADGE` large icon and
     * Android 17 semantic title annotation without requesting an unsupported status bar chip.
     */
    fun applyAndroid16TerminalLiveStyle(
        context: Context,
        builder: Notification.Builder,
        contentText: CharSequence,
        expandedText: CharSequence,
        summarySubText: String?,
        dynamicColor: Boolean,
        accentColor: Int,
        badgeKind: NotificationBadgeKind,
        glyphMotion: IslandGlyphMotion? = null,
        titleText: CharSequence,
    ) {
        val isDark = isDarkMode(context)
        builder
            .setContentText(contentText)
            .setColor(accentColor)
            .setColorized(false)
            .setLargeIcon(
                NotificationBadgeIcons.renderLargeBadgeIcon(
                    kind = badgeKind,
                    accentColor = accentColor,
                    isDark = isDark,
                    slot = NotificationIconSlot.LIVE_CARD_BADGE,
                    context = context,
                    glyphMotion = glyphMotion,
                ),
            )
            .setStyle(
                Notification.BigTextStyle()
                    .bigText(expandedText)
                    .apply { if (!summarySubText.isNullOrBlank()) setSummaryText(summarySubText) },
            )
        if (!summarySubText.isNullOrBlank()) {
            builder.setSubText(summarySubText)
        }
        if (dynamicColor && Build.VERSION.SDK_INT >= ANDROID_17_API_LEVEL && titleText.isNotBlank()) {
            val role = when (badgeKind) {
                NotificationBadgeKind.ERROR -> LiveSegmentRole.Error
                NotificationBadgeKind.PAUSED -> LiveSegmentRole.Paused
                else -> LiveSegmentRole.Success
            }
            applySemanticTitleAnnotation(builder, titleText, role)
        }
    }

    /**
     * Harmonious Material 3 Expressive companion tone for preparatory/completed progress segments,
     * derived from [primaryColor] so multi-segment tracks never clash across hues.
     */
    internal fun resolveCompanionSegmentColor(primaryColor: Int, isDark: Boolean): Int {
        val anchorR = if (isDark) 57 else 220
        val anchorG = if (isDark) 70 else 230
        val anchorB = if (isDark) 94 else 247
        val anchorWeight = if (isDark) 0.40f else 0.44f
        val keepWeight = 1f - anchorWeight
        val pr = (primaryColor ushr 16) and 0xFF
        val pg = (primaryColor ushr 8) and 0xFF
        val pb = primaryColor and 0xFF
        val r = (pr * keepWeight + anchorR * anchorWeight).toInt().coerceIn(0, 255)
        val g = (pg * keepWeight + anchorG * anchorWeight).toInt().coerceIn(0, 255)
        val b = (pb * keepWeight + anchorB * anchorWeight).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    internal fun resolveRoleColor(role: LiveSegmentRole, primaryColor: Int, isDark: Boolean): Int = when (role) {
        LiveSegmentRole.Primary -> primaryColor
        LiveSegmentRole.Tertiary -> resolveCompanionSegmentColor(primaryColor, isDark)
        LiveSegmentRole.Success -> statusAccent(COLOR_SUCCESS_LIGHT, COLOR_SUCCESS_DARK, isDark)
        LiveSegmentRole.Paused -> statusAccent(COLOR_PAUSED_LIGHT, COLOR_PAUSED_DARK, isDark)
        LiveSegmentRole.Error -> statusAccent(COLOR_ERROR_LIGHT, COLOR_ERROR_DARK, isDark)
    }

    private fun statusAccent(light: Int, dark: Int, isDark: Boolean): Int =
        NotificationBadgeIcons.adaptiveAccent(if (isDark) dark else light, isDark)

    @RequiresApi(ANDROID_17_API_LEVEL)
    private fun toAndroid17SemanticStyle(role: LiveSegmentRole): Int = when (role) {
        LiveSegmentRole.Primary, LiveSegmentRole.Tertiary -> Notification.SEMANTIC_STYLE_INFO
        LiveSegmentRole.Success -> Notification.SEMANTIC_STYLE_SAFE
        LiveSegmentRole.Paused -> Notification.SEMANTIC_STYLE_CAUTION
        LiveSegmentRole.Error -> Notification.SEMANTIC_STYLE_DANGER
    }

    @RequiresApi(ANDROID_17_API_LEVEL)
    private fun applySegmentSemanticStyle(segment: Notification.ProgressStyle.Segment, role: LiveSegmentRole) {
        segment.setSemanticStyle(toAndroid17SemanticStyle(role))
    }

    @RequiresApi(ANDROID_17_API_LEVEL)
    private fun applyPointSemanticStyle(point: Notification.ProgressStyle.Point, role: LiveSegmentRole) {
        point.setSemanticStyle(toAndroid17SemanticStyle(role))
    }

    @RequiresApi(ANDROID_17_API_LEVEL)
    private fun applySemanticTitleAnnotation(
        builder: Notification.Builder,
        titleText: CharSequence,
        role: LiveSegmentRole,
    ) {
        val annotated = SpannableStringBuilder().append(
            titleText,
            Notification.createSemanticStyleAnnotation(toAndroid17SemanticStyle(role)),
            0,
        )
        builder.setContentTitle(annotated)
    }

    fun applyTaskResultAccentColor(
        context: Context,
        builder: Notification.Builder,
        result: String,
        badgeKind: NotificationBadgeKind = taskResultBadgeKind(result),
        slot: NotificationIconSlot = NotificationIconSlot.STANDARD_LARGE_BADGE,
        rewardAccent: Int? = null,
        glyphMotion: IslandGlyphMotion? = null,
    ) {
        val isDark = isDarkMode(context)
        val color = taskResultStatusColor(result, isDark) ?: rewardAccent ?: resolveAppAccentColor(context, isDark)
        builder
            .setColor(color)
            .setLargeIcon(
                NotificationBadgeIcons.renderLargeBadgeIcon(
                    kind = badgeKind,
                    accentColor = color,
                    isDark = isDark,
                    slot = slot,
                    context = context,
                    glyphMotion = glyphMotion,
                ),
            )
    }

    internal fun resolveSemanticAccentColor(accentHex: String, isDark: Boolean): Int {
        val hex = if (isDark) HyperFocusProtocolV3.resolveDarkAccentHex(accentHex) else accentHex
        val accent = runCatching { Color.parseColor(hex) }.getOrElse {
            if (isDark) BRAND_PRIMARY_DARK else BRAND_PRIMARY_LIGHT
        }
        return NotificationBadgeIcons.adaptiveAccent(accent, isDark)
    }

    internal fun taskResultStatusColor(result: String, isDark: Boolean): Int? = when (result.trim().lowercase()) {
        "failed" -> statusAccent(COLOR_ERROR_LIGHT, COLOR_ERROR_DARK, isDark)
        "paused" -> statusAccent(COLOR_PAUSED_LIGHT, COLOR_PAUSED_DARK, isDark)
        else -> null
    }

    fun taskResultBadgeKind(result: String, taskType: String = ""): NotificationBadgeKind =
        when (result.trim().lowercase()) {
            "failed" -> NotificationBadgeKind.ERROR
            "paused" -> NotificationBadgeKind.PAUSED
            else -> when (taskType) {
                "yeshe_checkin", "yeshe_draw_card", "traveling_merchant", "pawn" -> NotificationBadgeKind.REWARD
                else -> NotificationBadgeKind.SUCCESS
            }
        }

    fun taskProgressAccentHex(phase: String): String =
        if (phase == "waking") HEX_TERTIARY else HEX_PRIMARY

    fun cancelProgressPreview(context: Context) {
        PREVIEW_SEQUENCE.incrementAndGet()
        val manager = context.applicationContext.getSystemService(NotificationManager::class.java) ?: return
        manager.cancel(PREVIEW_PROGRESS_ID)
        manager.cancel(PREVIEW_ISLAND_COMPANION_ID)
    }

    fun sendProgressPreview(context: Context): Boolean {
        val app = context.applicationContext
        val manager = app.getSystemService(NotificationManager::class.java) ?: return false
        val config = NotificationStyleStore.readForDelivery(app)
        val showIslandPair = config.style == NotificationStyle.MI_ISLAND
        val channelId = ensureDownloadChannel(manager, config.style)
        if (!ModuleNotificationPermission.canPost(app, channelId)) return false

        if (showIslandPair) {
            // The informational task can take the big slot while the interactive download uses the small slot.
            val task = CloudTaskNotifications.progressIslandPayload("pawn", "running", "期物典当", config.miIslandOuterGlow)
                .copy(islandFirstFloat = false, islandTimeoutSeconds = PREVIEW_ISLAND_COMPANION_SECONDS)
            val companion = Notification.Builder(app, channelId)
                .setReaMicroSmallIcon()
                .setContentTitle(task.title)
                .setContentText(task.content)
                .setOnlyAlertOnce(true)
                .setTimeoutAfter(PREVIEW_ISLAND_COMPANION_SECONDS * 1_000L)
                .addExtras(HyperFocusProtocolV3.buildExtrasBundle(app, task))
                .build()
            if (runCatching { manager.notify(PREVIEW_ISLAND_COMPANION_ID, companion) }.isFailure) return false
        }
        val token = PREVIEW_SEQUENCE.incrementAndGet()
        val handler = com.reamicro.fix.reload.ModuleResources.handler(Looper.getMainLooper())
        val previewKey = "preview_$token"
        val previewCancelIntent = PendingIntent.getBroadcast(
            app,
            4590,
            Intent("com.reamicro.fix.ONLINE_COMPLETION_CANCEL").apply {
                setClassName(CloudTaskNotifications.MODULE_PACKAGE_NAME, OnlineCompletionNotificationReceiver::class.java.name)
                addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
                putExtra("id", PREVIEW_PROGRESS_ID)
                putExtra("key", previewKey)
                putExtra(OnlineCompletionNotificationActions.DISMISS_ONLY, true)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val previewPauseIntent = openModuleIntent(app, requestCode = 4591)

        downloadPreviewSteps.forEachIndexed { index, step ->
            handler.postDelayed(
                {
                    if (PREVIEW_SEQUENCE.get() != token) return@postDelayed
                    val notification = buildOnlineCompletionNotification(
                        context = app,
                        config = config,
                        channelId = channelId,
                        id = PREVIEW_PROGRESS_ID,
                        key = previewKey,
                        cancellable = true,
                        bookName = DOWNLOAD_PREVIEW_BOOK,
                        status = step.status,
                        progress = step.progress,
                        done = step.done,
                        isForegroundService = false,
                        forceFloat = if (showIslandPair) false else step.forceFloat,
                        customPauseIntent = previewPauseIntent,
                        customCancelIntent = previewCancelIntent,
                        deleteIntent = previewCancelIntent,
                    )
                    try {
                        manager.notify(PREVIEW_PROGRESS_ID, notification)
                    } catch (_: Throwable) {
                        return@postDelayed
                    }
                    if (step.done) {
                        val clearSec = config.downloadAutoClearSeconds
                        if (clearSec > 0) {
                            handler.postDelayed(
                                {
                                    if (PREVIEW_SEQUENCE.get() == token) {
                                        try {
                                            manager.cancel(PREVIEW_PROGRESS_ID)
                                        } catch (_: Throwable) {
                                            // Ignore preview dismissal failure.
                                        }
                                    }
                                },
                                clearSec * 1_000L,
                            )
                        }
                    }
                },
                index * DOWNLOAD_PREVIEW_STEP_MILLIS,
            )
        }
        return true
    }

    fun sendTaskProgressPreview(context: Context, taskType: String, transport: MerchantTransport): Boolean {
        val app = context.applicationContext
        val manager = app.getSystemService(NotificationManager::class.java) ?: return false
        val config = NotificationStyleStore.readForDelivery(app)
        val channelId = CloudTaskNotifications.progressChannel(manager, config.style)
        if (!ModuleNotificationPermission.canPost(app, channelId)) return false

        // Keep preview progress separate from account scheduling, dismissals and delivery receipts.
        cancelProgressPreview(app)
        val token = PREVIEW_SEQUENCE.get()
        val dismissal = "task-preview:${System.nanoTime()}"
        fun post(phase: String) {
            if (PREVIEW_SEQUENCE.get() != token || NotificationDismissals.isDismissed(app, dismissal)) return
            val notification = CloudTaskNotifications.buildTaskProgress(
                app, channelId, config, taskType, phase, dismissal,
                accountId = "", label = "示例", merchantTransport = transport, timeoutMs = 20_000L,
            )
            manager.notify(PREVIEW_PROGRESS_ID, notification)
        }
        return runCatching {
            post("waking")
            com.reamicro.fix.reload.ModuleResources.handler(Looper.getMainLooper()).postDelayed({
                try {
                    post("running")
                } catch (error: Exception) {
                    ModuleAndroidLog.error("ReaMicroNotify", "Task preview update failed", error)
                }
            }, TASK_PREVIEW_WAKE_MS)
        }.getOrDefault(false)
    }

    @JvmOverloads
    @Synchronized
    fun sendResultPreview(
        context: Context, taskType: String = WishResultPreview.TASK_TYPE,
        merchantResult: MerchantPreviewResult = MerchantPreviewResult.TREASURE,
    ): Boolean {
        val app = context.applicationContext
        val manager = app.getSystemService(NotificationManager::class.java) ?: return false
        val config = NotificationStyleStore.readForDelivery(app)
        val style = config.style
        val channelId = CloudTaskNotifications.resultChannel(manager, style)
        if (!ModuleNotificationPermission.canPost(app, channelId)) return false

        val wish = if (taskType == WishResultPreview.TASK_TYPE) loadWishResultPreview(app) else null
        val sample = if (wish != null) TaskResultSample(wish.text, wish.displayItems) else taskResultSample(taskType, merchantResult)
        val text = sample.text
        val result = wish?.result ?: "success"
        val items = sample.items
        val builder = Notification.Builder(app, channelId)
        CloudTaskNotifications.applyResultStyle(
            context = app,
            builder = builder,
            style = style,
            config = config,
            title = wish?.title ?: "示例 · ${taskResultTitle(taskType, text, result)}",
            subText = wish?.subText ?: "自动任务 · 示例",
            tapIntent = openTaskRecordsIntent(app, accountId = wish?.accountId.orEmpty(), requestCode = 4499),
            taskType = taskType,
            result = result,
            text = text,
            displayText = cloudTaskNotificationText(text, items, taskType, isDarkMode(app), result),
            itemsJson = items,
        )
        return runCatching {
            val notification = builder.build()
            cancelProgressPreview(app)
            CloudTaskNotifications.postUpdate("preview-result") { manager.notify(PREVIEW_RESULT_ID, notification) }
            true
        }.getOrDefault(false)
    }

    internal fun isDarkMode(context: Context): Boolean =
        (context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    internal fun resolveAppAccentColor(context: Context, isDark: Boolean, dynamicColor: Boolean = true): Int {
        val brandColor = if (isDark) BRAND_PRIMARY_DARK else BRAND_PRIMARY_LIGHT
        val accent = if (dynamicColor) {
            val themePrefs = context.applicationContext.getSharedPreferences(ModuleLauncherIcons.UI_PREFS, Context.MODE_PRIVATE)
            ModuleThemeValues.read(themePrefs.all).keyColor.argb ?: brandColor
        } else {
            brandColor
        }
        return NotificationBadgeIcons.adaptiveAccent(accent, isDark)
    }

    internal const val TASK_PREVIEW_WAKE_MS = 1850L
    internal const val PREVIEW_PROGRESS_ID = 0x524d5052
    private const val PREVIEW_RESULT_ID = 0x524d5053
    private const val PREVIEW_ISLAND_COMPANION_ID = 0x524d5054
    private const val PREVIEW_ISLAND_COMPANION_SECONDS = 20
}

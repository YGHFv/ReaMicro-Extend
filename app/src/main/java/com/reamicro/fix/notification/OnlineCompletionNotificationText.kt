package com.reamicro.fix.notification

import android.app.NotificationManager
import android.os.Looper

/**
 * Book-first, zero-redundancy copy hierarchy for online completion notifications across
 * Android 16+ `ProgressStyle`, Xiaomi HyperOS 3 Super Island, and Standard `BigTextStyle`:
 * - Header SubText: stage context (`在线补全 · 章节下载` / `在线补全`)
 * - Title: Book title + concise milestone/percentage (`诡秘之主 · 40%` / `诡秘之主 · 已导入书架`)
 * - Body: Distinct stage & chapter detail (`正在下载章节 128 / 320` — never duplicating book title)
 */
fun onlineCompletionDownloadTitle(
    bookName: String,
    progress: Int,
    status: String,
    done: Boolean = false,
): CharSequence {
    if (done) BookshelfProgressResult.parse(status)?.let { return it.title }
    val subject = cleanBookSubject(bookName)
    val stateBadge = onlineCompletionHeadlineState(progress, status, done)
    return if (stateBadge.isBlank()) subject else "$subject · $stateBadge"
}

fun onlineCompletionDownloadTitle(progress: Int, status: String): CharSequence =
    onlineCompletionDownloadTitle(ONLINE_COMPLETION_FALLBACK_TITLE, progress, status, progress >= 100)

private val BOOKSHELF_SCAN_COUNT_REGEX = Regex("已检查\\s*([\\d/]+)\\s*本")

/** These worker messages include words like “准备” and “目录” even during the final commit. */
internal fun downloadStepLabel(status: String): String? = when {
    status.startsWith("首批章节已导入") -> "继续下载"
    status.startsWith("生成首批章节") -> "生成首批"
    status.startsWith("正在导入首批章节") -> "导入首批"
    status.contains("等待导入") -> "等待导入"
    status.startsWith("准备提交章节更新") -> "提交更新"
    status.startsWith("目录未变化") -> "核对书架"
    status.startsWith("章节已保存") -> "章节已保存"
    status.contains("保存下载结果") || status.contains("保存已完成章节") || status.startsWith("保存已下载的") -> "保存章节"
    status.contains("等待重试") || (status.startsWith("上游") && status.contains("等待")) -> "等待重试"
    status.startsWith("正在读取书架") -> "读取书架"
    else -> null
}

internal fun isBookshelfBatchContext(
    bookName: String,
    status: String,
    notificationKey: String = "",
): Boolean = IslandStatusCopy.isBookshelfBatch(bookName, notificationKey) ||
    IslandStatusCopy.parseBatchBookStep(status) != null ||
    BOOKSHELF_SCAN_COUNT_REGEX.containsMatchIn(status)

fun onlineCompletionDownloadText(
    bookName: String,
    status: String,
    progress: Int = 0,
    done: Boolean = false,
): CharSequence {
    val compact = compactNotificationStatus(status)
    val percent = progress.coerceIn(0, 100)
    if (done) BookshelfProgressResult.parse(compact)?.let { return it.summary }
    if (!done && (IslandStatusCopy.parseBatchBookStep(compact) != null || BOOKSHELF_SCAN_COUNT_REGEX.containsMatchIn(compact))) {
        return compact
    }
    val failedSuffix = failedCountLabel(compact)
    if (compact.startsWith("失败：")) {
        return compact.removePrefix("失败：").trim().ifBlank { "下载中断，点击查看原因" }
    }
    if (!done && IslandStatusCopy.isPausingInFlight(compact)) {
        return compact.ifBlank { "正在暂停，保存已完成章节" }
    }
    if (!done && compact.startsWith("正在取消")) {
        return compact
    }
    if (compact.startsWith("已暂停") || compact.startsWith("更新已暂停")) {
        if ('，' in compact) return compact
        return if (percent in 1..99) "已暂停在 $percent%$failedSuffix，可随时继续" else "已暂停下载$failedSuffix"
    }
    if (onlineCompletionWasCancelled(compact)) {
        return if ('，' in compact) compact else "已取消本次下载"
    }
    if (done && IslandStatusCopy.pendingChapterCount(compact) > 0) return compact
    if (done && !onlineCompletionConfirmsImport(compact)) return compact.ifBlank { "下载已结束" }
    if (onlineCompletionConfirmsImport(compact)) {
        if (!compact.startsWith(STATUS_DONE)) return compact
        val extra = compact.removePrefix(STATUS_DONE).trim(' ', '·', '，', ',', '；')
        return when {
            extra.isNotBlank() -> "已导入阅微书架 · $extra"
            failedSuffix.isNotEmpty() -> "已导入阅微书架$failedSuffix"
            else -> "下载完成 · 已导入阅微书架"
        }
    }
    if (downloadStepLabel(compact) != null) return compact
    chapterProgressRegex.find(compact)?.let { match ->
        val cur = match.groupValues[1]
        val total = match.groupValues[2]
        val verb = if (compact.contains(STATUS_RETRY)) "正在重试章节" else "正在下载章节"
        return "$verb $cur / $total$failedSuffix"
    }
    return when {
        compact.contains(STATUS_IMPORTING) || compact.contains(STATUS_GENERATE) ->
            "正在整理并导入书架$failedSuffix"
        compact.contains(STATUS_TOC) ->
            "正在获取全书目录$failedSuffix"
        compact.contains(STATUS_DETAIL) || compact.contains("准备") ->
            "正在获取书籍信息"
        compact.isNotBlank() && compact != cleanBookSubject(bookName) -> compact
        percent > 0 ->
            "正在下载章节（$percent%）$failedSuffix"
        else ->
            "正在准备下载"
    }
}

fun onlineCompletionStageSubText(
    status: String,
    done: Boolean,
    bookName: String = "",
    notificationKey: String = "",
): String {
    val compact = compactNotificationStatus(status)
    if (done && BookshelfProgressResult.parse(compact) != null) return "书架更新"
    if (!done && isBookshelfBatchContext(bookName, compact, notificationKey)) return "书架更新"
    if (done || compact.startsWith("失败：") || compact.startsWith("已暂停") ||
        compact.startsWith("更新已暂停") || onlineCompletionWasCancelled(compact) || compact.contains(STATUS_DONE)
    ) {
        return ONLINE_COMPLETION_FALLBACK_TITLE
    }
    val step = downloadStepLabel(compact)
    val stage = when {
        IslandStatusCopy.isPausingInFlight(compact) -> "正在暂停"
        compact.startsWith("正在取消") -> "正在取消"
        step != null -> step
        compact.contains(STATUS_IMPORTING) || compact.contains(STATUS_GENERATE) -> "导入书架"
        compact.contains(STATUS_RETRY) -> "重试下载"
        chapterProgressRegex.containsMatchIn(compact) -> "章节下载"
        compact.contains(STATUS_TOC) -> "获取目录"
        else -> "准备下载"
    }
    return "$ONLINE_COMPLETION_FALLBACK_TITLE · $stage"
}

fun onlineCompletionDownloadBigText(
    bookName: String,
    status: String,
    progress: Int,
    done: Boolean = progress >= 100,
    notificationKey: String = "",
): CharSequence {
    val detail = onlineCompletionDownloadText(bookName, status, progress, done).toString()
    val compact = compactNotificationStatus(status)
    if (done && (BookshelfProgressResult.parse(compact) != null || !onlineCompletionConfirmsImport(compact) ||
            IslandStatusCopy.pendingChapterCount(compact) > 0)) return detail
    if (!done && (isBookshelfBatchContext(bookName, compact, notificationKey) ||
            IslandStatusCopy.isPausingInFlight(compact) || compact.startsWith("正在取消") ||
            downloadStepLabel(compact) != null)) return detail
    if (compact.startsWith("失败：") || onlineCompletionWasCancelled(compact) || compact.startsWith("已暂停") ||
        compact.startsWith("更新已暂停") || failedCountLabel(compact).isNotEmpty()) {
        return detail
    }
    val pipeline = buildStagePipelineLine(compact, progress.coerceIn(0, 100), done)
    return "$detail\n$pipeline"
}

fun cancelOnlineCompletionNotificationIfDone(
    manager: NotificationManager,
    id: Int,
    done: Boolean,
    status: String,
    autoClearSeconds: Int = NotificationStyleConfig.DEFAULT_AUTO_CLEAR_SECONDS,
) {
    val delayMs = onlineCompletionTimeoutMillis(done, status, autoClearSeconds)
    if (delayMs <= 0L) return
    val version = OnlineNotificationEventOrder.version(id)
    com.reamicro.fix.reload.ModuleResources.handler(Looper.getMainLooper()).postDelayed({
        if (OnlineNotificationEventOrder.version(id) == version) manager.cancel(id)
    }, delayMs)
}

internal fun onlineCompletionTimeoutMillis(done: Boolean, status: String, autoClearSeconds: Int): Long =
    if (autoClearSeconds > 0 && shouldDismissOnlineCompletionNotification(done, status)) autoClearSeconds * 1_000L else 0L

internal fun shouldDismissOnlineCompletionNotification(done: Boolean, status: String): Boolean {
    if (!done) return false
    val compact = compactNotificationStatus(status)
    BookshelfProgressResult.parse(compact)?.let { return it.title.endsWith("更新完成") || it.title.endsWith("已停止") }
    return !compact.startsWith("失败：") && !compact.contains("暂停") && failedCountLabel(compact).isEmpty() &&
        IslandStatusCopy.pendingChapterCount(compact) == 0
}

internal fun onlineCompletionConfirmsImport(status: String): Boolean =
    status.startsWith("已导入") || (status.startsWith("下载完成") && status.contains("已导入"))

/** A stop request or a publication warning still describes running work. */
internal fun onlineCompletionWasCancelled(status: String): Boolean = compactNotificationStatus(status).let { compact ->
    compact.startsWith("已取消") || compact.startsWith("下载已取消") || compact.startsWith("更新已取消") ||
        compact.startsWith("书架更新已取消")
}

internal fun isPartiallyImportedDownload(status: String): Boolean =
    status.startsWith("已导入") && IslandStatusCopy.failedChapterCount(status) > 0

private fun onlineCompletionHeadlineState(progress: Int, status: String, done: Boolean): String {
    val compactStatus = compactNotificationStatus(status)
    val percent = progress.coerceIn(0, 100)
    if (!done && IslandStatusCopy.isPausingInFlight(compactStatus)) return "暂停中"
    if (!done && compactStatus.startsWith("正在取消")) return "取消中"
    if (!done && (IslandStatusCopy.parseBatchBookStep(compactStatus) != null || BOOKSHELF_SCAN_COUNT_REGEX.containsMatchIn(compactStatus))) {
        return "$percent%"
    }
    if (compactStatus.startsWith("已暂停") || compactStatus.startsWith("更新已暂停")) return "已暂停"
    if (onlineCompletionWasCancelled(compactStatus)) return "已取消"
    if (done && isPartiallyImportedDownload(compactStatus)) return "部分失败"
    if (done && !compactStatus.startsWith("失败：") && IslandStatusCopy.pendingChapterCount(compactStatus) > 0) {
        return if (IslandStatusCopy.failedChapterCount(compactStatus) > 0) "部分失败" else "待下载"
    }
    if (compactStatus.startsWith("失败：") || (done && compactStatus.contains(STATUS_FAILED) && !compactStatus.startsWith("已导入"))) {
        return "下载失败"
    }
    if (compactStatus.startsWith("已导入") || compactStatus.contains(STATUS_DONE)) return "已导入书架"
    if (done || percent == 100) return "已完成"
    downloadStepLabel(compactStatus)?.let { return if (percent > 0) "$it $percent%" else it }
    return when {
        compactStatus.contains(STATUS_IMPORTING) || compactStatus.contains(STATUS_GENERATE) ->
            if (percent > 0) "导入中 $percent%" else "正在导入"
        compactStatus.contains(STATUS_RETRY) ->
            if (percent > 0) "重试 $percent%" else "重试中"
        chapterProgressRegex.containsMatchIn(compactStatus) ->
            "$percent%"
        compactStatus.contains(STATUS_TOC) ->
            if (percent > 0) "获取目录 $percent%" else "获取目录"
        compactStatus.contains(STATUS_DETAIL) || compactStatus.contains("准备") ->
            "准备中"
        percent > 0 ->
            "$percent%"
        else ->
            STATUS_PREPARE
    }
}

private fun buildStagePipelineLine(compact: String, percent: Int, done: Boolean): String {
    val isImported = done || compact.contains(STATUS_DONE)
    return when {
        isImported -> "已获取  ·  已解析  ·  已下载  ·  已导入"
        compact.contains(STATUS_IMPORTING) || compact.contains(STATUS_GENERATE) ->
            "已获取  ·  已解析  ·  已下载  ·  导入中"
        chapterProgressRegex.containsMatchIn(compact) || percent >= 20 ->
            "已获取  ·  已解析  ·  下载中  ·  待导入"
        compact.contains(STATUS_TOC) || percent >= 11 ->
            "已获取  ·  解析中  ·  待下载  ·  待导入"
        else ->
            "获取中  ·  待解析  ·  待下载  ·  待导入"
    }
}

private fun cleanBookSubject(bookName: String): String =
    bookName.replace(whitespaceRegex, " ").trim().ifBlank { ONLINE_COMPLETION_FALLBACK_TITLE }

private fun compactNotificationStatus(status: String): String =
    status.replace(whitespaceRegex, " ").trim()

internal fun failedCountLabel(status: String): String {
    val count = IslandStatusCopy.failedChapterCount(status)
    return if (count > 0) " · 失败${count}章" else ""
}

private val chapterProgressRegex = Regex("(?:下载|重试)?(?:新增)?章节\\s*(\\d+)\\s*/\\s*(\\d+)")
private val whitespaceRegex = Regex("\\s+")

private const val ONLINE_COMPLETION_FALLBACK_TITLE = "在线下载"
private const val STATUS_DETAIL = "读取详情"
private const val STATUS_DONE = "已导入阅微"
private const val STATUS_FAILED = "失败"
private const val STATUS_GENERATE = "生成"
private const val STATUS_IMPORTING = "正在导入"
private const val STATUS_PREPARE = "准备中"
private const val STATUS_RETRY = "重试"
private const val STATUS_TOC = "目录"

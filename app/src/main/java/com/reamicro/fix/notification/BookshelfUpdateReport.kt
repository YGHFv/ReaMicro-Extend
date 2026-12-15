package com.reamicro.fix.notification

import com.reamicro.fix.online.download.OnlineChapterUpdateOutcome

internal data class BookshelfUpdateReport(
    val books: List<OnlineChapterUpdateOutcome>,
    val total: Int,
    val automatic: Boolean,
    val error: String? = null,
    val paused: Boolean = false,
    val stopped: Boolean = false,
) {
    val title: String get() = when {
        stopped -> "书架更新已停止"
        error != null -> "书架更新未完成"
        paused || books.any { it.paused } -> "书架更新已暂停"
        books.any { !it.success } -> "书架更新未完成"
        books.any { it.pending > 0 } -> "书架更新尚有待下载章节"
        books.size < total -> "书架更新已停止"
        automatic -> "书架自动更新完成"
        else -> "书架批量更新完成"
    }

    val summary: String get() {
        val updated = books.count { it.added > 0 }
        val chapters = books.sumOf { it.added.toLong() }
        val recovered = books.sumOf { it.retried.toLong() }
        val unfinished = books.count { !it.success || it.paused || it.pending > 0 } + (total - books.size).coerceAtLeast(0)
        return buildString {
            append("$updated 本新增 $chapters 章，已检查 ${books.size}/$total 本")
            if (recovered > 0) append("，补回 $recovered 章")
            if (unfinished > 0) append("，$unfinished 本未完成")
            val changed = books.filter { it.added > 0 }
            if (changed.isNotEmpty()) {
                append("；")
                append(changed.joinToString("，") { book ->
                    "${clean(book.title).ifBlank { "未命名图书" }} +${book.added}章"
                })
            }
        }
    }

    val details: String get() = buildString {
        append(summary)
        books.forEach { book ->
            append('\n')
            append(clean(book.title).ifBlank { "未命名图书" })
            append("：新增 ${book.added} 章")
            if (book.retried > 0) append("，补回 ${book.retried} 章")
            if (book.failed > 0) append("，${book.failed} 章失败")
            if (book.pending > 0) append("，${book.pending} 章待下载")
            if (book.error != null) append("，未完成（${clean(book.error)}）")
            else if (book.paused) append("，已暂停，可长按更新继续")
            else if (book.skipped) append("，已完结，跳过")
            else if (book.added == 0 && book.failed == 0 && book.retried == 0 && book.pending == 0) append("，已是最新")
        }
        if (total > books.size) append("\n剩余 ${total - books.size} 本未检查")
        if (total == 0 && error == null) append("\n当前书架没有可更新的在线图书")
        error?.let { append("\n${clean(it)}") }
    }

    val progressMessage: String get() = "$title：$summary"

    private fun clean(value: String): String = value.replace(Regex("\\s+"), " ").trim()
}

internal data class BookshelfProgressResult(val title: String, val summary: String) {
    companion object {
        private val summaryHeader = Regex("\\d+\\s*本新增\\s*\\d+\\s*章，已检查\\s*\\d+/\\d+\\s*本")

        fun parse(status: String): BookshelfProgressResult? {
            val message = status.removePrefix("失败：")
            val header = summaryHeader.find(message) ?: return null
            val prefix = message.substring(0, header.range.first)
            val summary = message.substring(header.range.first).removeSuffix("，可长按更新继续")
            val title = when {
                prefix.startsWith("书架") && prefix.endsWith("：") -> prefix.dropLast(1)
                prefix.startsWith("已暂停后续更新，") -> "书架更新已暂停"
                prefix.startsWith("已取消后续更新，") -> "书架更新已停止"
                prefix.isNotEmpty() -> return null
                status.startsWith("失败：") || summary.substringBefore('；').contains("本未完成") -> "书架更新未完成"
                else -> "书架批量更新完成"
            }
            return BookshelfProgressResult(title, summary)
        }
    }
}

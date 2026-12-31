package com.reamicro.fix.ui

import com.reamicro.fix.cloud.local.LocalTaskBook

/** [detail] says what the option is for, shown under its [label]. */
internal data class MultiSelectOption(
    val value: String,
    val label: String,
    val color: Int? = null,
    val detail: String = "",
)

/** Show recent books first, keeping earlier selections available even after they leave that page. */
internal class ReadingBookChoices(recent: List<LocalTaskBook>, saved: List<LocalTaskBook>) {
    private val byId = linkedMapOf<String, LocalTaskBook>()
    val options: List<MultiSelectOption>

    init {
        for (book in recent + saved) {
            val id = book.bookId.toString()
            if (byId[id]?.name.isNullOrBlank()) byId[id] = book
        }
        val nameCounts = byId.values.groupingBy { it.name }.eachCount()
        options = byId.map { (id, book) ->
            val duplicate = book.name.isNotBlank() && nameCounts.getValue(book.name) > 1
            MultiSelectOption(id, book.choiceLabel(), detail = if (duplicate) "#$id" else "")
        }
    }

    fun selected(ids: Iterable<String>): List<LocalTaskBook> = ids.map { byId.getValue(it) }
}

internal fun LocalTaskBook.choiceLabel(): String = name.ifBlank { "#$bookId" }

internal fun List<LocalTaskBook>.choiceIds(): Set<String> = mapTo(linkedSetOf()) { it.bookId.toString() }

internal fun multiSelectSummary(options: List<MultiSelectOption>, selected: Set<String>): String {
    val locked = options.count { it.value in selected }
    return when {
        options.isEmpty() -> "暂无可选期物"
        locked == 0 -> "未锁定任何项（全部可典当）"
        else -> "已锁定 $locked/${options.size} 项"
    }
}

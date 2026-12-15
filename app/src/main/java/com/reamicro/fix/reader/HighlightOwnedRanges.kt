package com.reamicro.fix.reader

internal object HighlightOwnedRanges {
    const val TAG = "reamicro.highlight.owned-style"
    fun isOwned(tag: String): Boolean = tag == TAG || tag.startsWith("$TAG|")

    fun <T> keepHostRanges(
        ranges: List<T>,
        tag: (T) -> String,
    ): List<T> = ranges.filterNot { isOwned(tag(it)) }

    fun <T> restoreAfterColorTransform(original: List<T>, transformed: List<T>, tag: (T) -> String): List<T>? {
        val owned = original.filter { isOwned(tag(it)) }
        if (owned.isEmpty()) return null
        return keepHostRanges(transformed, tag) + owned
    }
}

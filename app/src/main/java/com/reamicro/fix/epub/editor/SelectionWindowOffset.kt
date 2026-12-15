package com.reamicro.fix.epub.editor

internal fun selectionWindowOffset(
    visibleSlot: Int, rebuiltSlot: Int, slots: Set<Int>, minimum: Int?, maximum: Int?,
): Int? {
    if (visibleSlot !in 0..9999 || rebuiltSlot !in slots) return null
    val delta = visibleSlot - rebuiltSlot
    if (slots.any { it.toLong() + delta !in 0L..9999L }) return null
    if (minimum != null && minimum.toLong() + delta !in 0L..9999L) return null
    if (maximum != null && maximum.toLong() + delta !in 0L..9999L) return null
    return delta
}

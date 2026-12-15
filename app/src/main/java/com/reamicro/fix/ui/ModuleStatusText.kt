package com.reamicro.fix.ui

import android.content.Context
import com.reamicro.fix.R

internal data class ModulePawnOption(
    val value: String,
    val label: String,
    val color: Int?,
    val hint: String,
)

internal fun selectAllPawnOptions(options: List<ModulePawnOption>, picked: MutableList<String>) {
    // A backup can protect IDs absent from the current catalog.
    for (option in options) if (option.value !in picked) picked.add(option.value)
}

internal fun modulePawnSelectionSummary(context: Context, options: List<ModulePawnOption>, picked: Set<String>): String {
    val locked = options.count { it.value in picked }
    return when {
        options.isEmpty() -> context.getString(R.string.pawn_empty)
        locked == 0 -> context.getString(R.string.pawn_none_locked)
        else -> context.getString(R.string.pawn_selection_summary, locked, options.size)
    }
}

internal fun modulePawnOptionHint(context: Context, option: ModulePawnOption): String? {
    if (option.hint.isBlank()) return null
    val hintRes = when (option.value) {
        "11", "13", "18" -> R.string.pawn_hint_inheritance
        "12", "14", "15" -> R.string.pawn_hint_blessing
        "16" -> R.string.pawn_hint_alternative
        "17" -> R.string.pawn_hint_treasure
        "name:青圭" -> R.string.pawn_hint_recruitment
        else -> null
    }
    return hintRes?.let { context.getString(it) } ?: option.hint
}

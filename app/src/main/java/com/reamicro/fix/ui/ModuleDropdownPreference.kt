package com.reamicro.fix.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Item as CouiItem
import com.itos.coui.menu.CouiMenuItem
import com.itos.coui.menu.Menu as CouiMenu
import com.itos.coui.menu.couiMenuAnchor
import com.itos.coui.menu.rememberCouiMenuAnchor
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import top.yukonga.miuix.kmp.basic.BasicComponentDefaults
import top.yukonga.miuix.kmp.glass.GlassDropdownPreference
import top.yukonga.miuix.kmp.glass.GlassPopupSizing

/** Upstream uses [GlassDropdownPreference] for every dropdown; it turns opaque without a backdrop. */
@Composable
internal fun ModuleDropdownPreference(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    summary: String? = null,
    insideMargin: PaddingValues = BasicComponentDefaults.InsideMargin,
    maxHeight: Dp? = null,
    onExpandedChange: ((Boolean) -> Unit)? = null,
) {
    if (isModuleCouiStyle()) {
        CouiDropdownPreference(
            title = title,
            items = items,
            selectedIndex = selectedIndex,
            onSelectedIndexChange = onSelectedIndexChange,
            modifier = modifier,
            enabled = enabled,
            summary = summary,
            onExpandedChange = onExpandedChange,
        )
        return
    }
    GlassDropdownPreference(
        title = title,
        items = items,
        selectedIndex = selectedIndex,
        onSelectedIndexChange = onSelectedIndexChange,
        modifier = modifier,
        enabled = enabled,
        summary = summary,
        backdrop = LocalModuleSceneBackdrop.current,
        insideMargin = insideMargin,
        sizing = if (maxHeight == null) GlassPopupSizing() else GlassPopupSizing(maxHeight = maxHeight),
        onExpandedChange = onExpandedChange,
    )
}

@Composable
private fun CouiDropdownPreference(
    title: String,
    items: List<String>,
    selectedIndex: Int,
    onSelectedIndexChange: (Int) -> Unit,
    modifier: Modifier,
    enabled: Boolean,
    summary: String?,
    onExpandedChange: ((Boolean) -> Unit)?,
) {
    var expanded by remember { mutableStateOf(false) }
    val anchor = rememberCouiMenuAnchor()
    val colors = CouiPageDefaults.themeColors()
    val rowPadding = LocalModuleCouiRowPadding.current
    val rowMinHeight = LocalModuleCouiRowMinHeight.current
    LaunchedEffect(enabled) { if (!enabled) expanded = false }
    LaunchedEffect(expanded) { onExpandedChange?.invoke(expanded) }
    val selectedText = items.getOrNull(selectedIndex).orEmpty()
    val menuItems = remember(items, selectedIndex) {
        items.mapIndexed { index, label ->
            CouiMenuItem(
                value = index,
                text = label,
                selected = index == selectedIndex,
            )
        }
    }
    Box(modifier = modifier) {
        CouiItem(
            modifier = Modifier
                .defaultMinSize(minHeight = rowMinHeight)
                .couiMenuAnchor(anchor),
            title = {
                CouiText(
                    text = title,
                    kind = CouiTextKind.ItemTitle,
                    color = if (enabled) colors.title else colors.disabled,
                )
            },
            summary = summary?.takeIf(String::isNotBlank)?.let { text ->
                {
                    CouiText(
                        text = text,
                        kind = CouiTextKind.ItemSummary,
                        color = if (enabled) colors.summary else colors.disabled,
                    )
                }
            },
            enabled = enabled,
            contentPadding = rowPadding,
            trailing = { CouiDropdownValue(selectedText, enabled) },
            onClick = {
                if (enabled && items.isNotEmpty()) {
                    anchor.open { expanded = true }
                }
            },
        )
        CouiMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            items = menuItems,
            anchor = anchor,
            onItemClick = { item ->
                expanded = false
                if (item.value != selectedIndex) {
                    onSelectedIndexChange(item.value)
                }
            },
        )
    }
}

package com.reamicro.fix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.isTraversalGroup
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.theme.CouiTheme
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.nav.core.NavKey
import top.yukonga.miuix.kmp.nav.transition.NavTransitionCorners
import top.yukonga.miuix.kmp.nav.transition.navTransitionSource
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme

internal val LocalModuleCouiRowPadding = compositionLocalOf {
    PaddingValues(horizontal = CouiPageDefaults.rowPadding, vertical = CouiPageDefaults.contentPadding)
}

internal val LocalModuleCouiRowMinHeight = compositionLocalOf<Dp> { CouiPageDefaults.rowMinHeight }

internal enum class ModuleGroupPosition(val roundsTop: Boolean, val roundsBottom: Boolean) {
    Single(true, true),
    First(true, false),
    Middle(false, false),
    Last(false, true),
}

internal fun moduleGroupPosition(index: Int, count: Int): ModuleGroupPosition {
    require(count > 0 && index in 0 until count)
    return when {
        count == 1 -> ModuleGroupPosition.Single
        index == 0 -> ModuleGroupPosition.First
        index == count - 1 -> ModuleGroupPosition.Last
        else -> ModuleGroupPosition.Middle
    }
}

internal class ModulePreferenceRows {
    internal class Row(val key: String, val content: @Composable () -> Unit)
    internal val rows = mutableListOf<Row>()

    fun row(key: String, content: @Composable () -> Unit) {
        rows.add(Row(key, content))
    }
}

internal fun LazyListScope.modulePreferenceGroup(groupKey: String, build: ModulePreferenceRows.() -> Unit) {
    val group = ModulePreferenceRows().apply(build)
    modulePreferenceGroup(groupKey, group.rows, { it.key }) { it.content() }
}

/** Each row is lazy while adjacent surfaces retain the original single-card outline and spacing. */
internal fun <T> LazyListScope.modulePreferenceGroup(
    groupKey: String,
    rows: List<T>,
    rowKey: (T) -> String,
    destination: (T) -> NavKey? = { null },
    content: @Composable (T) -> Unit,
) {
    rows.forEachIndexed { index, row ->
        val key = "$groupKey.${rowKey(row)}"
        item(key = key, contentType = "preference-row") {
            ModulePreferenceSurface(
                moduleGroupPosition(index, rows.size), destination(row), key, Modifier.animateItem(),
            ) { content(row) }
        }
    }
}

@Composable
private fun ModulePreferenceSurface(
    position: ModuleGroupPosition,
    destination: NavKey?,
    sourceKey: String,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    if (isModuleCouiStyle()) {
        CouiPreferenceSurface(position, destination, sourceKey, modifier, content)
        return
    }
    val color = MiuixTheme.colorScheme.surfaceContainer
    val top = if (position.roundsTop) CardDefaults.CornerRadius else 0.dp
    val bottom = if (position.roundsBottom) CardDefaults.CornerRadius else 0.dp
    val surface = if (position == ModuleGroupPosition.Middle) {
        // A straight interior row needs neither a RuntimeShader nor an offscreen corner mask.
        Modifier.clipToBounds().background(color)
    } else {
        Modifier.squircleSurface(color, top, top, bottom, bottom)
    }
    CompositionLocalProvider(LocalContentColor provides MiuixTheme.colorScheme.onSurfaceContainer) {
        Box(
            modifier = modifier
                .padding(horizontal = 12.dp)
                .then(if (position.roundsBottom) Modifier.padding(bottom = 12.dp) else Modifier)
                .then(if (destination == null) Modifier else Modifier.navTransitionSource(
                    destination, containerColor = color,
                    corners = NavTransitionCorners(top, top, bottom, bottom), sourceKey = sourceKey,
                ))
                .semantics { isTraversalGroup = true }
                // Extend opaque straight joins outside the row's mask for half-resolution sampling.
                .then(if (!position.roundsBottom && color.alpha == 1f) Modifier.drawBehind {
                    val bleedTop = (size.height - 2f).coerceAtLeast(0f)
                    drawRect(color, topLeft = Offset(0f, bleedTop), size = Size(size.width, size.height - bleedTop + 2f))
                } else Modifier)
                .then(surface),
            propagateMinConstraints = true,
        ) { content() }
    }
}

@Composable
private fun CouiPreferenceSurface(
    position: ModuleGroupPosition,
    destination: NavKey?,
    sourceKey: String,
    modifier: Modifier,
    content: @Composable () -> Unit,
) {
    val color = CouiTheme.colorScheme.card
    val shape = CouiPageDefaults.shape.copy(roundTop = position.roundsTop, roundBottom = position.roundsBottom)
    val cornerRadius = shape.radius
    val top = if (position.roundsTop) cornerRadius else 0.dp
    val bottom = if (position.roundsBottom) cornerRadius else 0.dp
    val extraTop = if (position == ModuleGroupPosition.First) 2.dp else 0.dp
    val extraBottom = if (position == ModuleGroupPosition.Last) 2.dp else 0.dp
    val rowPadding = PaddingValues(
        start = CouiPageDefaults.rowPadding,
        end = CouiPageDefaults.rowPadding,
        top = CouiPageDefaults.contentPadding + extraTop,
        bottom = CouiPageDefaults.contentPadding + extraBottom,
    )
    val rowMinHeight = CouiPageDefaults.rowMinHeight + extraTop + extraBottom
    CompositionLocalProvider(
        LocalContentColor provides CouiTheme.colorScheme.onSurface,
        LocalModuleCouiRowPadding provides rowPadding,
        LocalModuleCouiRowMinHeight provides rowMinHeight,
    ) {
        Column(
            modifier = modifier
                .padding(horizontal = CouiPageDefaults.horizontalMargin)
                .then(if (position.roundsBottom) Modifier.padding(bottom = CouiPageDefaults.groupSpacing) else Modifier)
                .then(
                    if (destination == null) Modifier
                    else Modifier.navTransitionSource(
                        destination,
                        containerColor = color,
                        corners = NavTransitionCorners(top, top, bottom, bottom),
                        sourceKey = sourceKey,
                    ),
                )
                .semantics { isTraversalGroup = true }
                .clip(shape)
                .background(color),
        ) {
            content()
            if (!position.roundsBottom) {
                CouiDivider()
            }
        }
    }
}

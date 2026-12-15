package com.reamicro.fix.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Density
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.segmentbutton.SegmentedControl as CouiSegmentedControl
import com.itos.coui.theme.CouiTheme
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRow
import top.yukonga.miuix.kmp.glass.GlassSegmentedTabRowDefaults
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Page filters and dialog pickers each use their theme's own gesture and indicator motion. */
@Composable
internal fun ModuleSegmentedTabRow(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    backdrop: Backdrop? = null,
    glassActive: Boolean = LocalModuleThemeConfig.current.active.blurEnabled && isRuntimeShaderSupported(),
    enabled: Boolean = true,
    allowReselect: Boolean = false,
) {
    if (isModuleCouiStyle()) {
        if (tabs.isEmpty()) return
        val renderer = if (backdrop != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            remember { runCatching { CouiFloatingRenderer() }.getOrNull() }
        } else null
        val source = if (renderer != null) rememberCouiBackdrop() else null
        Box(modifier) {
            if (source != null) {
                // Only the opaque card behind the selector may enter its sampling layer.
                val colors = CouiTheme.colorScheme
                Box(Modifier.matchParentSize().couiBackdrop(source)
                    .background(colors.card.compositeOver(colors.background)))
            }
            CouiSegmentedControl(
                modifier = Modifier.fillMaxWidth(),
                labels = tabs,
                selectedIndex = selectedIndex.coerceIn(tabs.indices),
                enabled = enabled,
                backdrop = source,
                renderer = renderer,
                commitOnRelease = true,
                onSelected = onSelect,
            )
        }
        return
    }
    val haptic = LocalHapticFeedback.current
    val surface = MiuixTheme.colorScheme.surface
    val darkTheme = surface.luminance() < 0.5f
    val resolvedBackdrop = backdrop ?: rememberSolidColorBackdrop(surface)
    val rowModifier = if (enabled) modifier else modifier
        .graphicsLayer { alpha = 0.45f }
        .focusProperties { canFocus = false }
        .onPreviewKeyEvent { true }
        .clearAndSetSemantics {
            disabled()
            contentDescription = tabs.joinToString(", ")
            tabs.getOrNull(selectedIndex.coerceIn(0, tabs.lastIndex.coerceAtLeast(0)))?.let {
                stateDescription = it
            }
        }

    Box(modifier = rowModifier, propagateMinConstraints = true) {
        // RC6 moves its indicator before onSelect and has no enabled parameter. Recreate its
        // pointer handler on a mode change so an in-flight drag cannot survive disabling.
        key(enabled) {
            GlassSegmentedTabRow(
                tabs = tabs,
                selectedIndex = selectedIndex,
                onSelect = { index ->
                    if (!enabled) return@GlassSegmentedTabRow
                    if (allowReselect || index != selectedIndex) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelect(index)
                    }
                },
                backdrop = resolvedBackdrop,
                style = GlassDefaults.style(darkTheme),
                surfaceAlpha = if (glassActive) 1f else 0f,
                stroke = GlassSegmentedTabRowDefaults.stroke(),
                shadow = null,
                material = GlassSegmentedTabRowDefaults.material(),
                trackColor = MiuixTheme.colorScheme.onSurface.copy(alpha = if (darkTheme) 0.08f else 0.06f),
            )
        }
        if (!enabled) {
            // A sibling above the row owns its hit path. Consuming a parent's down would not
            // stop RC6's awaitFirstDown(requireUnconsumed = false) from moving the indicator.
            // Leave events unconsumed so the surrounding page can still scroll.
            Box(Modifier.matchParentSize().pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) awaitPointerEvent()
                }
            })
        }
    }
}

@Composable
private fun rememberSolidColorBackdrop(color: Color): Backdrop = remember(color) {
    SolidColorBackdrop(color)
}

@Stable
private data class SolidColorBackdrop(private val color: Color) : Backdrop {
    override val isCoordinatesDependent: Boolean = false

    override fun DrawScope.drawBackdrop(
        density: Density,
        coordinates: LayoutCoordinates?,
        layerBlock: (GraphicsLayerScope.() -> Unit)?,
        downscaleFactor: Float,
    ) {
        val margin = maxOf(size.width, size.height) * 2f
        drawRect(
            color = color,
            topLeft = Offset(-margin, -margin),
            size = Size(size.width + margin * 2f, size.height + margin * 2f),
        )
    }
}

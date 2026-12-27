// Adapted from Miuix GlassNavigationBar, GlassNavigationIndicator and NavigationDragTarget.
// Copyright 2026, compose-miuix-ui contributors
// SPDX-License-Identifier: Apache-2.0

package com.reamicro.fix.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorProducer
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import androidx.compose.ui.util.fastRoundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.BadgedBox
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.glass.glassPressScale
import top.yukonga.miuix.kmp.material.EdgeStroke
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassMaterial
import top.yukonga.miuix.kmp.material.GlassShadow
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.GlassStyle
import top.yukonga.miuix.kmp.material.internal.InternalGraphicsResourceApi
import top.yukonga.miuix.kmp.material.internal.rememberGraphicsResourceGeneration
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

/**
 * Exact visual and layout dimensions extracted from HyperOS DeskClock 18.33.0
 * (`BottomNavigator`, `BottomNavigatorLayoutHelper`, `res/layout/bottom_navigator_item.xml`,
 * `ResponsiveActionMenuView`, `SingleItemLayoutStrategy`, `ActionMenuItemViewChildren`, and
 * `miuix_action_icon_delete_light/dark.xml`).
 *
 * Shared by both the persistent OS4 glass bottom navigation bar ([ModuleGlassNavigationBar]) and
 * the selection-mode floating delete bar ([ModuleSelectionDeleteBar]) so their heights, icon
 * optical scale, typography, and bottom gesture-bar clearance align pixel-for-pixel.
 */
internal object ModuleDeskClockBarSpec {
    /** Default capsule height (`miuix_navigator_floating_background.xml`: radius `28dp`). */
    val Height: Dp = 56.dp

    /** Large-font capsule height (`fontScale >= 1.6f`, radius `31dp`). */
    val LargeFontHeight: Dp = 62.dp

    /** Font-scale threshold at which DeskClock switches to large-font bottom bar metrics. */
    const val LargeFontScaleThreshold: Float = 1.6f

    /** Horizontal outer margin from screen edges (`BottomNavigatorLayoutHelper`: `24dp`). */
    val HorizontalScreenMargin: Dp = 24.dp

    /** Available width threshold above which 4–5 item bars cap at [WideScreenMaxCapsuleWidth]. */
    val WideScreenAvailableWidthThreshold: Dp = 400.dp

    /** Centered capsule width cap on wide screens for 4–5 destinations. */
    val WideScreenMaxCapsuleWidth: Dp = 344.dp

    /** Minimum per-destination width when hosting 2–3 destinations. */
    val TwoOrThreeItemsMinItemWidth: Dp = 88.dp

    /**
     * Icon box size (`28dp x 28dp`).
     *
     * DeskClock renders `SymbolDrawable(28dp box, 21dp iconSize)`. In Miuix's `VariableSymbol`
     * coordinate space (`emHeight = 1330` on a `1000`-unit font em), `21dp * 1.33 = 27.93dp`,
     * so rendering `VariableSymbol` at `28dp` with scale `1.0f` matches DeskClock 1:1.
     */
    val IconSize: Dp = 28.dp

    /** Fixed caption size (`miuix_font_size_footnote3` & `ITEM_TEXT_SIZE_DP`: `11dp`). */
    val LabelSize: Dp = 11.dp

    /** Large-font caption size (`LARGE_FONT_TEXT_SIZE_DP`: `16dp`). */
    val LargeLabelSize: Dp = 16.dp

    /** Gap between icon and label (`0dp`). */
    val LabelSpacing: Dp = 0.dp

    /** Vertical content padding inside each navigation destination (`6dp`). */
    val ContentPaddingVertical: Dp = 6.dp

    /** Vertical inset between bar edge and indicator (`mItemVerticalMargin = 3dp`). */
    val IndicatorPaddingVertical: Dp = 3.dp

    /** Horizontal content inset (`8dp`); minus [IndicatorOverhang] (`5dp`) yields `3dp` outer inset. */
    val ContentPaddingHorizontal: Dp = 8.dp

    /** Horizontal indicator overhang past each equal-width slot (`5dp`). */
    val IndicatorOverhang: Dp = 5.dp

    /** Single-item floating delete pill minimum width (`SingleItemLayoutStrategy`: `114dp`). */
    val DeletePillMinWidth: Dp = 114.dp

    /** Horizontal padding inside the floating delete pill (`3dp + 10dp = 13dp`). */
    val DeletePillHorizontalPadding: Dp = 13.dp

    /** Vertical clearance threshold (`BottomNavigator.BOTTOM_INSET_THRESHOLD_DP = 24`). */
    val BottomInsetThreshold: Dp = 24.dp

    /** Extra gap added above system inset when `bottomInset >= 24dp`. */
    val BottomBarGapAboveInset: Dp = 4.dp

    /** DeskClock `ActionMenuItemViewChildren` / `SymbolDrawable` state alphas. */
    const val DeleteNormalAlphaLight: Float = 1.0f
    const val DeleteNormalAlphaDark: Float = 0.95f
    const val DeletePressedAlphaLight: Float = 0.6f
    const val DeletePressedAlphaDark: Float = 0.5f
    const val DeleteDisabledAlphaLight: Float = 0.3f
    const val DeleteDisabledAlphaDark: Float = 0.4f

    fun heightFor(fontScale: Float): Dp =
        if (fontScale >= LargeFontScaleThreshold) LargeFontHeight else Height

    fun labelSizeFor(density: Density): TextUnit = with(density) {
        if (fontScale >= LargeFontScaleThreshold) LargeLabelSize.toSp() else LabelSize.toSp()
    }
}

@Composable
internal fun bottomBarHorizontalInsets(enabled: Boolean): Modifier {
    if (!enabled) return Modifier
    val cutout = WindowInsets.displayCutout
    val navBars = WindowInsets.navigationBars
    val insets = remember(cutout, navBars) { cutout.union(navBars).only(WindowInsetsSides.Horizontal) }
    return Modifier.windowInsetsPadding(insets)
}

/**
 * Applies DeskClock's `BottomNavigator.getBottomMargin()` bottom inset spacing:
 * - When system bottom inset `< 24.dp`, reserves `24.dp`.
 * - Otherwise reserves `bottomInset + 4.dp`.
 *
 * Shared by [ModuleGlassNavigationBar] and [ModuleSelectionDeleteBar] so handoff between the
 * persistent bottom bar and the selection delete bar has zero vertical jump.
 */
@Composable
internal fun deskClockBottomBarPadding(enabled: Boolean = true): Modifier {
    if (!enabled) return Modifier
    val bottomInset = rememberDeskClockBottomInset()
    return Modifier.layout { measurable, constraints ->
        val insetPx = bottomInset(this)
        val thresholdPx = ModuleDeskClockBarSpec.BottomInsetThreshold.roundToPx()
        val gapPx = ModuleDeskClockBarSpec.BottomBarGapAboveInset.roundToPx()
        val padding = if (insetPx < thresholdPx) thresholdPx else insetPx + gapPx
        val placeable = measurable.measure(constraints.offset(vertical = -padding))
        layout(placeable.width, constraints.constrainHeight(placeable.height + padding)) {
            placeable.placeRelative(0, 0)
        }
    }
}

@Composable
private fun rememberDeskClockBottomInset(): Density.() -> Int {
    val navigationBars = WindowInsets.navigationBars
    val displayCutout = WindowInsets.displayCutout
    val captionBar = WindowInsets.captionBar
    val captionBottom = animateDpAsState(
        targetValue = with(LocalDensity.current) { captionBar.getBottom(this).coerceAtLeast(0).toDp() },
        animationSpec = tween(durationMillis = 300),
        label = "deskClockCaptionInset",
    )
    return remember(navigationBars, displayCutout, captionBottom) {
        {
            maxOf(navigationBars.getBottom(this), displayCutout.getBottom(this), captionBottom.value.roundToPx())
        }
    }
}

/**
 * Persistent HyperOS 4 glass bottom navigation bar backed by Miuix `0.9.5-rc06` [glassPanel] and
 * [GlassMotion] physics, sized and typeset to match HyperOS DeskClock 18.33.0 (`56dp`/`62dp`
 * capsule height, `28dp` icons, `11dp`/`16dp` SemiBold labels, `344dp` wide-screen cap, and
 * `24dp` / `inset + 4dp` bottom margin).
 */
@OptIn(InternalGraphicsResourceApi::class)
@Composable
internal fun ModuleGlassNavigationBar(
    items: List<GlassNavigationItem>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    backdrop: Backdrop?,
    modifier: Modifier = Modifier,
    defaultWindowInsetsPadding: Boolean = true,
    style: GlassStyle = GlassDefaults.Style,
    shape: GlassShape = GlassShape(CornerSize(50), CornerSize(50), CornerSize(50), CornerSize(50)),
    alpha: Float = 1f,
    visible: Boolean = true,
    stroke: EdgeStroke? = GlassNavigationBarDefaults.stroke(),
    shadow: GlassShadow? = GlassShadows.Float,
    material: GlassMaterial? = GlassNavigationBarDefaults.material(),
    indicatorColor: Color = GlassNavigationBarDefaults.indicatorColor(),
    indicatorPressedColor: Color = GlassNavigationBarDefaults.indicatorPressedColor(),
    selectedColor: Color = if (MiuixTheme.isDynamicColor) {
        MiuixTheme.colorScheme.primary
    } else {
        MiuixTheme.colorScheme.onBackground
    },
    unselectedColor: Color = MiuixTheme.colorScheme.onBackground,
) {
    if (items.isEmpty()) return
    val index = selectedIndex.coerceIn(0, items.lastIndex)
    val iconGeneration = rememberGraphicsResourceGeneration()
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val barHeight = ModuleDeskClockBarSpec.heightFor(density.fontScale)
    val labelSize = ModuleDeskClockBarSpec.labelSizeFor(density)
    val slots = with(density) {
        NavigationSlots(
            count = items.size,
            inset = ModuleDeskClockBarSpec.ContentPaddingHorizontal.roundToPx().toFloat(),
            overhang = ModuleDeskClockBarSpec.IndicatorOverhang.toPx(),
        )
    }
    val scope = rememberCoroutineScope()
    val indicator = remember(scope) { NavigationIndicatorState(scope) }
    val barWidth = remember { mutableIntStateOf(0) }
    val onSelectState by rememberUpdatedState(onSelect)
    val chipPressed by remember(indicator) { derivedStateOf { indicator.pressedIndex >= 0 } }

    // Revisit the selection on release even if the user cancelled or picked the same tab.
    LaunchedEffect(index, slots, indicator.settleGeneration) {
        snapshotFlow { barWidth.intValue }.collectLatest { width ->
            if (indicator.pressedIndex < 0 && slots.slotWidth(width) > 0f) {
                indicator.settle(slots.bounds(index, width))
            }
        }
    }
    val input = if (visible) {
        Modifier.navigationGestures(slots, layoutDirection, indicator) { onSelectState(it) }
    } else Modifier

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(bottomBarHorizontalInsets(defaultWindowInsetsPadding))
            .then(modifier)
            .then(deskClockBottomBarPadding(defaultWindowInsetsPadding))
            .moduleBottomNavShowHide(visible)
            .deskClockNavBarWidth(items.size),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = barHeight)
                .glassPanel(
                    backdrop = backdrop,
                    shape = shape,
                    style = style,
                    alpha = alpha,
                    material = material,
                    stroke = stroke,
                    shadow = shadow,
                    shading = false,
                    fallback = Modifier.clip(shape).background(MiuixTheme.colorScheme.surfaceContainer),
                )
                .onSizeChanged { barWidth.intValue = it.width }
                .then(input),
            contentAlignment = Alignment.Center,
        ) {
            ModuleGlassNavigationIndicator(
                pressed = chipPressed,
                height = barHeight - ModuleDeskClockBarSpec.IndicatorPaddingVertical * 2,
                color = indicatorColor,
                pressedColor = indicatorPressedColor,
                modifier = Modifier
                    .matchParentSize()
                    .padding(vertical = ModuleDeskClockBarSpec.IndicatorPaddingVertical)
                    .layout { measurable, constraints ->
                        val bounds = indicator.bounds(slots, index, constraints.maxWidth)
                        val start = bounds.x.fastRoundToInt()
                        val width = (bounds.y.fastRoundToInt() - start).coerceAtLeast(0)
                        val placeable = measurable.measure(
                            constraints.copy(minWidth = width, maxWidth = width),
                        )
                        layout(constraints.maxWidth, placeable.height) {
                            placeable.placeRelative(IntOffset(start, 0))
                        }
                    },
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .selectableGroup()
                    .padding(horizontal = ModuleDeskClockBarSpec.ContentPaddingHorizontal),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                val pressedIndexProvider = remember(indicator) { { indicator.pressedIndex } }
                items.forEachIndexed { position, item ->
                    key(item) {
                        ModuleGlassNavigationBarItem(
                            item = item,
                            iconGeneration = iconGeneration,
                            position = position,
                            selected = position == index,
                            pressedIndexProvider = pressedIndexProvider,
                            selectedColor = selectedColor,
                            unselectedColor = unselectedColor,
                            labelSize = labelSize,
                            height = barHeight,
                            interactionEnabled = visible,
                            onSelect = onSelectState,
                        )
                    }
                }
            }
        }
    }
}

/** The row, indicator and pointer hit regions use the same rounded horizontal padding. */
private data class NavigationSlots(val count: Int, val inset: Float, val overhang: Float) {
    val edge = inset - overhang

    fun slotWidth(width: Int): Float = ((width - inset * 2) / count).coerceAtLeast(0f)

    fun indexAt(x: Float, width: Int): Int =
        ((x - inset) / slotWidth(width)).toInt().coerceIn(0, count - 1)

    fun bounds(index: Int, width: Int): Offset {
        val slot = slotWidth(width)
        return Offset(edge + index * slot, inset + overhang + (index + 1) * slot)
    }
}

private class NavigationIndicatorState(private val scope: CoroutineScope) {
    private val left = Animatable(0f)
    private val right = Animatable(0f)
    var pressedIndex by mutableIntStateOf(-1)
    var settleGeneration by mutableIntStateOf(0)
        private set

    fun release() {
        pressedIndex = -1
        settleGeneration++
    }

    suspend fun settle(bounds: Offset) {
        if (right.value <= left.value) {
            left.snapTo(bounds.x)
            right.snapTo(bounds.y)
        } else {
            animateTo(bounds.x, bounds.y)
        }
    }

    fun animateTo(
        newLeft: Float,
        newRight: Float,
        leftSpring: SpringSpec<Float> = GlassMotion.edgeSpring(newLeft <= left.value),
        rightSpring: SpringSpec<Float> = GlassMotion.edgeSpring(newLeft > left.value),
    ) {
        if (left.targetValue == newLeft && right.targetValue == newRight) return
        scope.launch { left.animateTo(newLeft, leftSpring) }
        scope.launch { right.animateTo(newRight, rightSpring) }
    }

    fun bounds(slots: NavigationSlots, index: Int, width: Int): Offset {
        val edges = if (right.value <= left.value) slots.bounds(index, width) else Offset(left.value, right.value)
        return clampIndicatorBounds(edges.x, edges.y, width.toFloat(), slots.edge)
    }
}

private fun Modifier.navigationGestures(
    slots: NavigationSlots,
    layoutDirection: LayoutDirection,
    indicator: NavigationIndicatorState,
    onSelect: (Int) -> Unit,
): Modifier = pointerInput(slots, layoutDirection, indicator) {
    val rtl = layoutDirection == LayoutDirection.Rtl
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        // Keep the hit regions fixed until release, even if the window resizes during a drag.
        val initialWidth = size.width
        if (slots.slotWidth(initialWidth) <= 0f) return@awaitEachGesture
        val downX = if (rtl) initialWidth - down.position.x else down.position.x
        var selectionX = downX
        var current = slots.indexAt(downX, initialWidth)
        indicator.pressedIndex = current
        val pressed = slots.bounds(current, initialWidth)
        indicator.animateTo(pressed.x, pressed.y)
        val grabOffset = downX - pressed.x
        var dragging = false
        try {
            while (true) {
                val event = awaitPointerEvent()
                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                if (change.isConsumed) break
                val pointerDelta = change.position.x - change.previousPosition.x
                val delta = if (rtl) -pointerDelta else pointerDelta
                selectionX += delta
                val next = slots.indexAt(selectionX, initialWidth)
                if (!change.pressed) {
                    if (change.changedToUp()) {
                        onSelect(next)
                        change.consume()
                    }
                    break
                }
                indicator.pressedIndex = next
                if (!dragging && abs(selectionX - downX) < viewConfiguration.touchSlop) continue
                dragging = true
                val width = size.width
                val x = if (rtl) width - change.position.x else change.position.x
                val target = computeNavigationDragTarget(
                    left = x - grabOffset,
                    width = slots.slotWidth(width) + slots.overhang * 2,
                    minLeft = 0f,
                    maxRight = width.toFloat(),
                    delta = delta,
                    changedItem = next != current,
                )
                indicator.animateTo(target.left, target.right, target.leftSpring, target.rightSpring)
                current = next
                change.consume()
            }
        } finally {
            indicator.release()
        }
    }
}

private fun Modifier.deskClockNavBarWidth(itemCount: Int): Modifier = layout { measurable, constraints ->
    val sideMarginPx = ModuleDeskClockBarSpec.HorizontalScreenMargin.roundToPx()
    val availableWidth = (constraints.maxWidth - sideMarginPx * 2).coerceAtLeast(0)
    val wideThresholdPx = ModuleDeskClockBarSpec.WideScreenAvailableWidthThreshold.roundToPx()
    val maxCapsulePx = ModuleDeskClockBarSpec.WideScreenMaxCapsuleWidth.roundToPx()
    val minItemPx = ModuleDeskClockBarSpec.TwoOrThreeItemsMinItemWidth.roundToPx()
    val targetWidth = when {
        itemCount >= 4 && availableWidth > wideThresholdPx -> minOf(maxCapsulePx, availableWidth)
        itemCount in 2..3 -> minOf(minItemPx * itemCount, availableWidth)
        else -> availableWidth
    }
    val placeable = measurable.measure(
        constraints.copy(minWidth = targetWidth, maxWidth = targetWidth),
    )
    val hostWidth = constraints.maxWidth
    layout(hostWidth, placeable.height) {
        val x = ((hostWidth - placeable.width) / 2).coerceAtLeast(0)
        placeable.placeRelative(x, 0)
    }
}

@Composable
private fun ModuleGlassNavigationIndicator(
    pressed: Boolean,
    height: Dp,
    color: Color,
    pressedColor: Color,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val scale = animateFloatAsState(
        targetValue = if (pressed) {
            glassPressScale(with(density) { height.toPx() }, density.density)
        } else {
            1f
        },
        animationSpec = if (pressed) GlassMotion.pressDown() else GlassMotion.pressUp(),
        label = "moduleGlassNavIndicatorPress",
    )
    val fill = animateColorAsState(
        targetValue = if (pressed) pressedColor else color,
        animationSpec = if (pressed) GlassMotion.navPressEnter() else GlassMotion.navPressExit(),
        label = "moduleGlassNavIndicatorFill",
    )
    Box(
        modifier = modifier
            .graphicsLayer {
                val s = scale.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .drawBehind { drawRect(fill.value) },
    )
}

@Composable
private fun RowScope.ModuleGlassNavigationBarItem(
    item: GlassNavigationItem,
    iconGeneration: Any?,
    position: Int,
    selected: Boolean,
    pressedIndexProvider: () -> Int,
    selectedColor: Color,
    unselectedColor: Color,
    labelSize: TextUnit,
    height: Dp,
    interactionEnabled: Boolean,
    onSelect: (Int) -> Unit,
) {
    val tintState = animateColorAsState(
        targetValue = if (selected) selectedColor else unselectedColor,
        animationSpec = GlassMotion.navContent(),
        label = "moduleGlassNavTint",
    )
    val tintProducer = remember { ColorProducer { tintState.value } }
    val isPressed by remember(position) {
        derivedStateOf { pressedIndexProvider() == position }
    }
    val pressAlpha = animateFloatAsState(
        targetValue = if (isPressed) GlassNavigationBarDefaults.PressedAlpha else 1f,
        animationSpec = GlassMotion.navContentFloat(),
        label = "moduleGlassNavPress",
    )
    Box(
        modifier = Modifier
            .weight(1f)
            .heightIn(min = height)
            .graphicsLayer { alpha = pressAlpha.value }
            .padding(
                horizontal = ModuleDeskClockBarSpec.IndicatorOverhang,
                vertical = ModuleDeskClockBarSpec.ContentPaddingVertical,
            )
            .then(
                if (interactionEnabled) {
                    Modifier
                        .semantics(mergeDescendants = true) {
                            role = Role.Tab
                            this.selected = selected
                            (item.contentDescription ?: item.label)?.let {
                                contentDescription = it
                            }
                            onClick {
                                onSelect(position)
                                true
                            }
                        }
                        .onKeyEvent { event ->
                            val activationKey = event.key == Key.Enter ||
                                event.key == Key.NumPadEnter ||
                                event.key == Key.Spacebar
                            if (activationKey) {
                                if (event.type == KeyEventType.KeyUp) onSelect(position)
                                true
                            } else {
                                false
                            }
                        }
                        .focusable()
                } else {
                    Modifier.clearAndSetSemantics {}
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(ModuleDeskClockBarSpec.LabelSpacing),
        ) {
            BadgedBox(badge = { item.badge?.invoke() }) {
                // Rebuild just the vector cache and tint layer after a graphics reset.
                key(iconGeneration) {
                    Icon(
                        painter = rememberVectorPainter(item.icon),
                        tint = tintProducer,
                        contentDescription = null,
                        modifier = Modifier.size(ModuleDeskClockBarSpec.IconSize),
                    )
                }
            }
            val label = item.label
            if (label != null) {
                val baseLabelStyle = MiuixTheme.textStyles.footnote2
                val labelTextStyle = remember(baseLabelStyle, labelSize) {
                    baseLabelStyle.copy(
                        fontSize = labelSize,
                        fontWeight = FontWeight.SemiBold,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    )
                }
                Text(
                    text = label,
                    color = tintProducer,
                    style = labelTextStyle,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

private data class NavDragTarget(
    val left: Float,
    val right: Float,
    val following: Boolean,
    val movingRight: Boolean,
) {
    val leftSpring: SpringSpec<Float>
        get() = if (following) GlassMotion.navDragFollow() else GlassMotion.edgeSpring(!movingRight)

    val rightSpring: SpringSpec<Float>
        get() = if (following) GlassMotion.navDragFollow() else GlassMotion.edgeSpring(movingRight)
}

private fun computeNavigationDragTarget(
    left: Float,
    width: Float,
    minLeft: Float,
    maxRight: Float,
    delta: Float,
    changedItem: Boolean,
): NavDragTarget {
    val start = left.coerceIn(minLeft, (maxRight - width).coerceAtLeast(minLeft))
    val end = start + width
    val trail = if (changedItem) 0f else (abs(delta) * 4f).coerceAtMost(60f)
    return NavDragTarget(
        left = if (delta > 0f && end < maxRight) start - trail else start,
        right = if (delta < 0f && start > minLeft) end + trail else end,
        following = !changedItem,
        movingRight = delta > 0f,
    )
}

private fun clampIndicatorBounds(
    left: Float,
    right: Float,
    containerWidth: Float,
    inset: Float,
    endInset: Float = inset,
): Offset {
    val min = inset.coerceIn(0f, containerWidth.coerceAtLeast(0f) / 2f)
    val max = (containerWidth - endInset.coerceAtLeast(0f)).coerceAtLeast(min)
    val start = left.coerceIn(min, max)
    return Offset(start, right.coerceIn(start, max))
}

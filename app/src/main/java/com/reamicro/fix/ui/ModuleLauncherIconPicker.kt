package com.reamicro.fix.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.rememberCouiTextStyle
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.squircle.isSquircleEnabled
import top.yukonga.miuix.kmp.squircle.addSquircleRect
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

private const val GRID_COLUMNS = 5

/** Corner radius of an icon as a fraction of its side. */
private const val ICON_CORNER_RATIO = 0.27f

/** Adaptive icon foregrounds are 108dp canvases showing their central 72dp. */
private const val FOREGROUND_BLEED = 1.5f

private val HeroTopPadding = 30.dp
private val HeroIconSize = 88.dp
private val HeroTravel = 60.dp
private val TileFrameMax = 56.dp
private val TileInset = 2.dp
private val TileGap = 4.dp
private val TileRowGap = 12.dp
private val PlateOutset = 3.5.dp

private val PlateSpring = spring(dampingRatio = 0.74f, stiffness = 440f, visibilityThreshold = Offset(0.004f, 0.004f))
private val SwapSpring = spring(dampingRatio = 0.66f, stiffness = 360f, visibilityThreshold = 0.004f)
private val FlowTween = tween<Float>(durationMillis = 460, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))
private val PressSpring = spring<Float>(dampingRatio = 0.6f, stiffness = 700f)

/**
 * Launcher icon picker. One selection drives three finite animations, all read in the draw or
 * layer phase: the plate slides between tiles, the tiles it passes swell, the chosen colours flow
 * from the tapped tile into the stage, and the hero icon turns in from the tile's direction.
 */
@Composable
internal fun LauncherIconPickerCard(
    current: ModuleIconStyle,
    onSelect: (ModuleIconStyle) -> Unit,
    iconChangeRequest: LauncherIconReturnToHome.Request?,
    onAnimationFinished: (LauncherIconReturnToHome.Request) -> Unit,
) {
    val coui = isModuleCouiStyle()
    val isDark = modulePageBackgroundColor().luminance() < 0.5f
    val motion = remember { IconSwitchMotion(current, isDark) }
    val geometry = remember { IconGridGeometry() }
    val haptic = LocalHapticFeedback.current
    val onFinished by rememberUpdatedState(onAnimationFinished)

    LaunchedEffect(current, isDark) { motion.show(current, isDark) }
    LaunchedEffect(current, iconChangeRequest) {
        val request = iconChangeRequest?.takeIf { it.key == current.key } ?: return@LaunchedEffect
        snapshotFlow { motion.settled == current }.first { it }
        // Let the completed state reach the next frame before leaving the window.
        withFrameNanos { }
        onFinished(request)
    }

    ModuleCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (coui) CouiPageDefaults.horizontalMargin else 12.dp)
            .padding(bottom = if (coui) CouiPageDefaults.groupSpacing else 12.dp),
        insideMargin = PaddingValues(0.dp),
    ) {
        Box {
            IconStageBackdrop(motion, geometry, isDark, Modifier.matchParentSize())
            Column {
                IconHero(motion)
                IconGrid(
                    geometry = geometry,
                    motion = motion,
                    isDark = isDark,
                    modifier = Modifier
                        .fillMaxWidth()
                        .selectableGroup()
                        .padding(start = 12.dp, top = 14.dp, end = 12.dp, bottom = 16.dp),
                ) {
                    ModuleIconStyle.entries.forEach { style ->
                        LauncherIconTile(
                            style = style,
                            selected = style == current,
                            motion = motion,
                            onClick = {
                                if (style != current) haptic.performHapticFeedback(HapticFeedbackType.ContextClick)
                                onSelect(style)
                            },
                        )
                    }
                }
            }
        }
    }
}

/** Animation state of one icon switch. Frame values are only read in the draw and layer phases. */
@Stable
private class IconSwitchMotion(initial: ModuleIconStyle, isDark: Boolean) {
    /** Plate position in grid cells, so a resized grid needs no retargeting. */
    val plate = Animatable(cellOf(initial), Offset.VectorConverter)

    /** Hero swap progress. The spring overshoots 1 so the icon lands with a small rebound. */
    val swap = Animatable(1f)

    /** Colour progress, kept monotonic so tints never flicker with the spring. */
    val flow = Animatable(1f)

    var incoming by mutableStateOf(initial)
        private set
    var outgoing by mutableStateOf<ModuleIconStyle?>(null)
        private set
    var fromPalette by mutableStateOf(iconStagePalette(initial, isDark))
        private set
    var toPalette by mutableStateOf(fromPalette)
        private set
    var settled by mutableStateOf<ModuleIconStyle?>(initial)
        private set

    /** Grid cell the new colours flow out of. */
    var source = cellOf(initial)
        private set

    // Written before `incoming` changes; the layer blocks that use them observe `incoming`.
    private var direction = Offset(1f, 0f)
    private var exitFrom = enterPose(1f, direction)
    private var labelExitAlpha = 1f
    private var labelExitShift = Offset.Zero

    suspend fun show(target: ModuleIconStyle, isDark: Boolean) {
        val palette = iconStagePalette(target, isDark)
        val cell = cellOf(target)
        if (target == incoming) {
            // First run or a theme change: nothing to switch.
            plate.snapTo(cell)
            swap.snapTo(1f)
            flow.snapTo(1f)
            outgoing = null
            fromPalette = palette
            toPalette = palette
            settled = target
            return
        }
        settled = null
        // An interrupted switch hands its half-arrived icon over as the one that leaves.
        val progress = swap.value
        val labelProgress = labelProgress(progress)
        exitFrom = enterPose(progress, direction)
        labelExitAlpha = (labelProgress / LABEL_FADE_IN).coerceIn(0f, 1f)
        labelExitShift = direction * (1f - labelProgress)
        fromPalette = lerpStagePalette(fromPalette, toPalette, flow.value)
        toPalette = palette

        val travel = cell - plate.value
        val distance = travel.getDistance()
        direction = if (distance > 0.01f) travel / distance else Offset(1f, 0f)
        source = cell
        outgoing = incoming
        incoming = target
        swap.snapTo(0f)
        flow.snapTo(0f)
        coroutineScope {
            launch { plate.animateTo(cell, PlateSpring) }
            launch { swap.animateTo(1f, SwapSpring) }
            launch { flow.animateTo(1f, FlowTween) }
        }
        outgoing = null
        settled = target
    }

    /** How close the plate is to [cell]: 1 on it, 0 a full cell away. */
    fun focus(cell: Offset): Float {
        val near = (1f - (plate.value - cell).getDistance()).coerceIn(0f, 1f)
        return near * near * (3f - 2f * near)
    }

    fun heroLayer(scope: GraphicsLayerScope, style: ModuleIconStyle, travelPx: Float) = with(scope) {
        val progress = swap.value
        val pose = if (style == incoming) enterPose(progress, direction) else exitPose(exitFrom, progress, direction)
        alpha = pose.alpha
        scaleX = pose.scale
        scaleY = pose.scale
        translationX = pose.shift.x * travelPx
        translationY = pose.shift.y * travelPx * 0.7f
        // Turntable: the side an icon travels from recedes.
        rotationY = pose.tilt.x
        rotationX = -pose.tilt.y
    }

    fun labelLayer(scope: GraphicsLayerScope, style: ModuleIconStyle, travelPx: Float) = with(scope) {
        val progress = swap.value
        val shift = if (style == incoming) {
            val arrived = labelProgress(progress)
            alpha = (arrived / LABEL_FADE_IN).coerceIn(0f, 1f)
            direction * (1f - arrived)
        } else {
            val left = progress.coerceIn(0f, 1f)
            alpha = labelExitAlpha * (1f - left / 0.34f).coerceIn(0f, 1f)
            lerp(labelExitShift, direction * -1f, left)
        }
        translationX = shift.x * travelPx
        translationY = shift.y * travelPx
        // Glyphs do not overlap, so the fade needs no offscreen buffer.
        compositingStrategy = CompositingStrategy.ModulateAlpha
    }
}

private const val LABEL_FADE_IN = 0.5f

/** The label trails the icon by a beat. */
private fun labelProgress(progress: Float): Float = ((progress - 0.12f) / 0.88f).coerceAtLeast(0f)

private class HeroPose(val alpha: Float, val scale: Float, val shift: Offset, val tilt: Offset)

private fun enterPose(progress: Float, direction: Offset): HeroPose {
    val remaining = 1f - progress
    return HeroPose(
        alpha = (progress / 0.42f).coerceIn(0f, 1f),
        scale = 1f - 0.26f * remaining,
        shift = direction * remaining,
        tilt = direction * (remaining * 26f),
    )
}

private fun exitPose(start: HeroPose, progress: Float, direction: Offset): HeroPose {
    val left = progress.coerceIn(0f, 1f)
    return HeroPose(
        alpha = start.alpha * (1f - left / 0.46f).coerceIn(0f, 1f),
        scale = lerp(start.scale, 0.76f, left),
        shift = lerp(start.shift, direction * -0.8f, left),
        tilt = lerp(start.tilt, direction * -22f, left),
    )
}

private fun cellOf(style: ModuleIconStyle): Offset =
    Offset((style.ordinal % GRID_COLUMNS).toFloat(), (style.ordinal / GRID_COLUMNS).toFloat())

/** Grid measurements shared with the backdrop, written in layout and read in draw. */
@Stable
private class IconGridGeometry {
    /** Grid position inside the card. */
    var position by mutableStateOf(Offset.Zero)

    /** Centre of the first tile's icon frame, in grid coordinates. */
    var origin by mutableStateOf(Offset.Unspecified)

    /** Distance between neighbouring tile centres. */
    var step by mutableStateOf(Offset.Zero)

    var frame by mutableFloatStateOf(0f)

    fun center(cell: Offset): Offset {
        val first = origin
        return if (first.isSpecified) Offset(first.x + cell.x * step.x, first.y + cell.y * step.y) else first
    }
}

@Composable
private fun IconStageBackdrop(
    motion: IconSwitchMotion,
    geometry: IconGridGeometry,
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier.drawWithCache {
            val icon = HeroIconSize.toPx()
            val focus = Offset(size.width / 2f, HeroTopPadding.toPx() + icon / 2f)
            val radius = max(size.width * 0.62f, icon * 2.2f)
            val fromGlow = ambientBrush(motion.fromPalette, radius, isDark)
            val toGlow = ambientBrush(motion.toPalette, radius, isDark)
            val floor = Offset(focus.x, focus.y + icon / 2f + 7.dp.toPx())
            val floorRadius = icon * 0.58f
            val fromFloor = floorBrush(motion.fromPalette, floor, floorRadius, isDark)
            val toFloor = floorBrush(motion.toPalette, floor, floorRadius, isDark)
            // Cached gradients are only moved, scaled and faded per frame.
            onDrawBehind {
                val flow = motion.flow.value
                if (flow < 1f) {
                    translate(focus.x, focus.y) { drawCircle(fromGlow, radius, Offset.Zero, alpha = 1f - flow) }
                }
                // The new colours leave the tapped tile and open up behind the hero icon.
                val tile = geometry.center(motion.source)
                val start = if (tile.isSpecified) tile + geometry.position else focus
                translate(lerp(start.x, focus.x, flow), lerp(start.y, focus.y, flow)) {
                    scale(0.24f + 0.76f * flow, pivot = Offset.Zero) {
                        drawCircle(toGlow, radius, Offset.Zero, alpha = (flow / 0.3f).coerceAtMost(1f))
                    }
                }
                // The floor shadow tightens while the icons are in the air.
                val lift = sin(PI.toFloat() * motion.swap.value.coerceIn(0f, 1f))
                val grounded = 1f - 0.55f * lift
                scale(1f - 0.3f * lift, 0.24f, pivot = floor) {
                    if (flow < 1f) drawCircle(fromFloor, floorRadius, floor, alpha = (1f - flow) * grounded)
                    drawCircle(toFloor, floorRadius, floor, alpha = flow * grounded)
                }
            }
        },
    )
}

private fun ambientBrush(palette: IconStagePalette, radius: Float, isDark: Boolean): Brush = Brush.radialGradient(
    0f to palette.primary.copy(alpha = if (isDark) 0.46f else 0.34f),
    0.42f to palette.secondary.copy(alpha = if (isDark) 0.22f else 0.17f),
    0.76f to palette.highlight.copy(alpha = if (isDark) 0.07f else 0.06f),
    1f to palette.highlight.copy(alpha = 0f),
    center = Offset.Zero,
    radius = radius,
)

private fun floorBrush(palette: IconStagePalette, center: Offset, radius: Float, isDark: Boolean): Brush {
    val shade = if (isDark) Color.Black else lerp(palette.primary, Color.Black, 0.45f)
    return Brush.radialGradient(
        0f to shade.copy(alpha = if (isDark) 0.55f else 0.36f),
        1f to shade.copy(alpha = 0f),
        center = center,
        radius = radius,
    )
}

@Composable
private fun IconHero(motion: IconSwitchMotion) {
    val travel = with(LocalDensity.current) { HeroTravel.toPx() }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = HeroTopPadding, bottom = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.size(HeroIconSize)) {
            HeroLayers(motion) { style ->
                LauncherIconGraphic(
                    style = style,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { motion.heroLayer(this, style, travel) },
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Box(contentAlignment = Alignment.Center) {
            HeroLayers(motion) { style ->
                Text(
                    text = stringResource(style.labelRes),
                    style = moduleTitleTextStyle(),
                    fontWeight = if (isModuleCouiStyle()) FontWeight.Medium else FontWeight.SemiBold,
                    color = moduleOnSurfaceColor(),
                    maxLines = 1,
                    modifier = Modifier.graphicsLayer { motion.labelLayer(this, style, travel * 0.4f) },
                )
            }
        }
    }
}

/** The leaving style below the arriving one. Keys keep each style's painter across the handover. */
@Composable
private fun HeroLayers(motion: IconSwitchMotion, content: @Composable (ModuleIconStyle) -> Unit) {
    motion.outgoing?.let { style -> key(style) { content(style) } }
    val incoming = motion.incoming
    key(incoming) { content(incoming) }
}

@Composable
private fun IconGrid(
    geometry: IconGridGeometry,
    motion: IconSwitchMotion,
    isDark: Boolean,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val squircle = isSquircleEnabled()
    Layout(
        content = content,
        modifier = modifier
            .onPlaced { geometry.position = it.positionInParent() }
            .drawWithCache {
                val side = geometry.frame + PlateOutset.toPx() * 2f
                val half = side / 2f
                val outline = Path().apply {
                    addSquircleRect(side, side, side * ICON_CORNER_RATIO, squircleEnabled = squircle)
                }
                val stroke = Stroke(1.6.dp.toPx())
                val from = motion.fromPalette
                val to = motion.toPalette
                val fromRing = ringBrush(from, side)
                val toRing = ringBrush(to, side)
                val fill = if (isDark) 0.22f else 0.13f
                onDrawBehind {
                    val cell = motion.plate.value
                    val center = geometry.center(cell)
                    if (!center.isSpecified || geometry.frame <= 0f) return@onDrawBehind
                    val flow = motion.flow.value
                    // Squash and stretch along the travel axis, from the spring's own velocity.
                    val velocity = motion.plate.velocity
                    val stretch = ((abs(velocity.x) - abs(velocity.y)) * 0.011f).coerceIn(-0.2f, 0.2f)
                    translate(center.x - half, center.y - half) {
                        scale(1f + stretch, 1f - stretch * 0.7f, pivot = Offset(half, half)) {
                            drawPath(outline, lerp(from.primary, to.primary, flow), alpha = fill)
                            if (flow < 1f) drawPath(outline, fromRing, alpha = 1f - flow, style = stroke)
                            drawPath(outline, toRing, alpha = flow, style = stroke)
                        }
                    }
                }
            },
    ) { measurables, constraints ->
        val gap = TileGap.roundToPx()
        val rowGap = TileRowGap.roundToPx()
        val cellWidth = ((constraints.maxWidth - gap * (GRID_COLUMNS - 1)) / GRID_COLUMNS).coerceAtLeast(0)
        val placeables = measurables.map { it.measure(Constraints.fixedWidth(cellWidth)) }
        val rowHeight = placeables.maxOfOrNull { it.height } ?: 0
        val rows = (placeables.size + GRID_COLUMNS - 1) / GRID_COLUMNS
        val frame = min(TileFrameMax.roundToPx(), cellWidth)
        geometry.frame = frame.toFloat()
        geometry.step = Offset((cellWidth + gap).toFloat(), (rowHeight + rowGap).toFloat())
        geometry.origin = Offset(cellWidth / 2f, TileInset.toPx() + frame / 2f)
        layout(constraints.maxWidth, rows * rowHeight + (rows - 1).coerceAtLeast(0) * rowGap) {
            placeables.forEachIndexed { index, placeable ->
                placeable.place(index % GRID_COLUMNS * (cellWidth + gap), index / GRID_COLUMNS * (rowHeight + rowGap))
            }
        }
    }
}

private fun ringBrush(palette: IconStagePalette, side: Float): Brush = Brush.linearGradient(
    listOf(palette.highlight, palette.primary, palette.secondary),
    start = Offset.Zero,
    end = Offset(side, side),
)

@Composable
private fun LauncherIconTile(
    style: ModuleIconStyle,
    selected: Boolean,
    motion: IconSwitchMotion,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    val press = animateFloatAsState(if (pressed) 1f else 0f, PressSpring, label = "iconTilePress")
    val cell = remember(style) { cellOf(style) }
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .selectable(
                selected = selected,
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(vertical = TileInset),
    ) {
        LauncherIconGraphic(
            style = style,
            modifier = Modifier
                .widthIn(max = TileFrameMax)
                .fillMaxWidth()
                .aspectRatio(1f)
                .graphicsLayer {
                    // The tile under the plate swells; pressing is the only other feedback.
                    val scale = (0.94f + 0.12f * motion.focus(cell)) * (1f - 0.08f * press.value)
                    scaleX = scale
                    scaleY = scale
                }
                .padding(TileInset),
        )
        Spacer(Modifier.height(8.dp))
        val coui = isModuleCouiStyle()
        Text(
            text = stringResource(style.labelRes),
            style = if (coui) rememberCouiTextStyle(CouiTextKind.GroupTitle)
                else MiuixTheme.textStyles.main.copy(fontSize = 11.5.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            color = when {
                !coui -> moduleOnSurfaceColor()
                selected -> moduleAccentColor()
                else -> moduleSecondaryTextColor()
            },
            modifier = Modifier.graphicsLayer {
                alpha = if (coui) 1f else 0.56f + 0.44f * motion.focus(cell)
                compositingStrategy = CompositingStrategy.ModulateAlpha
            },
        )
    }
}

/** One launcher icon filling [modifier]'s bounds: background, bled foreground and a hairline edge. */
@Composable
private fun LauncherIconGraphic(style: ModuleIconStyle, modifier: Modifier = Modifier) {
    val background = colorResource(style.background)
    val squircle = isSquircleEnabled()
    val isDark = modulePageBackgroundColor().luminance() < 0.5f
    Image(
        painter = painterResource(style.foreground),
        // The style name is always shown as text next to the icon.
        contentDescription = null,
        modifier = modifier
            .drawWithCache {
                val outline = Path().apply {
                    addSquircleRect(size.width, size.height, size.minDimension * ICON_CORNER_RATIO, squircleEnabled = squircle)
                }
                val edge = Brush.verticalGradient(
                    if (isDark) {
                        listOf(Color.White.copy(alpha = 0.24f), Color.White.copy(alpha = 0.06f))
                    } else {
                        listOf(Color.Black.copy(alpha = 0.06f), Color.Black.copy(alpha = 0.14f))
                    },
                )
                val stroke = Stroke(0.6.dp.toPx())
                onDrawWithContent {
                    // A cached path clip keeps every icon free of its own offscreen layer.
                    clipPath(outline) {
                        drawRect(background)
                        this@onDrawWithContent.drawContent()
                    }
                    drawPath(outline, edge, style = stroke)
                }
            }
            .layout { measurable, constraints ->
                val width = constraints.maxWidth
                val height = constraints.maxHeight
                val placeable = measurable.measure(
                    Constraints.fixed((width * FOREGROUND_BLEED).roundToInt(), (height * FOREGROUND_BLEED).roundToInt()),
                )
                layout(width, height) {
                    placeable.place((width - placeable.width) / 2, (height - placeable.height) / 2)
                }
            },
    )
}

internal data class IconStagePalette(
    val primary: Color,
    val secondary: Color,
    val highlight: Color,
)

private fun lerpStagePalette(
    start: IconStagePalette,
    end: IconStagePalette,
    fraction: Float,
): IconStagePalette = IconStagePalette(
    primary = lerp(start.primary, end.primary, fraction),
    secondary = lerp(start.secondary, end.secondary, fraction),
    highlight = lerp(start.highlight, end.highlight, fraction),
)

private val lightIconPalettes = ModuleIconStyle.entries.map { createIconStagePalette(it, false) }
private val darkIconPalettes = ModuleIconStyle.entries.map { createIconStagePalette(it, true) }

internal fun iconStagePalette(style: ModuleIconStyle, isDark: Boolean): IconStagePalette =
    (if (isDark) darkIconPalettes else lightIconPalettes)[style.ordinal]

private fun createIconStagePalette(style: ModuleIconStyle, isDark: Boolean): IconStagePalette = when (style) {
    ModuleIconStyle.DEFAULT -> IconStagePalette(Color(0xFFEC7C50), Color(0xFFF59B4B), Color(0xFFF5B78C))
    ModuleIconStyle.MONO -> if (isDark) {
        IconStagePalette(Color(0xFFE6E6E6), Color(0xFF7A7A7A), Color(0xFFFFFFFF))
    } else {
        IconStagePalette(Color(0xFF5C5C5C), Color(0xFFB8B8B8), Color(0xFFFFFFFF))
    }
    ModuleIconStyle.GOLD -> IconStagePalette(Color(0xFFD5AE63), Color(0xFF8D5B21), Color(0xFFFDE590))
    ModuleIconStyle.NIGHT -> if (isDark) {
        IconStagePalette(Color(0xFFB8B8B8), Color(0xFF222222), Color(0xFFFFFFFF))
    } else {
        IconStagePalette(Color(0xFF141414), Color(0xFF4A4A4A), Color(0xFFE8E8E8))
    }
    ModuleIconStyle.SKY -> IconStagePalette(Color(0xFF3D6B4E), Color(0xFF91B7A1), Color(0xFFDDFAE3))
    ModuleIconStyle.DARK -> if (isDark) {
        IconStagePalette(Color(0xFF9E9E9E), Color(0xFF3A3A3A), Color(0xFFEEEEEE))
    } else {
        IconStagePalette(Color(0xFF3D3D3D), Color(0xFF8E8E8E), Color(0xFFE2E2E2))
    }
    ModuleIconStyle.ROSE -> IconStagePalette(Color(0xFFDD698C), Color(0xFFF68FAC), Color(0xFFF9E2EB))
    ModuleIconStyle.BLUE -> IconStagePalette(Color(0xFF5587B7), Color(0xFF98C5DF), Color(0xFFF0F1FD))
    ModuleIconStyle.VIOLET -> IconStagePalette(Color(0xFF8C6DB6), Color(0xFF6B43A2), Color(0xFFEADAF8))
    ModuleIconStyle.SLATE -> IconStagePalette(Color(0xFF596E85), Color(0xFF9BAEC3), Color(0xFFC8CED6))
}

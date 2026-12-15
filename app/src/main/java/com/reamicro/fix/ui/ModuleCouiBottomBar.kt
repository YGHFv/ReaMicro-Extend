package com.reamicro.fix.ui

import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import com.itos.coui.backdrop.CouiBackdrop
import com.itos.coui.backdrop.LocalCouiBackdrop
import com.itos.coui.effect.CouiFloatingRenderer
import com.itos.coui.effect.CouiFloatingSurface
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.effect.SpotlightPreset
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.effect.couiFloatingSurface
import com.itos.coui.effect.couiNavigationFeedback
import com.itos.coui.effect.rememberCouiSpotlight
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.motion.couiPressMotion
import com.itos.coui.motion.couiTouchMotion
import com.itos.coui.motion.rememberCouiPressMotion
import com.itos.coui.motion.rememberCouiTouchMotion
import com.itos.coui.navigation.CouiNavigationBarDefaults
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.theme.CouiTheme
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.internal.InternalNavigationBarApi
import top.yukonga.miuix.kmp.internal.navigationBarBottomPadding

@OptIn(InternalNavigationBarApi::class)
@Composable
internal fun CouiModuleBottomBar(
    titles: List<String>,
    outlinedIcons: List<ImageVector>,
    filledIcons: List<ImageVector>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    visible: Boolean = true,
) {
    if (!visible || titles.isEmpty()) return
    val barModifier = Modifier
        .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal))
        .fillMaxWidth()
        .padding(horizontal = 24.dp)
        .then(navigationBarBottomPadding())
        .heightIn(min = GlassNavigationBarDefaults.Height)
    val tabs: @Composable RowScope.(Int, Boolean) -> Unit = { activeIndex, floating ->
        titles.forEachIndexed { index, title ->
            val selected = index == activeIndex
            CouiNavigationTab(
                title = title,
                icon = if (selected) filledIcons[index] else outlinedIcons[index],
                selected = selected,
                floating = floating,
                modifier = Modifier.weight(1f),
                onClick = { onSelect(index) },
            )
        }
    }
    val backdrop = LocalCouiBackdrop.current
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE && backdrop != null) {
        val renderer = remember { runCatching { CouiFloatingRenderer() }.getOrNull() }
        if (renderer != null) {
            CouiNavigationCapsule(barModifier, backdrop, renderer, titles.size, onSelect) { preview ->
                tabs(preview ?: selectedIndex, true)
            }
            return
        }
    }
    Row(
        modifier = barModifier
            .clip(CouiCapsuleShape)
            .background(CouiTheme.colorScheme.card)
            .selectableGroup()
            .padding(
                horizontal = GlassNavigationBarDefaults.ContentPaddingHorizontal,
                vertical = GlassNavigationBarDefaults.IndicatorPaddingVertical,
            ),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs(selectedIndex, false)
    }
}

// KernelSU's COUI bar uses one surface so the two accessory slots take no space.
@RequiresApi(34)
@Composable
private fun CouiNavigationCapsule(
    modifier: Modifier,
    backdrop: CouiBackdrop,
    renderer: CouiFloatingRenderer,
    tabCount: Int,
    onSelect: (Int) -> Unit,
    content: @Composable RowScope.(Int?) -> Unit,
) {
    val density = LocalDensity.current
    val dark = CouiTheme.isDark
    val style = CouiNavigationBarDefaults.transparentActionStyle(dark)
    val material = style.material.copy(extension = with(density) { 4.dp.roundToPx() })
    val layer = rememberGraphicsLayer()
    val motion = rememberCouiTouchMotion(expanded = true)
    val press = rememberCouiPressMotion()
    val (lightInput, drawLight) = rememberCouiSpotlight(
        interactive = true, preset = SpotlightPreset.OpaqueSmall2, dark = dark, color = material.lightColor,
    )
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    var preview by remember(tabCount, rtl) { mutableIntStateOf(-1) }
    val select by rememberUpdatedState(onSelect)
    Box(
        modifier = modifier
            .onSizeChanged { bounds = it }
            .couiFloatingSurface(
                backdrop = backdrop,
                renderer = renderer,
                material = material,
                shadow = style.shadow.copy(smoothCorner = true),
                shape = CouiCapsuleShape,
                contentLayer = layer,
                contourGlowEnabled = LocalCouiContourGlowEnabled.current,
            ) {
                CouiFloatingSurface(
                    bounds = Rect(Offset(motion.translationX.value, motion.translationY.value), bounds.toSize()),
                    scaleX = motion.scaleX.value + press.scale.value - 1f,
                    scaleY = motion.scaleY.value + press.scale.value - 1f,
                )
            },
        propagateMinConstraints = true,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth()
                .graphicsLayer {
                    translationX = motion.translationX.value
                    translationY = motion.translationY.value
                    scaleX = motion.scaleX.value + press.scale.value - 1f
                    scaleY = motion.scaleY.value + press.scale.value - 1f
                }
                .couiTouchMotion(motion, expanded = true)
                .couiPressMotion(press)
                .then(lightInput)
                .drawWithContent { layer.record { this@drawWithContent.drawContent() } }
                .drawBehind { drawLight?.invoke(this) }
                .padding(horizontal = GlassNavigationBarDefaults.ContentPaddingHorizontal)
                .pointerInput(tabCount, rtl) {
                    fun indexAt(x: Float): Int {
                        val slot = (x / size.width * tabCount).toInt().coerceIn(0, tabCount - 1)
                        return if (rtl) tabCount - 1 - slot else slot
                    }
                    detectHorizontalDragGestures(
                        onDragStart = { preview = indexAt(it.x) },
                        onHorizontalDrag = { change, _ -> preview = indexAt(change.position.x) },
                        onDragCancel = { preview = -1 },
                        onDragEnd = {
                            if (preview >= 0) select(preview)
                            preview = -1
                        },
                    )
                }
                .selectableGroup(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content(preview.takeIf { it >= 0 })
        }
    }
}

@Composable
private fun CouiNavigationTab(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    floating: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val source = remember { MutableInteractionSource() }
    val dark = CouiTheme.isDark
    val colors = CouiTheme.colorScheme
    val tint = if (floating) {
        val foreground = if (dark) Color.White else Color.Black
        foreground.copy(alpha = if (selected) 230f / 255f else 184f / 255f)
    } else {
        if (selected) colors.onSurface else colors.onSurfaceVariant
    }
    val tab = if (floating) {
        modifier.heightIn(min = 48.dp).couiNavigationFeedback(dark, source)
    } else {
        modifier.heightIn(min = 48.dp)
            .clip(CouiCapsuleShape)
            .background(if (selected) colors.onSurface.copy(alpha = 0.10f) else Color.Transparent)
            .couiButtonFeedback(dark, source)
    }
    Column(
        modifier = tab.selectable(selected, source, null, role = Role.Tab, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        CouiIcon(
            modifier = Modifier.size(24.dp),
            imageVector = icon,
            contentDescription = null,
            tint = tint,
        )
        BasicText(
            text = title,
            modifier = Modifier.padding(top = if (floating) 2.dp else 0.dp),
            style = if (floating) {
                CouiTheme.typography.body.copy(
                    color = tint, fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Medium,
                )
            } else {
                CouiTheme.typography.label.copy(color = tint)
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

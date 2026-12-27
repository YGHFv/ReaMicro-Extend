@file:OptIn(InternalNavigationBarApi::class)

package com.reamicro.fix.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.fastRoundToInt
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.shape.CouiCapsuleShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.reamicro.fix.R
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.glass.GlassMotion
import top.yukonga.miuix.kmp.glass.GlassNavigationBarDefaults
import top.yukonga.miuix.kmp.glass.glassPanel
import top.yukonga.miuix.kmp.internal.InternalNavigationBarApi
import top.yukonga.miuix.kmp.internal.navigationBarBottomPadding
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.GlassShadows
import top.yukonga.miuix.kmp.material.GlassShape
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.abs

internal val ModuleSelectionToolbarBottomGap = 80.dp

/**
 * Page-level backdrop provided to [ModuleSelectionDeleteBar] so the floating glass pill samples
 * live scrolled content without forming a circular dependency on the bottom bar's own backdrop.
 */
internal val LocalModuleSelectionBarBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/**
 * Motion constants replicated from HyperOS DeskClock 18.33.0 (`ActionBarContextView`,
 * `BottomNavigatorAnimHelper`, `EditableViewHolder`) and aligned with Miuix `0.9.5-rc06`
 * [GlassMotion].
 */
internal object ModuleSelectionMotion {
    const val NAV_HANDOFF_DELAY_MS: Long = GlassMotion.NAV_SHOW_DELAY_MS
    val BOTTOM_MENU_TRANSLATION_DP = 15.dp
    const val BOTTOM_MENU_FADE_MS: Int = 150
    const val BOTTOM_MENU_SELF_BLUR_DP: Float = GlassMotion.NAV_HIDE_BLUR_DP
    const val CHECKBOX_HIDDEN_SCALE: Float = 0.8f
    const val DELETE_PILL_PRESSED_SCALE: Float = 0.95f
    const val DELETE_PILL_DISABLED_ALPHA: Float = 0.38f

    fun bottomMenuSpring(): SpringSpec<Float> = GlassMotion.springOf(0.82f, 0.3f)

    fun topBarShowAlphaSpec(): SpringSpec<Float> = spring(
        dampingRatio = 0.9f,
        stiffness = 322.27f,
    )

    fun topBarHideAlphaSpec(): SpringSpec<Float> = spring(
        dampingRatio = 0.9f,
        stiffness = 986.96f,
    )
}

/**
 * Shared selection-mode progress (`0f` = normal, `1f` = selecting) driven by DeskClock's
 * `ActionBarContextView` spring `(0.82, 0.3)` so every visible list item animates in lockstep
 * with the floating delete bar while reading the value in the draw/layout phase.
 */
@Composable
internal fun rememberSelectionModeProgress(
    selecting: Boolean,
    enterDelayMs: Long = 0L,
): State<Float> {
    val progress = remember { Animatable(if (selecting) 1f else 0f) }
    LaunchedEffect(selecting) {
        if (selecting) {
            if (enterDelayMs > 0L && progress.value < 0.05f) {
                delay(enterDelayMs)
            }
            progress.animateTo(1f, ModuleSelectionMotion.bottomMenuSpring())
        } else {
            progress.animateTo(0f, ModuleSelectionMotion.bottomMenuSpring())
        }
    }
    return progress.asState()
}

/**
 * Applies DeskClock's `BottomNavigatorAnimHelper` / Miuix [GlassNavigationBar] hide-and-show
 * transition (`scale 1f <-> 0.6f`, `folmeSpring(1f, 0.3f)`, coupled alpha and self-blur,
 * `0ms` hide delay / `100ms` show delay) to the module's bottom navigation bars.
 *
 * Preserves measured layout bounds when hidden so [Scaffold] bottom padding never jumps.
 */
internal fun Modifier.moduleBottomNavShowHide(visible: Boolean): Modifier = composed {
    val showScale = remember { Animatable(if (visible) 1f else GlassMotion.NAV_HIDE_SCALE) }
    LaunchedEffect(visible) {
        if (visible) {
            delay(GlassMotion.NAV_SHOW_DELAY_MS)
            showScale.animateTo(1f, GlassMotion.navShowHide())
        } else {
            showScale.animateTo(GlassMotion.NAV_HIDE_SCALE, GlassMotion.navShowHide())
        }
    }
    val semanticsModifier = if (visible) Modifier else Modifier.clearAndSetSemantics {}
    this
        .then(semanticsModifier)
        .layout { measurable, constraints ->
            val placeable = measurable.measure(constraints)
            val visibility = ((showScale.value - GlassMotion.NAV_HIDE_SCALE) / (1f - GlassMotion.NAV_HIDE_SCALE))
                .coerceIn(0f, 1f)
            layout(placeable.width, placeable.height) {
                if (visible || visibility > 0.001f) {
                    placeable.placeRelative(0, 0)
                }
            }
        }
        .graphicsLayer {
            val show = showScale.value
            val visibility = ((show - GlassMotion.NAV_HIDE_SCALE) / (1f - GlassMotion.NAV_HIDE_SCALE))
                .coerceIn(0f, 1f)
            scaleX = show
            scaleY = show
            alpha = visibility
            val blurPx = ((1f - visibility) * GlassMotion.NAV_HIDE_BLUR_DP).dp.toPx()
            renderEffect = if (blurPx > 0.5f) BlurEffect(blurPx, blurPx, TileMode.Decal) else null
        }
}

/**
 * Replicates HyperOS `ActionBarContextView.makeContextViewsShowHideWithAnimation` for the bottom
 * selection delete bar:
 * - Enter: waits [enterDelayMs] (`100ms` when handing off from a bottom navigation bar), then
 *   translates `15.dp -> 0.dp` with `folmeSpring(0.82f, 0.3f)` while linearly fading `0 -> 1` and
 *   clearing self-blur `18.dp -> 0.dp` over `150ms`.
 * - Exit: starts immediately (`0ms`), translating `0.dp -> 15.dp` with `folmeSpring(0.82f, 0.3f)`
 *   while linearly fading `1 -> 0` and blurring `0.dp -> 18.dp` over `150ms`.
 */
@Composable
internal fun ModuleSelectionDeleteBarHost(
    visible: Boolean,
    modifier: Modifier = Modifier,
    enterDelayMs: Long = 0L,
    onOccupiedChange: ((Boolean) -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    var mounted by remember { mutableStateOf(visible) }
    val translationProgress = remember { Animatable(if (visible) 1f else 0f) }
    val materialAlpha = remember { Animatable(if (visible) 1f else 0f) }

    if (visible && !mounted) {
        mounted = true
    }

    LaunchedEffect(mounted) {
        onOccupiedChange?.invoke(mounted)
    }

    LaunchedEffect(visible) {
        if (visible) {
            mounted = true
            if (enterDelayMs > 0L && materialAlpha.value < 0.05f) {
                delay(enterDelayMs)
            }
            coroutineScope {
                launch { translationProgress.animateTo(1f, ModuleSelectionMotion.bottomMenuSpring()) }
                launch {
                    materialAlpha.animateTo(
                        1f,
                        tween(ModuleSelectionMotion.BOTTOM_MENU_FADE_MS, easing = LinearEasing),
                    )
                }
            }
        } else if (mounted) {
            coroutineScope {
                launch { translationProgress.animateTo(0f, ModuleSelectionMotion.bottomMenuSpring()) }
                launch {
                    materialAlpha.animateTo(
                        0f,
                        tween(ModuleSelectionMotion.BOTTOM_MENU_FADE_MS, easing = LinearEasing),
                    )
                }
            }
            if (abs(materialAlpha.value) < 0.005f) {
                mounted = false
            }
        }
    }

    if (!mounted) return

    Box(
        modifier = modifier
            .then(if (visible) Modifier else Modifier.clearAndSetSemantics {})
            .graphicsLayer {
                val alphaValue = materialAlpha.value.coerceIn(0f, 1f)
                val offsetPx = (1f - translationProgress.value) * ModuleSelectionMotion.BOTTOM_MENU_TRANSLATION_DP.toPx()
                translationY = offsetPx
                alpha = alphaValue
                val blurPx = ((1f - alphaValue) * ModuleSelectionMotion.BOTTOM_MENU_SELF_BLUR_DP).dp.toPx()
                renderEffect = if (blurPx > 0.5f) BlurEffect(blurPx, blurPx, TileMode.Decal) else null
            },
        contentAlignment = Alignment.BottomCenter,
    ) {
        content()
    }
}

/**
 * Floating centered single-action delete pill modeled on HyperOS DeskClock 18.33.0
 * `ResponsiveActionMenuView` (`SingleItemLayoutStrategy`, `mSuspendEnabled = true`,
 * `Pured_Thin_Glass`) + `ActionMenuItemViewChildren`, rendered with Miuix `0.9.5-rc06`
 * [glassPanel] and [GlassNavigationBarDefaults].
 */
@Composable
internal fun ModuleSelectionDeleteBar(
    canDelete: Boolean,
    systemBottomInset: Boolean = false,
    backdrop: Backdrop? = null,
    onDelete: () -> Unit,
) {
    val deleteLabel = stringResource(R.string.accounts_delete_action)
    val density = LocalDensity.current
    val coui = isModuleCouiStyle()
    val dark = if (coui) CouiTheme.isDark else MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val interactions = remember { MutableInteractionSource() }
    val pressed by interactions.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && canDelete) ModuleSelectionMotion.DELETE_PILL_PRESSED_SCALE else 1f,
        animationSpec = if (pressed && canDelete) GlassMotion.pressDown() else GlassMotion.pressUp(),
        label = "selectionDeletePressScale",
    )
    val contentAlpha by animateFloatAsState(
        targetValue = when {
            !canDelete && coui -> ModuleSelectionMotion.DELETE_PILL_DISABLED_ALPHA
            !canDelete && dark -> ModuleDeskClockBarSpec.DeleteDisabledAlphaDark
            !canDelete -> ModuleDeskClockBarSpec.DeleteDisabledAlphaLight
            pressed && dark -> ModuleDeskClockBarSpec.DeletePressedAlphaDark
            pressed -> ModuleDeskClockBarSpec.DeletePressedAlphaLight
            dark && !coui -> ModuleDeskClockBarSpec.DeleteNormalAlphaDark
            else -> ModuleDeskClockBarSpec.DeleteNormalAlphaLight
        },
        animationSpec = GlassMotion.navContentFloat(),
        label = "selectionDeleteAlpha",
    )
    val bottomPadding = if (coui) navigationBarBottomPadding(systemBottomInset) else deskClockBottomBarPadding(systemBottomInset)
    val surface = if (coui) {
        Modifier.clip(CouiCapsuleShape)
            .background(CouiTheme.colorScheme.card)
            .couiButtonFeedback(dark = dark, interactionSource = interactions, enabled = canDelete)
    } else {
        selectionDeleteGlass(backdrop, dark)
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .then(bottomBarHorizontalInsets(systemBottomInset))
            .then(bottomPadding)
            .padding(horizontal = ModuleDeskClockBarSpec.HorizontalScreenMargin),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            modifier = Modifier
                .widthIn(min = ModuleDeskClockBarSpec.DeletePillMinWidth)
                .heightIn(min = ModuleDeskClockBarSpec.heightFor(density.fontScale))
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .then(surface)
                .semantics {
                    role = Role.Button
                    contentDescription = deleteLabel
                    if (!canDelete) disabled()
                }
                .clickable(
                    enabled = canDelete,
                    interactionSource = interactions,
                    indication = null,
                    role = Role.Button,
                    onClickLabel = deleteLabel,
                    onClick = onDelete,
                )
                .padding(horizontal = ModuleDeskClockBarSpec.DeletePillHorizontalPadding, vertical = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(
                modifier = Modifier.graphicsLayer { alpha = contentAlpha },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(
                    if (coui) 2.dp else ModuleDeskClockBarSpec.LabelSpacing,
                    Alignment.CenterVertically,
                ),
            ) {
                if (coui) {
                    CouiIcon(
                        imageVector = CouiIcons.Outlined.Delete,
                        contentDescription = null,
                        tint = CouiTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                    CouiText(
                        text = deleteLabel,
                        kind = CouiTextKind.GroupTitle,
                        color = CouiTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                } else {
                    MiuixDeleteContent(deleteLabel)
                }
            }
        }
    }
}

@Composable
private fun selectionDeleteGlass(backdrop: Backdrop?, dark: Boolean): Modifier {
    val resolvedBackdrop = backdrop ?: LocalModuleSelectionBarBackdrop.current
    val blurred = LocalModuleThemeConfig.current.active.blurEnabled && isRuntimeShaderSupported()
    val shape = remember { GlassShape(CornerSize(50), CornerSize(50), CornerSize(50), CornerSize(50)) }
    return Modifier.glassPanel(
        backdrop = if (blurred) resolvedBackdrop else null,
        shape = shape,
        style = GlassDefaults.style(dark),
        material = GlassNavigationBarDefaults.material(),
        stroke = GlassNavigationBarDefaults.stroke(),
        shadow = GlassShadows.Float,
        shading = false,
        fallback = Modifier.clip(shape).background(MiuixTheme.colorScheme.surfaceContainer),
    )
}

@Composable
private fun MiuixDeleteContent(deleteLabel: String) {
    val contentColor = MiuixTheme.colorScheme.onBackground
    val labelSize = ModuleDeskClockBarSpec.labelSizeFor(LocalDensity.current)
    val baseLabelStyle = MiuixTheme.textStyles.footnote2
    val labelTextStyle = remember(baseLabelStyle, labelSize) {
        baseLabelStyle.copy(
            fontSize = labelSize,
            fontWeight = FontWeight.Medium,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
    }
    Icon(
        painter = rememberSymbolPainter(
            symbol = ModuleActionIcon.Delete.symbol,
            weight = ModuleActionIcon.Delete.opticalSpec.weight,
            defaultSize = ModuleDeskClockBarSpec.IconSize,
        ),
        contentDescription = null,
        tint = contentColor,
        modifier = Modifier.size(ModuleDeskClockBarSpec.IconSize),
    )
    Text(
        text = deleteLabel,
        style = labelTextStyle,
        color = contentColor,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

/**
 * Exact Compose counterpart to DeskClock's `AlarmAdapter$AlarmViewHolder` + `EditableViewHolder`:
 * keeps the card's left text column completely stationary while cross-fading the trailing element
 * (`alpha: 1 -> 0`) with the selection checkbox (`alpha: 0 -> 1`, `scale: 0.8 -> 1.0`) in the
 * exact same trailing slot.
 */
@Composable
internal fun ModuleSelectionTrailingSlot(
    selecting: Boolean,
    progress: () -> Float,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    checkboxModifier: Modifier = Modifier,
    normalContent: @Composable () -> Unit,
) {
    Box(contentAlignment = Alignment.CenterEnd) {
        Box(
            modifier = Modifier
                .then(if (selecting) Modifier.clearAndSetSemantics {} else Modifier)
                .graphicsLayer {
                    val p = progress().coerceIn(0f, 1f)
                    alpha = (1f - p).coerceIn(0f, 1f)
                },
            contentAlignment = Alignment.CenterEnd,
        ) {
            normalContent()
        }
        Box(
            modifier = checkboxModifier
                .then(if (selecting) Modifier else Modifier.clearAndSetSemantics {})
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    val p = progress().coerceIn(0f, 1f)
                    layout(placeable.width, placeable.height) {
                        if (selecting || p > 0.001f) {
                            placeable.placeRelative(0, 0)
                        }
                    }
                }
                .graphicsLayer {
                    val p = progress().coerceIn(0f, 1f)
                    val s = ModuleSelectionMotion.CHECKBOX_HIDDEN_SCALE +
                        (1f - ModuleSelectionMotion.CHECKBOX_HIDDEN_SCALE) * p
                    alpha = p
                    scaleX = s
                    scaleY = s
                },
            contentAlignment = Alignment.CenterEnd,
        ) {
            ModuleCheckbox(
                checked = checked,
                onCheckedChange = if (selecting) onCheckedChange else null,
                enabled = enabled,
            )
        }
    }
}

/**
 * Trailing selection checkbox for cards without a replaceable trailing control (e.g., diagnostics
 * cards). Smoothly expands width and scales `0.8 -> 1.0` + fades `0 -> 1` on DeskClock's
 * `folmeSpring(0.82f, 0.3f)` curve driven by [progress].
 */
@Composable
internal fun ModuleSelectionCheckbox(
    visible: Boolean,
    checked: Boolean,
    enabled: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    progress: (() -> Float)? = null,
    leadingSpacingDp: Float = 10f,
) {
    val fallbackProgress = if (progress == null) {
        rememberSelectionModeProgress(selecting = visible)
    } else {
        null
    }
    val readProgress: () -> Float = progress ?: { fallbackProgress?.value ?: if (visible) 1f else 0f }

    Box(
        modifier = modifier
            .then(if (visible) Modifier else Modifier.clearAndSetSemantics {})
            .layout { measurable, constraints ->
                val p = readProgress().coerceIn(0f, 1f)
                if (!visible && p <= 0.001f) {
                    layout(0, 0) {}
                } else {
                    val placeable = measurable.measure(constraints)
                    val animatedWidth = (placeable.width * p).fastRoundToInt().coerceAtLeast(0)
                    layout(animatedWidth, placeable.height) {
                        placeable.placeRelative(animatedWidth - placeable.width, 0)
                    }
                }
            }
            .graphicsLayer {
                val p = readProgress().coerceIn(0f, 1f)
                val s = ModuleSelectionMotion.CHECKBOX_HIDDEN_SCALE +
                    (1f - ModuleSelectionMotion.CHECKBOX_HIDDEN_SCALE) * p
                alpha = p
                scaleX = s
                scaleY = s
            },
        contentAlignment = Alignment.CenterEnd,
    ) {
        Box(modifier = Modifier.padding(start = leadingSpacingDp.dp)) {
            ModuleCheckbox(
                checked = checked,
                onCheckedChange = if (visible) onCheckedChange else null,
                enabled = enabled,
            )
        }
    }
}

/**
 * Top-bar action/navigation swap synced to DeskClock `ActionBarContextView` alpha springs
 * (`stiffness = 322.27f` in, `986.96f` out, `dampingRatio = 0.9f`).
 */
@Composable
internal fun ModuleSelectionActionSwap(
    selecting: Boolean,
    label: String,
    content: @Composable (selecting: Boolean) -> Unit,
) {
    AnimatedContent(
        targetState = selecting,
        transitionSpec = {
            (fadeIn(ModuleSelectionMotion.topBarShowAlphaSpec()) +
                scaleIn(initialScale = 0.9f, animationSpec = ModuleSelectionMotion.topBarShowAlphaSpec())) togetherWith
                (fadeOut(ModuleSelectionMotion.topBarHideAlphaSpec()) +
                    scaleOut(targetScale = 0.9f, animationSpec = ModuleSelectionMotion.topBarHideAlphaSpec()))
        },
        label = label,
    ) { active ->
        content(active)
    }
}

@Composable
internal fun moduleSelectionRowColor(): Color {
    val coui = isModuleCouiStyle()
    val background = moduleCardColor()
    val dark = if (coui) CouiTheme.isDark else MiuixTheme.colorScheme.surface.luminance() < 0.5f
    if (dark) return background
    val foreground = if (coui) CouiTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurface
    return foreground.copy(alpha = 0.08f).compositeOver(background)
}

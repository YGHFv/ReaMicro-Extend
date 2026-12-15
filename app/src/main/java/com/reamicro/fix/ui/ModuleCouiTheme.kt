package com.reamicro.fix.ui

import android.os.Build
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiColorScheme
import com.itos.coui.theme.CouiPresets
import com.itos.coui.theme.CouiTheme
import com.materialkolor.hct.Hct
import com.materialkolor.palettes.TonalPalette
import top.yukonga.miuix.kmp.theme.MiuixTheme
import kotlin.math.exp

internal fun isCouiUiSupported(): Boolean = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

internal val ModuleThemeConfig.useCouiStyle: Boolean
    get() = isCoui && isCouiUiSupported()

@Composable
internal fun isModuleCouiStyle(): Boolean = LocalModuleThemeConfig.current.useCouiStyle

internal val LocalModuleToolbarUsesCoui = staticCompositionLocalOf<Boolean?> { null }

@Composable
internal fun isModuleCouiToolbarStyle(): Boolean =
    LocalModuleToolbarUsesCoui.current ?: isModuleCouiStyle()

@Immutable
internal data class ModuleCouiPalette(
    val colorScheme: CouiColorScheme,
    val materialTint: Color,
)

internal fun enhanceCouiHctColor(seed: Color, tone: Double? = null): Color {
    if (!seed.isSpecified) return seed
    val hct = Hct.fromInt(seed.toArgb())
    val grayscale = seed.red == seed.green && seed.green == seed.blue
    val chroma = if (grayscale) 0.0 else 80.0 * (1.0 - exp(-3.0 * hct.chroma / 80.0))
    return Color(Hct.from(hct.hue, chroma, tone ?: hct.tone).toInt())
}

@Composable
internal fun rememberModuleCouiPalette(
    config: ModuleThemeConfig,
    dark: Boolean,
): ModuleCouiPalette {
    if (!config.useCouiStyle || !config.dynamicColors) {
        val preset = if (dark) CouiPresets.Dark else CouiPresets.Light
        return remember(dark) { ModuleCouiPalette(preset, Color.Transparent) }
    }
    val miuix = MiuixTheme.colorScheme
    val useHct = config.coui.hctDynamicColors
    // COUI-Kit DemoTheme uses surfaceContainer for the page and surfaceBright for its cards.
    val page: Color
    val card: Color
    val title: Color
    val summary: Color
    val divider: Color
    if (!config.customPalette && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        page = colorResource(if (dark) android.R.color.system_surface_container_dark else android.R.color.system_surface_container_light)
        card = colorResource(if (dark) android.R.color.system_surface_bright_dark else android.R.color.system_surface_bright_light)
        title = colorResource(if (dark) android.R.color.system_on_surface_dark else android.R.color.system_on_surface_light)
        summary = colorResource(if (dark) android.R.color.system_on_surface_variant_dark else android.R.color.system_on_surface_variant_light)
        divider = colorResource(if (dark) android.R.color.system_outline_variant_dark else android.R.color.system_outline_variant_light)
    } else {
        val neutral = remember(miuix.disabledOnPrimary) { TonalPalette.fromInt(miuix.disabledOnPrimary.toArgb()) }
        val variant = remember(miuix.outline) { TonalPalette.fromInt(miuix.outline.toArgb()) }
        page = Color(neutral.tone(if (dark) 12 else 94))
        card = Color(neutral.tone(if (dark) 24 else 98))
        title = Color(neutral.tone(if (dark) 90 else 10))
        summary = Color(variant.tone(if (dark) 80 else 30))
        divider = Color(variant.tone(if (dark) 30 else 80))
    }
    return remember(
        dark,
        useHct,
        miuix.primary,
        title,
        page,
        card,
        summary,
        divider,
    ) {
        val primary = miuix.primary
        val accent = if (useHct) enhanceCouiHctColor(primary) else primary
        val controlAccent = if (useHct) {
            enhanceCouiHctColor(primary, tone = if (dark) 49.0 else 45.0)
        } else {
            Color.Unspecified
        }
        val checkboxAccent = if (useHct) controlAccent else primary
        val scheme = CouiColorScheme(
            accent = accent,
            onAccent = Color.White,
            surface = page,
            container = card,
            onSurface = title,
            onSurfaceVariant = summary,
            outlineVariant = divider,
            accentOnSurface = accent,
            menuSurface = page,
            checkboxAccent = checkboxAccent,
            background = page,
            card = card,
            controlAccentOverride = controlAccent,
        )
        ModuleCouiPalette(colorScheme = scheme, materialTint = page)
    }
}

@Composable
internal fun modulePageBackgroundColor(): Color =
    if (isModuleCouiStyle()) CouiTheme.colorScheme.background else MiuixTheme.colorScheme.surface

@Composable
internal fun moduleCardContainerColor(): Color =
    if (isModuleCouiStyle()) CouiTheme.colorScheme.card else MiuixTheme.colorScheme.surfaceContainer

@Composable
internal fun moduleCardColor(): Color = moduleCardContainerColor()

@Composable
internal fun moduleSecondaryContainerColor(): Color =
    if (isModuleCouiStyle()) {
        CouiTheme.colorScheme.onSurface.copy(alpha = if (CouiTheme.isDark) 0.08f else 0.05f)
    } else {
        MiuixTheme.colorScheme.secondaryContainer
    }

@Composable
internal fun moduleAccentColor(): Color =
    if (isModuleCouiStyle()) CouiTheme.colorScheme.accent else MiuixTheme.colorScheme.primary

@Composable
internal fun moduleOnSurfaceColor(): Color =
    if (isModuleCouiStyle()) CouiTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onSurface

@Composable
internal fun moduleSecondaryTextColor(): Color =
    if (isModuleCouiStyle()) CouiTheme.colorScheme.onSurfaceVariant else MiuixTheme.colorScheme.onSurfaceVariantSummary

@Composable
internal fun moduleDisabledTextColor(): Color =
    if (isModuleCouiStyle()) CouiPageDefaults.themeColors().disabled else MiuixTheme.colorScheme.disabledOnSecondaryVariant

@Composable
internal fun moduleDangerColor(): Color =
    if (isModuleCouiStyle()) CouiDialogDefaults.colors(CouiTheme.isDark).destructive else MiuixTheme.colorScheme.error

@Composable
internal fun moduleDividerColor(): Color =
    if (isModuleCouiStyle()) CouiTheme.colorScheme.outlineVariant else MiuixTheme.colorScheme.outline.copy(alpha = 0.5f)

/**
 * Horizontal inset for loose text (summaries, day labels, footnotes) so it lines up with the
 * content inside a preference card: card margin + row padding on both styles.
 */
@Composable
internal fun moduleGroupTextHorizontalPadding(): Dp =
    if (isModuleCouiStyle()) CouiPageDefaults.horizontalMargin + CouiPageDefaults.rowPadding else 28.dp

/** Bottom gap between standalone cards: identical to COUI group spacing under COUI. */
@Composable
internal fun moduleCardBottomSpacing(): Dp =
    if (isModuleCouiStyle()) CouiPageDefaults.groupSpacing else 12.dp

/** Primary label style for dialog fields and slider headers. */
@Composable
internal fun moduleTitleTextStyle(): TextStyle =
    if (isModuleCouiStyle()) rememberCouiTextStyle(CouiTextKind.ItemTitle) else MiuixTheme.textStyles.main

/** Running body text inside dialogs and cards. */
@Composable
internal fun moduleBodyTextStyle(): TextStyle =
    if (isModuleCouiStyle()) rememberCouiTextStyle(CouiTextKind.ItemSummary) else MiuixTheme.textStyles.body2

@Composable
internal fun moduleFieldHintTextStyle(): TextStyle =
    if (isModuleCouiStyle()) rememberCouiTextStyle(CouiTextKind.ItemSummary) else MiuixTheme.textStyles.footnote1

@Composable
internal fun moduleFieldValueTextStyle(): TextStyle =
    if (isModuleCouiStyle()) rememberCouiTextStyle(CouiTextKind.ItemValue) else MiuixTheme.textStyles.footnote1

/** Smallest supporting text: hints, captions and footers. */
@Composable
internal fun moduleFootnoteTextStyle(): TextStyle =
    if (isModuleCouiStyle()) rememberCouiTextStyle(CouiTextKind.GroupFooter) else MiuixTheme.textStyles.footnote1

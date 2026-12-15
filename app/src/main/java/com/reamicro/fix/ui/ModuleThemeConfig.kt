package com.reamicro.fix.ui

import androidx.compose.runtime.Immutable
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.utils.PagerInterceptionMode
import top.yukonga.miuix.kmp.basic.NavigationBarDisplayMode

internal enum class ModuleUiStyle { Miuix, Coui }
internal enum class CouiTopBarStyle { Large, Compact }
internal enum class CouiBlurBackend { Compose, Coui }
internal enum class CouiTransitionStyle { Aosp, ChatGpt }

internal enum class ModuleTopBarBlur { Gaussian, Progressive }

/** Mirrors the upstream example's `topAppBarStyle` (0 = Original, 1 = Glass). */
internal enum class ModuleTopBarStyle { Original, Glass }
internal enum class ModuleBottomBarStyle { OS4Glass, Original, Off }
internal enum class ModuleBottomBarPosition { Center, Start, End }
internal enum class ModuleTransitionStyle { Miuix, Aosp, Expansion }

internal enum class ModuleKeyColor(val argb: Int?) {
    System(null),
    Blue(0xFF3482FF.toInt()),
    Green(0xFF36D167.toInt()),
    Purple(0xFF7C4DFF.toInt()),
    Yellow(0xFFFFB21D.toInt()),
    Orange(0xFFFF5722.toInt()),
    Pink(0xFFE91E63.toInt()),
    Teal(0xFF00BCD4.toInt()),
}

internal enum class ModuleNightMode { System, Light, Dark }

@Immutable
internal data class CouiStyleSettings(
    val topBarStyle: CouiTopBarStyle = CouiTopBarStyle.Large,
    val topBarBlur: Boolean = true,
    val blurBackend: CouiBlurBackend = CouiBlurBackend.Compose,
    val contourGlow: Boolean = true,
    val dialogMaterial: Boolean = true,
    val showNavigation: Boolean = true,
    val pageUserScroll: Boolean = true,
    val hctDynamicColors: Boolean = true,
    val densityPercent: Int = 100,
    val transitionStyle: CouiTransitionStyle = CouiTransitionStyle.ChatGpt,
    val cornerClip: Boolean = true,
    val dimBehind: Boolean = true,
    val blockInputDuringTransition: Boolean = false,
)

@Immutable
internal data class ModuleStyleSettings(
    val squircleEnabled: Boolean = true,
    val scrollEndHaptic: Boolean = true,
    val pageUserScroll: Boolean = true,
    val densityPercent: Int = 100,
    val transitionStyle: ModuleTransitionStyle = ModuleTransitionStyle.Miuix,
    val cornerClip: Boolean = true,
    val dimBehind: Boolean = true,
    val blockInputDuringTransition: Boolean = false,
    val blurEnabled: Boolean = true,
    val topBarStyle: ModuleTopBarStyle = ModuleTopBarStyle.Glass,
    val showNavigation: Boolean = true,
    val bottomBarStyle: ModuleBottomBarStyle = ModuleBottomBarStyle.OS4Glass,
    val bottomBarPosition: ModuleBottomBarPosition = ModuleBottomBarPosition.Center,
    val navigationMode: NavigationBarDisplayMode = NavigationBarDisplayMode.IconAndText,
    val topBarBlur: ModuleTopBarBlur = ModuleTopBarBlur.Progressive,
    val pagerMode: PagerInterceptionMode = PagerInterceptionMode.CrossAxis,
)

@Immutable
internal data class ModuleThemeConfig(
    val uiStyle: ModuleUiStyle = ModuleUiStyle.Miuix,
    val colorMode: ColorSchemeMode = ColorSchemeMode.System,
    val keyColor: ModuleKeyColor = ModuleKeyColor.System,
    val paletteStyle: ThemePaletteStyle = ThemePaletteStyle.TonalSpot,
    val colorSpec: ThemeColorSpec = ThemeColorSpec.Spec2021,
    val os4: ModuleStyleSettings = ModuleStyleSettings(),
    val coui: CouiStyleSettings = CouiStyleSettings(),
) {
    val active: ModuleStyleSettings get() = os4
    val isCoui: Boolean get() = uiStyle == ModuleUiStyle.Coui

    val effectiveDensityPercent: Int get() = if (isCoui) coui.densityPercent else os4.densityPercent
    val effectiveShowNavigation: Boolean get() = if (isCoui) coui.showNavigation else os4.showNavigation
    val effectivePageUserScroll: Boolean get() = if (isCoui) coui.pageUserScroll else os4.pageUserScroll
    val effectiveCornerClip: Boolean get() = if (isCoui) coui.cornerClip else os4.cornerClip
    val effectiveDimBehind: Boolean get() = if (isCoui) coui.dimBehind else os4.dimBehind
    val effectiveBlockInputDuringTransition: Boolean
        get() = if (isCoui) coui.blockInputDuringTransition else os4.blockInputDuringTransition

    /** Top bar, its back button and its action menus follow one style, as upstream does. */
    val glassTopBar: Boolean get() = active.topBarStyle == ModuleTopBarStyle.Glass

    val dynamicColors: Boolean get() = colorMode in listOf(
        ColorSchemeMode.MonetSystem, ColorSchemeMode.MonetLight, ColorSchemeMode.MonetDark,
    )
    val customPalette: Boolean get() = dynamicColors && keyColor != ModuleKeyColor.System

    // These are the exact supported styles in upstream colorsFromSeed().
    val selectableColorSpec: Boolean get() = paletteStyle in listOf(
        ThemePaletteStyle.TonalSpot, ThemePaletteStyle.Neutral,
        ThemePaletteStyle.Vibrant, ThemePaletteStyle.Expressive,
    )
    val effectiveColorSpecYear: Int get() = when {
        paletteStyle == ThemePaletteStyle.Cmf -> 2026
        selectableColorSpec && colorSpec == ThemeColorSpec.Spec2025 -> 2025
        else -> 2021
    }

    val nightMode: ModuleNightMode get() = when (colorMode) {
        ColorSchemeMode.Light, ColorSchemeMode.MonetLight -> ModuleNightMode.Light
        ColorSchemeMode.Dark, ColorSchemeMode.MonetDark -> ModuleNightMode.Dark
        else -> ModuleNightMode.System
    }

    fun isDark(systemDark: Boolean): Boolean = when (nightMode) {
        ModuleNightMode.Light -> false
        ModuleNightMode.Dark -> true
        ModuleNightMode.System -> systemDark
    }

    fun withActive(settings: ModuleStyleSettings): ModuleThemeConfig =
        copy(os4 = settings)

    fun withCoui(settings: CouiStyleSettings): ModuleThemeConfig =
        copy(coui = settings)

    /** Bars, popups and the About logo sample a backdrop only when blur and runtime shaders are available. */
    fun needsPageBackdrop(shaderSupported: Boolean): Boolean {
        return !isCoui && shaderSupported && active.blurEnabled
    }
}

/** Persistence is kept independent from Android so theme defaults can be tested. */
internal object ModuleThemeValues {
    const val UI_STYLE = "themeUiStyle"
    const val COLOR_MODE = "themeMode"
    const val KEY_COLOR = "themeKeyColor"
    const val PALETTE = "themePaletteStyle"
    const val COLOR_SPEC = "themeColorSpec"
    const val BOTTOM_BAR_STYLE = "themeOS4.bottomBarStyle"
    const val TOP_BAR_STYLE = "themeOS4.topBarStyle"
    const val TOP_BAR_BLUR = "themeOS4.topBarBlur"
    const val LEGACY_PROGRESSIVE_BLUR = "themeOS4.progressiveBlur"
    const val LEGACY_FLOATING_NAVIGATION = "themeOS4.floatingNavigation"
    const val LEGACY_LIQUID_STYLE = "IosLiquid"
    /** Former global "Miuix Glass" switch; only its top bar meaning survives. */
    const val LEGACY_GLASS = "themeOS4.glass"

    private fun styleKey(option: String): String = "themeOS4.$option"
    private fun couiKey(option: String): String = "themeCoui.$option"

    fun read(values: Map<String, *>): ModuleThemeConfig {
        fun bool(key: String, default: Boolean): Boolean = values[key] as? Boolean ?: default
        fun number(key: String, default: Int): Int = (values[key] as? Number)?.toInt() ?: default
        val defaults = ModuleStyleSettings()
        fun flag(option: String, default: Boolean) = bool(styleKey(option), default)
        fun index(option: String, default: Int) = number(styleKey(option), default)
        val topBarBlur = ModuleTopBarBlur.entries.firstOrNull {
            it.name == values[TOP_BAR_BLUR]
        } ?: (values[LEGACY_PROGRESSIVE_BLUR] as? Boolean)?.let {
            if (it) ModuleTopBarBlur.Progressive else ModuleTopBarBlur.Gaussian
        }
        val savedBarStyle = values[BOTTOM_BAR_STYLE]
        val pageUserScroll = flag("pageUserScroll", defaults.pageUserScroll)
        val bottomBarStyle = ModuleBottomBarStyle.entries.firstOrNull { it.name == savedBarStyle }
            ?: if (savedBarStyle == LEGACY_LIQUID_STYLE || values[LEGACY_FLOATING_NAVIGATION] == true) {
                ModuleBottomBarStyle.Original
            } else defaults.bottomBarStyle
        val topBarStyle = ModuleTopBarStyle.entries.firstOrNull { it.name == values[TOP_BAR_STYLE] }
            ?: (values[LEGACY_GLASS] as? Boolean)?.let {
                if (it) ModuleTopBarStyle.Glass else ModuleTopBarStyle.Original
            } ?: defaults.topBarStyle
        val os4 = defaults.copy(
            squircleEnabled = flag("squircle", defaults.squircleEnabled),
            scrollEndHaptic = flag("scrollEndHaptic", defaults.scrollEndHaptic),
            pageUserScroll = pageUserScroll,
            densityPercent = index("densityPercent", defaults.densityPercent).coerceIn(80, 110),
            transitionStyle = ModuleTransitionStyle.entries.firstOrNull {
                it.name == values[styleKey("transitionStyle")]
            } ?: defaults.transitionStyle,
            cornerClip = flag("cornerClip", defaults.cornerClip),
            dimBehind = flag("dimBehind", defaults.dimBehind),
            blockInputDuringTransition = flag("blockInputDuringTransition", defaults.blockInputDuringTransition),
            blurEnabled = flag("blur", defaults.blurEnabled),
            topBarStyle = topBarStyle,
            showNavigation = !pageUserScroll || flag("navigation", defaults.showNavigation),
            bottomBarStyle = bottomBarStyle,
            bottomBarPosition = ModuleBottomBarPosition.entries.firstOrNull {
                it.name == values[styleKey("bottomBarPosition")]
            } ?: defaults.bottomBarPosition,
            navigationMode = NavigationBarDisplayMode.entries.getOrNull(index("navMode", defaults.navigationMode.ordinal))
                ?: defaults.navigationMode,
            topBarBlur = topBarBlur ?: defaults.topBarBlur,
            pagerMode = PagerInterceptionMode.entries.getOrNull(index("pagerMode", defaults.pagerMode.ordinal))
                ?: defaults.pagerMode,
        )
        val couiDefaults = CouiStyleSettings()
        val couiPageUserScroll = bool(couiKey("pageUserScroll"), couiDefaults.pageUserScroll)
        val coui = couiDefaults.copy(
            topBarStyle = CouiTopBarStyle.entries.firstOrNull {
                it.name == values[couiKey("topBarStyle")]
            } ?: couiDefaults.topBarStyle,
            topBarBlur = bool(couiKey("topBarBlur"), couiDefaults.topBarBlur),
            blurBackend = CouiBlurBackend.entries.firstOrNull {
                it.name == values[couiKey("blurBackend")]
            } ?: couiDefaults.blurBackend,
            contourGlow = bool(couiKey("contourGlow"), couiDefaults.contourGlow),
            dialogMaterial = bool(couiKey("dialogMaterial"), couiDefaults.dialogMaterial),
            showNavigation = !couiPageUserScroll || bool(couiKey("navigation"), couiDefaults.showNavigation),
            pageUserScroll = couiPageUserScroll,
            hctDynamicColors = bool(couiKey("hctDynamicColors"), couiDefaults.hctDynamicColors),
            densityPercent = number(couiKey("densityPercent"), couiDefaults.densityPercent).coerceIn(80, 110),
            transitionStyle = CouiTransitionStyle.entries.firstOrNull {
                it.name == values[couiKey("transitionStyle")]
            } ?: couiDefaults.transitionStyle,
            cornerClip = bool(couiKey("cornerClip"), couiDefaults.cornerClip),
            dimBehind = bool(couiKey("dimBehind"), couiDefaults.dimBehind),
            blockInputDuringTransition = bool(couiKey("blockInputDuringTransition"), couiDefaults.blockInputDuringTransition),
        )
        val uiStyle = ModuleUiStyle.entries.firstOrNull { it.name == values[UI_STYLE] } ?: ModuleUiStyle.Miuix
        return ModuleThemeConfig(
            uiStyle = uiStyle,
            colorMode = ColorSchemeMode.entries.getOrNull(number(COLOR_MODE, 0)) ?: ColorSchemeMode.System,
            keyColor = ModuleKeyColor.entries.getOrNull(number(KEY_COLOR, 0)) ?: ModuleKeyColor.System,
            paletteStyle = ThemePaletteStyle.entries.firstOrNull { it.name == values[PALETTE] } ?: ThemePaletteStyle.TonalSpot,
            colorSpec = ThemeColorSpec.entries.firstOrNull { it.name == values[COLOR_SPEC] } ?: ThemeColorSpec.Spec2021,
            os4 = os4,
            coui = coui,
        )
    }

    fun write(config: ModuleThemeConfig): Map<String, Any> = buildMap {
        put(UI_STYLE, config.uiStyle.name)
        put(COLOR_MODE, config.colorMode.ordinal)
        put(KEY_COLOR, config.keyColor.ordinal)
        put(PALETTE, config.paletteStyle.name)
        put(COLOR_SPEC, config.colorSpec.name)
        val settings = config.os4
        fun option(name: String, value: Any) = put(styleKey(name), value)
        option("squircle", settings.squircleEnabled)
        option("scrollEndHaptic", settings.scrollEndHaptic)
        option("pageUserScroll", settings.pageUserScroll)
        option("densityPercent", settings.densityPercent.coerceIn(80, 110))
        option("transitionStyle", settings.transitionStyle.name)
        option("cornerClip", settings.cornerClip)
        option("dimBehind", settings.dimBehind)
        option("blockInputDuringTransition", settings.blockInputDuringTransition)
        option("blur", settings.blurEnabled)
        put(TOP_BAR_STYLE, settings.topBarStyle.name)
        option("navigation", settings.showNavigation)
        put(BOTTOM_BAR_STYLE, settings.bottomBarStyle.name)
        option("bottomBarPosition", settings.bottomBarPosition.name)
        option("navMode", settings.navigationMode.ordinal)
        put(TOP_BAR_BLUR, settings.topBarBlur.name)
        option("pagerMode", settings.pagerMode.ordinal)
        val coui = config.coui
        fun couiOption(name: String, value: Any) = put(couiKey(name), value)
        couiOption("topBarStyle", coui.topBarStyle.name)
        couiOption("topBarBlur", coui.topBarBlur)
        couiOption("blurBackend", coui.blurBackend.name)
        couiOption("contourGlow", coui.contourGlow)
        couiOption("dialogMaterial", coui.dialogMaterial)
        couiOption("navigation", coui.showNavigation)
        couiOption("pageUserScroll", coui.pageUserScroll)
        couiOption("hctDynamicColors", coui.hctDynamicColors)
        couiOption("densityPercent", coui.densityPercent.coerceIn(80, 110))
        couiOption("transitionStyle", coui.transitionStyle.name)
        couiOption("cornerClip", coui.cornerClip)
        couiOption("dimBehind", coui.dimBehind)
        couiOption("blockInputDuringTransition", coui.blockInputDuringTransition)
    }
}

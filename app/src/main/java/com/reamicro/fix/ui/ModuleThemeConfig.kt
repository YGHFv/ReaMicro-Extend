package com.reamicro.fix.ui

import androidx.compose.runtime.Immutable
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle
import top.yukonga.miuix.kmp.utils.PagerInterceptionMode
import top.yukonga.miuix.kmp.basic.NavigationBarDisplayMode

internal enum class ModuleTopBarBlur { Gaussian, Progressive }
internal enum class ModuleBottomBarStyle { OS4Glass, IosLiquid, Off }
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
    val glassEnabled: Boolean = true,
    val showNavigation: Boolean = true,
    val bottomBarStyle: ModuleBottomBarStyle = ModuleBottomBarStyle.OS4Glass,
    val navigationMode: NavigationBarDisplayMode = NavigationBarDisplayMode.IconAndText,
    val topBarBlur: ModuleTopBarBlur = ModuleTopBarBlur.Progressive,
    val pagerMode: PagerInterceptionMode = PagerInterceptionMode.CrossAxis,
)

@Immutable
internal data class ModuleThemeConfig(
    val colorMode: ColorSchemeMode = ColorSchemeMode.System,
    val keyColor: ModuleKeyColor = ModuleKeyColor.System,
    val paletteStyle: ThemePaletteStyle = ThemePaletteStyle.TonalSpot,
    val colorSpec: ThemeColorSpec = ThemeColorSpec.Spec2021,
    val os4: ModuleStyleSettings = ModuleStyleSettings(),
) {
    val active: ModuleStyleSettings get() = os4
    val glassComponents: Boolean get() = active.glassEnabled

    fun needsSceneBackdrop(shaderSupported: Boolean): Boolean =
        shaderSupported && glassComponents && active.blurEnabled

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

    fun needsPageBackdrop(shaderSupported: Boolean): Boolean {
        if (!shaderSupported) return false
        val settings = active
        val topSamples = settings.blurEnabled
        val bottomSamples = settings.showNavigation && settings.blurEnabled &&
            (settings.bottomBarStyle == ModuleBottomBarStyle.Off || settings.glassEnabled)
        return topSamples || bottomSamples || needsSceneBackdrop(shaderSupported)
    }
}

/** Persistence is kept independent from Android so theme defaults can be tested. */
internal object ModuleThemeValues {
    const val COLOR_MODE = "themeMode"
    const val KEY_COLOR = "themeKeyColor"
    const val PALETTE = "themePaletteStyle"
    const val COLOR_SPEC = "themeColorSpec"

    private fun styleKey(option: String): String = "themeOS4.$option"

    fun read(values: Map<String, *>): ModuleThemeConfig {
        fun bool(key: String, default: Boolean): Boolean = values[key] as? Boolean ?: default
        fun number(key: String, default: Int): Int = (values[key] as? Number)?.toInt() ?: default
        val defaults = ModuleStyleSettings()
        fun flag(option: String, default: Boolean) = bool(styleKey(option), default)
        fun index(option: String, default: Int) = number(styleKey(option), default)
        val topBarBlur = ModuleTopBarBlur.entries.firstOrNull {
            it.name == values[styleKey("topBarBlur")]
        } ?: (values[styleKey("progressiveBlur")] as? Boolean)?.let {
            if (it) ModuleTopBarBlur.Progressive else ModuleTopBarBlur.Gaussian
        }
        val bottomBarStyle = ModuleBottomBarStyle.entries.firstOrNull {
            it.name == values[styleKey("bottomBarStyle")]
        } ?: (values[styleKey("floatingNavigation")] as? Boolean)?.let {
            if (it) ModuleBottomBarStyle.IosLiquid else ModuleBottomBarStyle.OS4Glass
        }
        val os4 = defaults.copy(
            squircleEnabled = flag("squircle", defaults.squircleEnabled),
            scrollEndHaptic = flag("scrollEndHaptic", defaults.scrollEndHaptic),
            pageUserScroll = flag("pageUserScroll", defaults.pageUserScroll),
            densityPercent = index("densityPercent", defaults.densityPercent).coerceIn(80, 110),
            transitionStyle = ModuleTransitionStyle.entries.firstOrNull {
                it.name == values[styleKey("transitionStyle")]
            } ?: defaults.transitionStyle,
            cornerClip = flag("cornerClip", defaults.cornerClip),
            dimBehind = flag("dimBehind", defaults.dimBehind),
            blockInputDuringTransition = flag("blockInputDuringTransition", defaults.blockInputDuringTransition),
            blurEnabled = flag("blur", defaults.blurEnabled),
            glassEnabled = flag("glass", defaults.glassEnabled),
            showNavigation = flag("navigation", defaults.showNavigation),
            bottomBarStyle = bottomBarStyle ?: defaults.bottomBarStyle,
            navigationMode = NavigationBarDisplayMode.entries.getOrNull(index("navMode", defaults.navigationMode.ordinal))
                ?: defaults.navigationMode,
            topBarBlur = topBarBlur ?: defaults.topBarBlur,
            pagerMode = PagerInterceptionMode.entries.getOrNull(index("pagerMode", defaults.pagerMode.ordinal))
                ?: defaults.pagerMode,
        )
        return ModuleThemeConfig(
            colorMode = ColorSchemeMode.entries.getOrNull(number(COLOR_MODE, 0)) ?: ColorSchemeMode.System,
            keyColor = ModuleKeyColor.entries.getOrNull(number(KEY_COLOR, 0)) ?: ModuleKeyColor.System,
            paletteStyle = ThemePaletteStyle.entries.firstOrNull { it.name == values[PALETTE] } ?: ThemePaletteStyle.TonalSpot,
            colorSpec = ThemeColorSpec.entries.firstOrNull { it.name == values[COLOR_SPEC] } ?: ThemeColorSpec.Spec2021,
            os4 = os4,
        )
    }

    fun write(config: ModuleThemeConfig): Map<String, Any> = buildMap {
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
        option("glass", settings.glassEnabled)
        option("navigation", settings.showNavigation)
        option("bottomBarStyle", settings.bottomBarStyle.name)
        option("navMode", settings.navigationMode.ordinal)
        option("topBarBlur", settings.topBarBlur.name)
        option("pagerMode", settings.pagerMode.ordinal)
    }
}

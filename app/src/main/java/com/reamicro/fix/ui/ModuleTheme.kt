package com.reamicro.fix.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import com.itos.coui.effect.LocalCouiContourGlowEnabled
import com.itos.coui.theme.CouiTheme
import com.itos.coui.topappbar.ProvideCouiTopAppBarBlur
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.squircle.LocalSquircleEnabled
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.utils.overScrollVertical
import top.yukonga.miuix.kmp.utils.scrollEndHaptic

@Composable
internal fun ModuleAppTheme(config: ModuleThemeConfig, dark: Boolean, content: @Composable () -> Unit) {
    val platformDensity = LocalDensity.current
    val densityPercent = config.effectiveDensityPercent.coerceIn(80, 110)
    val appDensity = remember(platformDensity, densityPercent) {
        Density(platformDensity.density * densityPercent / 100f, platformDensity.fontScale)
    }
    val seed = config.keyColor.argb?.let { Color(it) }
    val controller = remember(config.colorMode, seed, config.paletteStyle, config.colorSpec, dark) {
        ThemeController(
            colorSchemeMode = config.colorMode,
            keyColor = seed,
            paletteStyle = config.paletteStyle,
            colorSpec = config.colorSpec,
            isDark = dark,
        )
    }
    CompositionLocalProvider(
        LocalSquircleEnabled provides config.active.squircleEnabled,
        LocalDensity provides appDensity,
        LocalModuleThemeConfig provides config,
        LocalCouiContourGlowEnabled provides config.coui.contourGlow,
    ) {
        MiuixTheme(controller = controller) {
            val couiPalette = rememberModuleCouiPalette(config, dark)
            CouiTheme(
                darkTheme = dark,
                colorScheme = couiPalette.colorScheme,
                materialTint = couiPalette.materialTint,
            ) {
                ProvideCouiTopAppBarBlur(
                    useComposeBlur = config.coui.blurBackend == CouiBlurBackend.Compose,
                    content = content,
                )
            }
        }
    }
}

@Composable
internal fun Modifier.modulePageScroll(
    scrollBehavior: ScrollBehavior? = null,
    connectNestedScroll: Boolean = true,
): Modifier {
    val onOffsetChanged: (Float) -> Unit = remember(scrollBehavior) {
        { offset -> scrollBehavior?.state?.overscrollOffset = offset }
    }
    val config = LocalModuleThemeConfig.current
    val haptic = !config.useCouiStyle && config.active.scrollEndHaptic
    return this
        .then(if (haptic) Modifier.scrollEndHaptic() else Modifier)
        .overScrollVertical(onOffsetChanged = onOffsetChanged)
        .then(
            if (scrollBehavior != null && connectNestedScroll) Modifier.nestedScroll(scrollBehavior.nestedScrollConnection)
            else Modifier,
        )
}

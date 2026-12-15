package com.reamicro.fix.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.itos.coui.dialog.CouiDialogDefaults
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.shape.CouiShape
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.reamicro.fix.R
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

@Composable
internal fun CouiThemeSettingsScreen(
    config: ModuleThemeConfig,
    bottomPadding: PaddingValues,
    onChange: (ModuleThemeConfig) -> Unit,
    predictiveBack: Boolean,
    swipeBack: Boolean,
    onPredictiveBackChange: (Boolean) -> Unit,
    onSwipeBackChange: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberLazyListState()
    val isDark = CouiTheme.isDark
    val isMonet = config.dynamicColors
    val isSystem = config.nightMode == ModuleNightMode.System
    val coui = config.coui
    val blurBackendSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
    val dialogMaterialSupported = CouiDialogDefaults.isMaterialSupported()

    fun updateMode(followSystem: Boolean, dark: Boolean, monet: Boolean) {
        val nextMode = when {
            followSystem && monet -> ColorSchemeMode.MonetSystem
            followSystem -> ColorSchemeMode.System
            monet && dark -> ColorSchemeMode.MonetDark
            monet -> ColorSchemeMode.MonetLight
            dark -> ColorSchemeMode.Dark
            else -> ColorSchemeMode.Light
        }
        onChange(config.copy(colorMode = nextMode))
    }

    fun updateCoui(next: CouiStyleSettings) = onChange(config.withCoui(next))

    ModulePageScaffold(
        title = stringResource(R.string.pref_theme_title),
        config = config,
        bottomPadding = bottomPadding,
        listState = listState,
        navigationIcon = { SubpageBackButton(onClick = onBack) },
    ) { listPadding, listModifier, overscrollEffect ->
        LazyColumn(
            state = listState,
            modifier = listModifier,
            overscrollEffect = overscrollEffect,
            contentPadding = listPadding,
        ) {
            item(key = "couiThemePreview") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = CouiPageDefaults.horizontalMargin, vertical = 12.dp)
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    CouiThemeModePreview(
                        title = stringResource(R.string.theme_light),
                        dark = false,
                        isSelected = !isDark,
                        onClick = { updateMode(followSystem = false, dark = false, monet = isMonet) },
                        modifier = Modifier.weight(1f),
                    )
                    CouiThemeModePreview(
                        title = stringResource(R.string.theme_dark),
                        dark = true,
                        isSelected = isDark,
                        onClick = { updateMode(followSystem = false, dark = true, monet = isMonet) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
            modulePreferenceGroup("couiFollowSystem") {
                row("followSystem") {
                    ModuleSwitchPreference(
                        title = stringResource(R.string.pref_theme_follow_system),
                        checked = isSystem,
                        onCheckedChange = { follow -> updateMode(followSystem = follow, dark = isDark, monet = isMonet) },
                    )
                }
            }
            item(key = "couiMonetTitle") {
                GroupTitle(stringResource(R.string.theme_dynamic_color))
            }
            couiThemeMonetPreferences(
                config = config,
                isMonet = isMonet,
                onToggleMonet = { updateMode(followSystem = isSystem, dark = isDark, monet = it) },
                onChange = onChange,
                onUpdateCoui = ::updateCoui,
            )
            item(key = "couiAppearanceTitle") {
                GroupTitle(stringResource(R.string.section_coui_appearance))
            }
            couiThemeAppearancePreferences(
                coui = coui,
                blurBackendSupported = blurBackendSupported,
                dialogMaterialSupported = dialogMaterialSupported,
                onUpdate = ::updateCoui,
            )
            item(key = "couiInteractionTitle") {
                GroupTitle(stringResource(R.string.section_display_interaction))
            }
            couiThemeInteractionPreferences(coui = coui, onUpdate = ::updateCoui)
            item(key = "couiNavigationTitle") {
                GroupTitle(stringResource(R.string.section_navigation_motion))
            }
            couiThemeNavigationPreferences(
                coui = coui,
                predictiveBack = predictiveBack,
                swipeBack = swipeBack,
                onUpdate = ::updateCoui,
                onPredictiveBackChange = onPredictiveBackChange,
                onSwipeBackChange = onSwipeBackChange,
            )
        }
    }
}

private fun LazyListScope.couiThemeMonetPreferences(
    config: ModuleThemeConfig,
    isMonet: Boolean,
    onToggleMonet: (Boolean) -> Unit,
    onChange: (ModuleThemeConfig) -> Unit,
    onUpdateCoui: (CouiStyleSettings) -> Unit,
) {
    modulePreferenceGroup("couiThemeMonet") {
        row("monet") {
            ModuleSwitchPreference(
                title = stringResource(R.string.pref_monet_dynamic_title),
                checked = isMonet,
                onCheckedChange = onToggleMonet,
            )
        }
        if (isMonet) {
            row("hct") {
                ModuleSwitchPreference(
                    title = stringResource(R.string.pref_coui_hct_title),
                    summary = stringResource(R.string.pref_coui_hct_summary),
                    checked = config.coui.hctDynamicColors,
                    onCheckedChange = { onUpdateCoui(config.coui.copy(hctDynamicColors = it)) },
                )
            }
            row("keyColor") {
                ModuleDropdownPreference(
                    title = stringResource(R.string.pref_key_color_title),
                    items = listOf(
                        stringResource(R.string.key_color_system),
                        stringResource(R.string.key_color_blue),
                        stringResource(R.string.key_color_green),
                        stringResource(R.string.key_color_purple),
                        stringResource(R.string.key_color_yellow),
                        stringResource(R.string.key_color_orange),
                        stringResource(R.string.key_color_pink),
                        stringResource(R.string.key_color_teal),
                    ),
                    selectedIndex = config.keyColor.ordinal,
                    onSelectedIndexChange = { onChange(config.copy(keyColor = ModuleKeyColor.entries[it])) },
                )
            }
        }
        if (config.customPalette) {
            row("palette") {
                ModuleDropdownPreference(
                    title = stringResource(R.string.pref_palette_style_title),
                    items = listOf(
                        stringResource(R.string.palette_tonal_spot),
                        stringResource(R.string.palette_neutral),
                        stringResource(R.string.palette_vibrant),
                        stringResource(R.string.palette_expressive),
                        stringResource(R.string.palette_rainbow),
                        stringResource(R.string.palette_fruit_salad),
                        stringResource(R.string.palette_monochrome),
                        stringResource(R.string.palette_fidelity),
                        stringResource(R.string.palette_content),
                        stringResource(R.string.palette_cmf),
                    ),
                    selectedIndex = config.paletteStyle.ordinal,
                    onSelectedIndexChange = { onChange(config.copy(paletteStyle = ThemePaletteStyle.entries[it])) },
                )
            }
            row("colorSpec") {
                ModuleDropdownPreference(
                    title = stringResource(R.string.pref_color_spec_title),
                    summary = stringResource(
                        when {
                            config.effectiveColorSpecYear == 2026 -> R.string.pref_color_spec_cmf
                            !config.selectableColorSpec -> R.string.pref_color_spec_2021_only
                            else -> R.string.pref_color_spec_summary
                        },
                    ),
                    enabled = config.selectableColorSpec,
                    items = if (config.selectableColorSpec) listOf("2021", "2025")
                    else listOf(config.effectiveColorSpecYear.toString()),
                    selectedIndex = if (config.selectableColorSpec) config.colorSpec.ordinal else 0,
                    onSelectedIndexChange = { onChange(config.copy(colorSpec = ThemeColorSpec.entries[it])) },
                )
            }
        }
    }
}

private fun LazyListScope.couiThemeAppearancePreferences(
    coui: CouiStyleSettings,
    blurBackendSupported: Boolean,
    dialogMaterialSupported: Boolean,
    onUpdate: (CouiStyleSettings) -> Unit,
) {
    modulePreferenceGroup("couiAppearance") {
        row("topBarStyle") {
            ModuleDropdownPreference(
                title = stringResource(R.string.pref_coui_top_bar_style_title),
                items = listOf(
                    stringResource(R.string.coui_top_bar_large),
                    stringResource(R.string.coui_top_bar_compact),
                ),
                selectedIndex = coui.topBarStyle.ordinal,
                onSelectedIndexChange = { onUpdate(coui.copy(topBarStyle = CouiTopBarStyle.entries[it])) },
            )
        }
        row("topBarBlur") {
            ModuleSwitchPreference(
                title = stringResource(R.string.pref_coui_top_bar_blur_title),
                summary = if (blurBackendSupported) null else stringResource(R.string.pref_coui_blur_backend_unsupported),
                checked = coui.topBarBlur,
                onCheckedChange = { onUpdate(coui.copy(topBarBlur = it)) },
            )
        }
        if (blurBackendSupported && coui.topBarBlur) {
            row("blurBackend") {
                ModuleDropdownPreference(
                    title = stringResource(R.string.pref_coui_blur_backend_title),
                    items = listOf(
                        stringResource(R.string.coui_blur_backend_compose),
                        stringResource(R.string.coui_blur_backend_coui),
                    ),
                    selectedIndex = coui.blurBackend.ordinal,
                    onSelectedIndexChange = { onUpdate(coui.copy(blurBackend = CouiBlurBackend.entries[it])) },
                )
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            row("contourGlow") {
                ModuleSwitchPreference(
                    title = stringResource(R.string.pref_coui_contour_glow_title),
                    summary = stringResource(R.string.pref_coui_contour_glow_summary),
                    checked = coui.contourGlow,
                    onCheckedChange = { onUpdate(coui.copy(contourGlow = it)) },
                )
            }
        }
        row("dialogMaterial") {
            ModuleSwitchPreference(
                title = stringResource(R.string.pref_coui_dialog_material_title),
                summary = stringResource(
                    if (dialogMaterialSupported) R.string.pref_coui_dialog_material_summary
                    else R.string.pref_coui_dialog_material_unsupported,
                ),
                enabled = dialogMaterialSupported,
                checked = coui.dialogMaterial && dialogMaterialSupported,
                onCheckedChange = { onUpdate(coui.copy(dialogMaterial = it)) },
            )
        }
    }
}

private fun LazyListScope.couiThemeInteractionPreferences(
    coui: CouiStyleSettings,
    onUpdate: (CouiStyleSettings) -> Unit,
) {
    modulePreferenceGroup("couiInteraction") {
        row("showNavigation") {
            ModuleSwitchPreference(
                title = stringResource(R.string.pref_show_navigation_title),
                enabled = coui.pageUserScroll,
                summary = if (coui.pageUserScroll) null else stringResource(R.string.pref_tab_access_summary),
                checked = coui.showNavigation,
                onCheckedChange = { onUpdate(coui.copy(showNavigation = it)) },
            )
        }
        row("pageUserScroll") {
            ModuleSwitchPreference(
                title = stringResource(R.string.pref_page_scroll_title),
                enabled = coui.showNavigation,
                summary = if (coui.showNavigation) null else stringResource(R.string.pref_tab_access_summary),
                checked = coui.pageUserScroll,
                onCheckedChange = { onUpdate(coui.copy(pageUserScroll = it)) },
            )
        }
        row("density") {
            ThemeScalePreference(coui.densityPercent) { onUpdate(coui.copy(densityPercent = it)) }
        }
    }
}

private fun LazyListScope.couiThemeNavigationPreferences(
    coui: CouiStyleSettings,
    predictiveBack: Boolean,
    swipeBack: Boolean,
    onUpdate: (CouiStyleSettings) -> Unit,
    onPredictiveBackChange: (Boolean) -> Unit,
    onSwipeBackChange: (Boolean) -> Unit,
) {
    modulePreferenceGroup("couiNavigation") {
        row("transitionStyle") {
            ModuleDropdownPreference(
                title = stringResource(R.string.pref_transition_style),
                items = listOf("AOSP", "ChatGPT"),
                selectedIndex = coui.transitionStyle.ordinal,
                onSelectedIndexChange = { onUpdate(coui.copy(transitionStyle = CouiTransitionStyle.entries[it])) },
            )
        }
        row("cornerClip") {
            ModuleSwitchPreference(
                title = stringResource(R.string.pref_corner_clip_title),
                checked = coui.cornerClip,
                onCheckedChange = { onUpdate(coui.copy(cornerClip = it)) },
            )
        }
        row("dim") {
            ModuleSwitchPreference(
                title = stringResource(R.string.pref_transition_dim_title),
                checked = coui.dimBehind,
                onCheckedChange = { onUpdate(coui.copy(dimBehind = it)) },
            )
        }
        row("blockInput") {
            ModuleSwitchPreference(
                title = stringResource(R.string.pref_transition_input_title),
                checked = coui.blockInputDuringTransition,
                onCheckedChange = { onUpdate(coui.copy(blockInputDuringTransition = it)) },
            )
        }
        row("swipeBack") {
            ModuleSwitchPreference(
                title = stringResource(R.string.pref_swipe_back_title),
                checked = swipeBack,
                onCheckedChange = onSwipeBackChange,
            )
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            row("predictiveBack") {
                ModuleSwitchPreference(
                    title = stringResource(R.string.pref_predictive_back_title),
                    checked = predictiveBack,
                    onCheckedChange = onPredictiveBackChange,
                )
            }
        }
    }
}

@Composable
private fun CouiThemeModePreview(
    title: String,
    dark: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = CouiTheme.colorScheme
    val outerShape = CouiShape(24.dp, 3f)
    val innerShape = CouiShape(18.dp, 3f)
    val source = remember { MutableInteractionSource() }
    Column(
        modifier = modifier
            .clip(outerShape)
            .couiButtonFeedback(CouiTheme.isDark, source, enabled = true, list = false)
            .clickable(source, indication = null, role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) {
                role = Role.RadioButton
                selected = isSelected
            }
            .padding(vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(outerShape)
                .border(
                    width = 2.5.dp,
                    color = if (isSelected) scheme.accent else Color.Transparent,
                    shape = outerShape,
                )
                .padding(5.dp),
        ) {
            CouiThemeIllustration(dark = dark, accent = scheme.accent, shape = innerShape)
        }
        CouiText(
            text = title,
            kind = CouiTextKind.ItemValue,
            color = if (isSelected) scheme.accent else scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
        )
    }
}

@Composable
private fun CouiThemeIllustration(
    dark: Boolean,
    accent: Color,
    shape: CouiShape,
    modifier: Modifier = Modifier,
) {
    val palette = rememberModuleCouiPalette(LocalModuleThemeConfig.current, dark).colorScheme
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.15f)
            .clip(shape)
            .background(palette.background)
            .drawWithCache {
                val cardColor = palette.card
                val linePrimary = if (dark) Color.White.copy(alpha = 0.72f) else Color(0xFF1A1C1E).copy(alpha = 0.75f)
                val lineSecondary = if (dark) Color.White.copy(alpha = 0.28f) else Color(0xFF1A1C1E).copy(alpha = 0.22f)
                val pillColor = accent.copy(alpha = if (dark) 0.9f else 0.92f)
                onDrawBehind {
                    val w = size.width
                    val h = size.height
                    val pad = w * 0.09f
                    val cardW = w - pad * 2f
                    // Top header bar mimic
                    drawRoundRect(
                        color = linePrimary,
                        topLeft = Offset(pad, h * 0.11f),
                        size = Size(w * 0.34f, h * 0.07f),
                        cornerRadius = CornerRadius(h * 0.035f),
                    )
                    // First COUI rounded card with accent switch
                    val card1Top = h * 0.25f
                    val card1H = h * 0.27f
                    val corner = CornerRadius(w * 0.08f)
                    drawRoundRect(
                        color = cardColor,
                        topLeft = Offset(pad, card1Top),
                        size = Size(cardW, card1H),
                        cornerRadius = corner,
                    )
                    drawRoundRect(
                        color = linePrimary,
                        topLeft = Offset(pad + w * 0.07f, card1Top + card1H * 0.30f),
                        size = Size(cardW * 0.42f, h * 0.045f),
                        cornerRadius = CornerRadius(h * 0.025f),
                    )
                    drawRoundRect(
                        color = lineSecondary,
                        topLeft = Offset(pad + w * 0.07f, card1Top + card1H * 0.62f),
                        size = Size(cardW * 0.30f, h * 0.035f),
                        cornerRadius = CornerRadius(h * 0.02f),
                    )
                    // Accent switch pill on right
                    val swW = w * 0.15f
                    val swH = h * 0.095f
                    drawRoundRect(
                        color = pillColor,
                        topLeft = Offset(pad + cardW - w * 0.07f - swW, card1Top + (card1H - swH) / 2f),
                        size = Size(swW, swH),
                        cornerRadius = CornerRadius(swH / 2f),
                    )
                    // Second COUI card
                    val card2Top = h * 0.57f
                    val card2H = h * 0.31f
                    drawRoundRect(
                        color = cardColor,
                        topLeft = Offset(pad, card2Top),
                        size = Size(cardW, card2H),
                        cornerRadius = corner,
                    )
                    drawRoundRect(
                        color = linePrimary,
                        topLeft = Offset(pad + w * 0.07f, card2Top + card2H * 0.28f),
                        size = Size(cardW * 0.50f, h * 0.045f),
                        cornerRadius = CornerRadius(h * 0.025f),
                    )
                    drawRoundRect(
                        color = lineSecondary,
                        topLeft = Offset(pad + w * 0.07f, card2Top + card2H * 0.58f),
                        size = Size(cardW * 0.64f, h * 0.035f),
                        cornerRadius = CornerRadius(h * 0.02f),
                    )
                }
            },
    )
}

package com.reamicro.fix.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.itos.coui.icon.Icon as CouiIcon
import com.itos.coui.icons.CouiIcons
import com.itos.coui.theme.CouiTheme
import com.reamicro.fix.R
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.IconButton
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.NavigationBarDisplayMode
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.glass.GlassIconButton
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.squircle.squircleBorder
import top.yukonga.miuix.kmp.squircle.squircleSurface
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Back
import top.yukonga.miuix.kmp.icon.symbol.ChevronBackward
import top.yukonga.miuix.kmp.theme.ThemeColorSpec
import top.yukonga.miuix.kmp.theme.ThemePaletteStyle

@Composable
internal fun ThemeSettingsScreen(
    config: ModuleThemeConfig,
    bottomPadding: PaddingValues,
    onChange: (ModuleThemeConfig) -> Unit,
    predictiveBack: Boolean,
    swipeBack: Boolean,
    onPredictiveBackChange: (Boolean) -> Unit,
    onSwipeBackChange: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    if (config.useCouiStyle) {
        CouiThemeSettingsScreen(
            config = config,
            bottomPadding = bottomPadding,
            onChange = onChange,
            predictiveBack = predictiveBack,
            swipeBack = swipeBack,
            onPredictiveBackChange = onPredictiveBackChange,
            onSwipeBackChange = onSwipeBackChange,
            onBack = onBack,
        )
        return
    }
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val pageBackdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    val supported = isRuntimeShaderSupported()
    val recordBackdrop = config.needsPageBackdrop(supported)
    val settings = config.active
    val isDark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    val isMonet = config.dynamicColors
    val isSystem = config.nightMode == ModuleNightMode.System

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

    fun update(value: ModuleStyleSettings) = onChange(config.withActive(value))

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        popupHost = {},
        topBar = {
            ModuleTopBar(
                title = stringResource(R.string.pref_theme_title),
                scrollBehavior = scrollBehavior,
                config = config,
                backdrop = pageBackdrop,
                isContentScrolled = listState.canScrollBackward,
                navigationIcon = { SubpageBackButton(onClick = onBack) },
            )
        },
    ) { innerPadding ->
        val listPadding = rememberModulePagePadding(innerPadding, bottomPadding)
        Box(
            Modifier
                .fillMaxSize()
                .then(if (recordBackdrop) Modifier.layerBackdrop(pageBackdrop) else Modifier),
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize().modulePageScroll(scrollBehavior),
                overscrollEffect = null,
                contentPadding = listPadding,
            ) {
                item(key = "themePreview") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 12.dp)
                            .selectableGroup(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        ThemeModePreview(
                            title = stringResource(R.string.theme_light),
                            dark = false,
                            isSelected = !isDark,
                            onClick = { updateMode(followSystem = false, dark = false, monet = isMonet) },
                            modifier = Modifier.weight(1f),
                        )
                        ThemeModePreview(
                            title = stringResource(R.string.theme_dark),
                            dark = true,
                            isSelected = isDark,
                            onClick = { updateMode(followSystem = false, dark = true, monet = isMonet) },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                item(key = "followSystem") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp)
                            .padding(bottom = 12.dp),
                    ) {
                        SwitchPreference(
                            title = stringResource(R.string.pref_theme_follow_system),
                            checked = isSystem,
                            onCheckedChange = { follow -> updateMode(followSystem = follow, dark = isDark, monet = isMonet) },
                        )
                    }
                }
                item(key = "monetTitle") {
                    SmallTitle(text = stringResource(R.string.theme_dynamic_color), modifier = Modifier.animateItem())
                }
                themeMonetPreferences(
                    config = config,
                    isMonet = isMonet,
                    onToggleMonet = { updateMode(followSystem = isSystem, dark = isDark, monet = it) },
                    onChange = onChange,
                )
                item(key = "interfaceTitle") {
                    SmallTitle(text = stringResource(R.string.section_interface), modifier = Modifier.animateItem())
                }
                themeInterfacePreferences(settings, supported, ::update)
                item(key = "interactionTitle") {
                    SmallTitle(text = stringResource(R.string.section_display_interaction), modifier = Modifier.animateItem())
                }
                themeInteractionPreferences(settings, supported, ::update)
                item(key = "navigationTitle") {
                    SmallTitle(text = stringResource(R.string.section_navigation_motion), modifier = Modifier.animateItem())
                }
                themeNavigationPreferences(settings, predictiveBack, swipeBack, ::update, onPredictiveBackChange, onSwipeBackChange)
            }
        }
    }
}

private fun LazyListScope.themeMonetPreferences(
    config: ModuleThemeConfig,
    isMonet: Boolean,
    onToggleMonet: (Boolean) -> Unit,
    onChange: (ModuleThemeConfig) -> Unit,
) {
    modulePreferenceGroup("themeMonet") {
        row("monet") {
            SwitchPreference(
                title = stringResource(R.string.pref_monet_dynamic_title),
                checked = isMonet,
                onCheckedChange = onToggleMonet,
            )
        }
        if (isMonet) row("keyColor") {
            ModuleDropdownPreference(
                title = stringResource(R.string.pref_key_color_title),
                items = listOf(
                    stringResource(R.string.key_color_system), stringResource(R.string.key_color_blue),
                    stringResource(R.string.key_color_green), stringResource(R.string.key_color_purple),
                    stringResource(R.string.key_color_yellow), stringResource(R.string.key_color_orange),
                    stringResource(R.string.key_color_pink), stringResource(R.string.key_color_teal),
                ),
                selectedIndex = config.keyColor.ordinal,
                onSelectedIndexChange = { onChange(config.copy(keyColor = ModuleKeyColor.entries[it])) },
            )
        }
        if (config.customPalette) {
            row("palette") {
                ModuleDropdownPreference(
                    title = stringResource(R.string.pref_palette_style_title),
                    items = listOf(
                        stringResource(R.string.palette_tonal_spot), stringResource(R.string.palette_neutral),
                        stringResource(R.string.palette_vibrant), stringResource(R.string.palette_expressive),
                        stringResource(R.string.palette_rainbow), stringResource(R.string.palette_fruit_salad),
                        stringResource(R.string.palette_monochrome), stringResource(R.string.palette_fidelity),
                        stringResource(R.string.palette_content), stringResource(R.string.palette_cmf),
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

private fun LazyListScope.themeInterfacePreferences(
    settings: ModuleStyleSettings,
    supported: Boolean,
    onUpdate: (ModuleStyleSettings) -> Unit,
) {
    modulePreferenceGroup("themeInterface") {
        row("topBarStyle") {
            ModuleDropdownPreference(
                title = stringResource(R.string.pref_top_bar_style_title),
                summary = if (supported) null else stringResource(R.string.pref_glass_unsupported),
                items = listOf(stringResource(R.string.top_bar_style_original), stringResource(R.string.top_bar_style_glass)),
                selectedIndex = settings.topBarStyle.ordinal,
                onSelectedIndexChange = { onUpdate(settings.copy(topBarStyle = ModuleTopBarStyle.entries[it])) },
            )
        }
        if (supported) row("blur") {
            SwitchPreference(
                title = stringResource(R.string.pref_blur_title),
                checked = settings.blurEnabled,
                onCheckedChange = { onUpdate(settings.copy(blurEnabled = it)) },
            )
        }
        if (supported && settings.blurEnabled) row("topBarBlur") {
            ModuleDropdownPreference(
                title = stringResource(R.string.pref_top_bar_blur_title),
                items = listOf(stringResource(R.string.top_bar_blur_gaussian), stringResource(R.string.top_bar_blur_progressive)),
                selectedIndex = settings.topBarBlur.ordinal,
                onSelectedIndexChange = { onUpdate(settings.copy(topBarBlur = ModuleTopBarBlur.entries[it])) },
            )
        }
        row("navigation") {
            SwitchPreference(
                title = stringResource(R.string.pref_show_navigation_title),
                enabled = settings.pageUserScroll,
                summary = if (settings.pageUserScroll) null else stringResource(R.string.pref_tab_access_summary),
                checked = settings.showNavigation,
                onCheckedChange = { onUpdate(settings.copy(showNavigation = it)) },
            )
        }
        if (settings.showNavigation) {
            row("barStyle") {
                ModuleDropdownPreference(
                    title = stringResource(R.string.pref_bottom_bar_style_title),
                    items = listOf(
                        stringResource(R.string.bottom_bar_style_os4_glass),
                        stringResource(R.string.bottom_bar_style_original),
                        stringResource(R.string.bottom_bar_style_off),
                    ),
                    selectedIndex = settings.bottomBarStyle.ordinal,
                    onSelectedIndexChange = {
                        onUpdate(settings.copy(bottomBarStyle = ModuleBottomBarStyle.entries[it]))
                    },
                )
            }
            if (settings.bottomBarStyle == ModuleBottomBarStyle.Original) row("barPosition") {
                ModuleDropdownPreference(
                    title = stringResource(R.string.pref_bottom_bar_position_title),
                    items = listOf(
                        stringResource(R.string.bottom_bar_position_center), stringResource(R.string.bottom_bar_position_start),
                        stringResource(R.string.bottom_bar_position_end),
                    ),
                    selectedIndex = settings.bottomBarPosition.ordinal,
                    onSelectedIndexChange = { onUpdate(settings.copy(bottomBarPosition = ModuleBottomBarPosition.entries[it])) },
                )
            }
            if (settings.bottomBarStyle == ModuleBottomBarStyle.Off) row("navigationMode") {
                ModuleDropdownPreference(
                    title = stringResource(R.string.pref_navigation_mode_title),
                    items = listOf(
                        stringResource(R.string.navigation_mode_icon_and_text),
                        stringResource(R.string.navigation_mode_icon_only),
                        stringResource(R.string.navigation_mode_selected_label),
                    ),
                    selectedIndex = settings.navigationMode.ordinal,
                    onSelectedIndexChange = { onUpdate(settings.copy(navigationMode = NavigationBarDisplayMode.entries[it])) },
                )
            }
        }
    }
}

@Composable
internal fun SubpageBackButton(onClick: () -> Unit) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    if (isModuleCouiToolbarStyle()) {
        val description = stringResource(R.string.action_back)
        CouiToolbarButton(
            onClick = onClick,
            description = description,
        ) {
            CouiIcon(
                imageVector = CouiIcons.Outlined.Back,
                contentDescription = description,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer { scaleX = if (rtl) -1f else 1f },
                tint = CouiTheme.colorScheme.onSurface,
            )
        }
        return
    }
    val glass = useModuleGlassTopBar()
    val buttonSize = GlassTopAppBarDefaults.ButtonSize
    val backIcon = @Composable {
        OpticallyAlignedToolbarIcon(
            symbol = if (glass) MiuixIcons.Symbol.ChevronBackward else MiuixIcons.Symbol.Back,
            opticalSpec = if (glass) ToolbarBackOpticalSpecs.GlassBack else ToolbarBackOpticalSpecs.StandardBack,
            description = stringResource(R.string.action_back),
            iconSize = ModuleDeskClockBarSpec.IconSize,
            tint = if (glass) MiuixTheme.colorScheme.onSurface else MiuixTheme.colorScheme.onBackground,
            mirrorRtl = rtl,
        )
    }
    Box(
        modifier = Modifier.sizeIn(minWidth = buttonSize, minHeight = buttonSize),
        contentAlignment = Alignment.Center,
    ) {
        if (glass) {
            GlassIconButton(onClick = onClick, size = buttonSize, content = backIcon)
        } else {
            IconButton(onClick = onClick, content = backIcon)
        }
    }
}

@Composable
private fun ThemeModePreview(
    title: String,
    dark: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        modifier = modifier.semantics(mergeDescendants = true) {
            role = Role.RadioButton
            selected = isSelected
        },
        cornerRadius = 26.dp,
        insideMargin = PaddingValues(vertical = 6.dp),
        colors = CardDefaults.defaultColors(color = Color.Transparent),
        onClick = onClick,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .squircleBorder(
                    width = 3.dp,
                    color = if (isSelected) MiuixTheme.colorScheme.primary else Color.Transparent,
                    cornerRadius = 26.dp,
                )
                .padding(6.dp),
        ) {
            ThemeModeIllustration(dark = dark)
        }
        Text(
            text = title,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            color = if (isSelected) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.onSurfaceSecondary,
            style = MiuixTheme.textStyles.body2,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun ThemeModeIllustration(
    dark: Boolean,
    modifier: Modifier = Modifier,
) {
    Spacer(
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .squircleSurface(Color.Transparent, 20.dp)
            .drawWithCache {
                val bgBrush = Brush.verticalGradient(ThemeIllustrationGradientColors)
                val panelColor = if (dark) Color.Black.copy(alpha = 0.2f) else Color.White.copy(alpha = 0.2f)
                val lineColor = if (dark) Color.White.copy(alpha = 0.35f) else Color(0xFF285ABC).copy(alpha = 0.6f)
                onDrawBehind {
                    drawRect(brush = bgBrush)
                    val unitX = size.width / 680f
                    val unitY = size.height / 680f
                    val cornerUnit = minOf(unitX, unitY)
                    val panelSize = Size(584f * unitX, 176f * unitY)
                    val panelCorner = CornerRadius(44f * cornerUnit)
                    val lineCorner = CornerRadius(12f * cornerUnit)
                    val lineX = 112f * unitX
                    val lineH = 24f * unitY
                    for (i in ThemeIllustrationRowTops.indices) {
                        val top = ThemeIllustrationRowTops[i]
                        drawRoundRect(
                            color = panelColor,
                            topLeft = Offset(48f * unitX, top * unitY),
                            size = panelSize,
                            cornerRadius = panelCorner,
                        )
                        for (j in ThemeIllustrationLineOffsets.indices) {
                            drawRoundRect(
                                color = lineColor,
                                topLeft = Offset(lineX, (top + ThemeIllustrationLineOffsets[j]) * unitY),
                                size = Size(ThemeIllustrationLineWidths[j] * unitX, lineH),
                                cornerRadius = lineCorner,
                            )
                        }
                    }
                }
            },
    )
}

private val ThemeIllustrationGradientColors = listOf(Color(0xFF406EFF), Color(0xFF55B9FA))
private val ThemeIllustrationRowTops = floatArrayOf(148f, 356f)
private val ThemeIllustrationLineOffsets = floatArrayOf(52f, 100f)
private val ThemeIllustrationLineWidths = floatArrayOf(460f, 312f)

package com.reamicro.fix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import top.yukonga.miuix.kmp.basic.FloatingNavigationBar
import top.yukonga.miuix.kmp.basic.FloatingNavigationBarItem
import top.yukonga.miuix.kmp.basic.FloatingToolbarDefaults
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.material.EdgeStrokes
import top.yukonga.miuix.kmp.material.edgeStroke
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun ModuleBottomBarTransition(
    selectionActive: Boolean,
    hasNavigationBar: Boolean,
    canDelete: Boolean,
    backdrop: Backdrop?,
    onDelete: () -> Unit,
    navigationBar: @Composable (visible: Boolean) -> Unit,
) {
    // An empty bottom slot must measure 0 x 0 for Scaffold to apply the system inset.
    Box(contentAlignment = Alignment.BottomCenter) {
        if (hasNavigationBar) navigationBar(!selectionActive)
        ModuleSelectionDeleteBar(
            visible = selectionActive,
            canDelete = canDelete,
            enterDelayMs = if (hasNavigationBar) ModuleSelectionMotion.NAV_HANDOFF_DELAY_MS else 0L,
            backdrop = backdrop,
            onDelete = onDelete,
        )
    }
}

@Composable
internal fun ModuleTopBar(
    title: String,
    scrollBehavior: ScrollBehavior,
    config: ModuleThemeConfig,
    backdrop: Backdrop,
    isContentScrolled: Boolean,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val settings = config.active
    val supported = isRuntimeShaderSupported()
    val blurred = settings.blurEnabled && supported
    val surface = MiuixTheme.colorScheme.surface
    val dark = surface.luminance() < 0.5f
    val glassTopBar = config.glassTopBar
    val progressive = settings.topBarBlur == ModuleTopBarBlur.Progressive
    val gaussianColors = BlurDefaults.blurColors(
        blendColors = listOf(BlendColorEntry(surface.copy(alpha = 0.87f))),
    )
    val progressiveColors = BlurDefaults.blurColors(
        blendColors = listOf(BlendColorEntry(surface.copy(alpha = 0.3f))),
    )
    val miuixNavigationIcon: @Composable () -> Unit = {
        CompositionLocalProvider(LocalModuleToolbarUsesCoui provides false, content = navigationIcon)
    }
    val miuixActions: @Composable RowScope.() -> Unit = {
        CompositionLocalProvider(LocalModuleToolbarUsesCoui provides false) {
            if (glassTopBar) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    content = actions,
                )
            } else {
                actions()
            }
        }
    }
    Box(Modifier.background(surface)) {
        // GlassTopAppBar owns its progressive band. A separate Gaussian surface keeps the
        // "Gaussian" option a real uniform blur rather than its non-progressive gradient mask.
        if (blurred && (!glassTopBar || !progressive)) {
            val visibility = if (glassTopBar || progressive) {
                Modifier.graphicsLayer {
                    alpha = (-scrollBehavior.state.visualContentOffset /
                        GlassTopAppBarDefaults.ProgressiveBlurRampDistance.toPx()).coerceIn(0f, 1f)
                }
            } else Modifier
            Box(
                Modifier.matchParentSize()
                    .then(visibility)
                    .then(
                        if (progressive) Modifier.progressiveTextureBlur(
                            backdrop = backdrop,
                            shape = RectangleShape,
                            blurRadius = 25f,
                            gradient = ProgressiveBlur.Top.copy(curve = 0.5f),
                            colors = progressiveColors,
                        ) else Modifier.textureBlur(
                            backdrop = backdrop,
                            shape = RectangleShape,
                            blurRadius = 25f,
                            colors = gaussianColors,
                        ),
                    ),
            )
        }
        if (glassTopBar) {
            GlassTopAppBar(
                title = title,
                isContentScrolled = isContentScrolled,
                largeTitle = title,
                navigationIcon = miuixNavigationIcon,
                actions = miuixActions,
                scrollBehavior = scrollBehavior,
                backdrop = if (blurred) backdrop else null,
                progressiveBlur = blurred && progressive,
                backgroundAlpha = { if (blurred && !progressive) 0f else 1f },
                style = GlassDefaults.style(dark),
                bandBrush = if (blurred) GlassTopAppBarDefaults.bandBrush(surface) else SolidColor(surface),
                bandOverhang = if (blurred && progressive) GlassTopAppBarDefaults.BandOverhang else 0.dp,
            )
        } else {
            TopAppBar(
                title = title,
                largeTitle = title,
                navigationIcon = miuixNavigationIcon,
                actions = miuixActions,
                scrollBehavior = scrollBehavior,
                color = if (blurred) Color.Transparent else surface,
            )
        }
    }
}

@Composable
internal fun ModuleBottomBar(
    titles: List<String>,
    icons: List<ImageVector>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    config: ModuleThemeConfig,
    backdrop: Backdrop,
    visible: Boolean = true,
) {
    val settings = config.active
    if (!settings.showNavigation) return
    val supported = isRuntimeShaderSupported()
    val blurred = settings.blurEnabled && supported
    val dark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    if (settings.bottomBarStyle == ModuleBottomBarStyle.Off) {
        val surface = MiuixTheme.colorScheme.surface
        val barColors = BlurDefaults.blurColors(
            blendColors = listOf(BlendColorEntry(surface.copy(alpha = 0.8f))),
        )
        Box(modifier = Modifier.fillMaxWidth().moduleBottomNavShowHide(visible)) {
            NavigationBar(
                modifier = if (blurred) {
                    Modifier.textureBlur(
                        backdrop = backdrop,
                        shape = RectangleShape,
                        blurRadius = 25f,
                        colors = barColors,
                    )
                } else {
                    Modifier
                },
                color = if (blurred) Color.Transparent else surface,
                mode = settings.navigationMode,
            ) {
                icons.forEachIndexed { index, icon ->
                    NavigationBarItem(
                        selected = selectedIndex == index,
                        onClick = { if (visible) onSelect(index) },
                        icon = icon,
                        label = titles[index],
                    )
                }
            }
        }
        return
    }
    if (settings.bottomBarStyle == ModuleBottomBarStyle.OS4Glass) {
        val glassItems = remember(titles, icons) {
            icons.mapIndexed { index, icon ->
                GlassNavigationItem(
                    icon = icon,
                    label = titles[index],
                )
            }
        }
        ModuleGlassNavigationBar(
            items = glassItems,
            selectedIndex = selectedIndex,
            onSelect = { if (visible) onSelect(it) },
            backdrop = if (blurred) backdrop else null,
            visible = visible,
            style = GlassDefaults.style(dark),
        )
        return
    }
    val surface = MiuixTheme.colorScheme.surfaceContainer
    val shape = RoundedCornerShape(FloatingToolbarDefaults.CornerRadius)
    Box(modifier = Modifier.fillMaxWidth().moduleBottomNavShowHide(visible)) {
        FloatingNavigationBar(
            horizontalAlignment = when (settings.bottomBarPosition) {
                ModuleBottomBarPosition.Center -> Alignment.CenterHorizontally
                ModuleBottomBarPosition.Start -> Alignment.Start
                ModuleBottomBarPosition.End -> Alignment.End
            },
            color = if (blurred) Color.Transparent else surface,
            modifier = if (blurred) {
                Modifier.textureBlur(
                    backdrop = backdrop,
                    shape = shape,
                    blurRadius = 25f,
                    colors = BlurDefaults.blurColors(blendColors = listOf(BlendColorEntry(surface.copy(alpha = 0.6f)))),
                ).edgeStroke(shape, if (dark) EdgeStrokes.MiddleDark else EdgeStrokes.MiddleLight)
            } else Modifier,
        ) {
            icons.forEachIndexed { index, icon ->
                FloatingNavigationBarItem(
                    selected = selectedIndex == index,
                    onClick = { if (visible) onSelect(index) },
                    icon = icon,
                    label = titles[index],
                )
            }
        }
    }
}

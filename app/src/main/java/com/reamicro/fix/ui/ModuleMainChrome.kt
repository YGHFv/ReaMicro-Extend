package com.reamicro.fix.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.captionBar
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import top.yukonga.miuix.kmp.basic.Icon
import top.yukonga.miuix.kmp.basic.NavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarItem
import top.yukonga.miuix.kmp.basic.ScrollBehavior
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TopAppBar
import top.yukonga.miuix.kmp.blur.BlendColorEntry
import top.yukonga.miuix.kmp.blur.BlurDefaults
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.ProgressiveBlur
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.blur.progressiveTextureBlur
import top.yukonga.miuix.kmp.blur.textureBlur
import top.yukonga.miuix.kmp.material.GlassDefaults
import top.yukonga.miuix.kmp.glass.GlassNavigationBar
import top.yukonga.miuix.kmp.glass.GlassNavigationItem
import top.yukonga.miuix.kmp.glass.GlassTopAppBar
import top.yukonga.miuix.kmp.glass.GlassTopAppBarDefaults
import top.yukonga.miuix.kmp.theme.LocalContentColor
import top.yukonga.miuix.kmp.theme.MiuixTheme
import androidx.compose.runtime.remember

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
    val glassTopBar = config.glassComponents
    val progressive = settings.topBarBlur == ModuleTopBarBlur.Progressive
    val gaussianColors = BlurDefaults.blurColors(
        blendColors = listOf(BlendColorEntry(surface.copy(alpha = 0.87f))),
    )
    val progressiveColors = BlurDefaults.blurColors(
        blendColors = listOf(BlendColorEntry(surface.copy(alpha = 0.3f))),
    )
    Box {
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
                navigationIcon = navigationIcon,
                actions = actions,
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
                navigationIcon = navigationIcon,
                actions = actions,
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
) {
    val settings = config.active
    if (!settings.showNavigation) return
    val supported = isRuntimeShaderSupported()
    val blurred = settings.glassEnabled && settings.blurEnabled && supported
    val dark = MiuixTheme.colorScheme.surface.luminance() < 0.5f
    if (settings.bottomBarStyle == ModuleBottomBarStyle.Off) {
        val surface = MiuixTheme.colorScheme.surface
        val barBlurred = settings.blurEnabled && supported
        val barColors = BlurDefaults.blurColors(
            blendColors = listOf(BlendColorEntry(surface.copy(alpha = 0.8f))),
        )
        NavigationBar(
            modifier = if (barBlurred) {
                Modifier.textureBlur(
                    backdrop = backdrop,
                    shape = RectangleShape,
                    blurRadius = 25f,
                    colors = barColors,
                )
            } else {
                Modifier
            },
            color = if (barBlurred) Color.Transparent else surface,
            mode = settings.navigationMode,
        ) {
            icons.forEachIndexed { index, icon ->
                NavigationBarItem(
                    selected = selectedIndex == index,
                    onClick = { onSelect(index) },
                    icon = icon,
                    label = titles[index],
                )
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
        GlassNavigationBar(
            items = glassItems,
            selectedIndex = selectedIndex,
            onSelect = onSelect,
            backdrop = if (blurred) backdrop else null,
            style = GlassDefaults.style(dark),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp),
        )
        return
    }
    val navigationInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val captionInset by animateDpAsState(
        targetValue = WindowInsets.captionBar.asPaddingValues().calculateBottomPadding(),
        animationSpec = tween(durationMillis = 300),
        label = "moduleFloatingCaptionInset",
    )
    val bottomInset = maxOf(navigationInset, captionInset)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(
                WindowInsets.navigationBars.union(WindowInsets.displayCutout).only(WindowInsetsSides.Horizontal),
            )
            .padding(horizontal = 24.dp)
            .padding(bottom = if (bottomInset > 0.dp) bottomInset + 8.dp else 28.dp),
        contentAlignment = Alignment.Center,
    ) {
        val height = maxOf(64.dp, (33f + 28f * LocalDensity.current.fontScale).dp)
        FloatingBottomBar(
            modifier = Modifier.widthIn(max = 600.dp),
            selectedIndex = selectedIndex,
            onSelected = onSelect,
            backdrop = backdrop,
            tabsCount = titles.size,
            isBlurEnabled = blurred,
            height = height,
        ) { activate ->
            icons.forEachIndexed { index, icon ->
                FloatingBottomBarItem(
                    selected = selectedIndex == index,
                    onClick = { activate(index) },
                    modifier = Modifier.defaultMinSize(minWidth = 76.dp),
                ) {
                    Icon(icon, contentDescription = null, tint = LocalContentColor.current, modifier = Modifier.size(24.dp))
                    Text(
                        text = titles[index],
                        color = LocalContentColor.current,
                        fontSize = 11.sp,
                        lineHeight = 14.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

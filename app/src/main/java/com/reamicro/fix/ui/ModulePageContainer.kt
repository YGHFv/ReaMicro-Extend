package com.reamicro.fix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.ScrollableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.backdrop.couiBackdrop
import com.itos.coui.backdrop.rememberCouiBackdrop
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Scaffold as CouiScaffold
import com.itos.coui.scroll.CouiOverscrollEffect
import com.itos.coui.scroll.rememberCouiOverscrollEffect
import com.itos.coui.theme.CouiTheme
import com.itos.coui.theme.LocalCouiTextStyle
import com.itos.coui.topappbar.CouiTopAppBarDefaults
import com.itos.coui.topappbar.CouiTopAppBarScrollBehavior
import com.itos.coui.topappbar.LargeTopAppBar as CouiLargeTopAppBar
import com.itos.coui.topappbar.TopAppBar as CouiCompactTopAppBar
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.ToolbarPosition
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun CouiModuleTopBar(
    title: String,
    config: ModuleThemeConfig,
    scrollBehavior: CouiTopAppBarScrollBehavior? = null,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
) {
    val dark = CouiTheme.isDark
    val colors = CouiTopAppBarDefaults.colors(titleColor = CouiTheme.colorScheme.onSurface, dark = dark)
    val useLarge = config.coui.topBarStyle == CouiTopBarStyle.Large && scrollBehavior != null
    val useCouiBlur = config.coui.blurBackend == CouiBlurBackend.Coui
    val titleContent: @Composable () -> Unit = {
        BasicText(
            text = title,
            style = LocalCouiTextStyle.current.copy(color = CouiTheme.contentColor),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    val couiNavigationIcon: @Composable () -> Unit = {
        CompositionLocalProvider(LocalModuleToolbarUsesCoui provides true, content = navigationIcon)
    }
    val couiActions: @Composable RowScope.() -> Unit = {
        CompositionLocalProvider(LocalModuleToolbarUsesCoui provides true) { actions() }
    }
    if (config.coui.topBarBlur) {
        if (useLarge) {
            CouiLargeTopAppBar(
                title = titleContent,
                navigationIcon = couiNavigationIcon,
                actions = couiActions,
                scrollBehavior = scrollBehavior,
                dark = dark,
                colors = colors,
                useCouiBlur = useCouiBlur,
            )
        } else {
            CouiCompactTopAppBar(
                title = titleContent,
                navigationIcon = couiNavigationIcon,
                actions = couiActions,
                dark = dark,
                colors = colors,
                useCouiBlur = useCouiBlur,
            )
        }
        return
    }
    // Blur disabled: provide an opaque solid sibling backdrop so TopAppBarButton still samples safely.
    val solidBackdrop = rememberCouiBackdrop()
    val pageBackground = CouiTheme.colorScheme.background
    Box(Modifier.fillMaxWidth()) {
        Box(
            Modifier
                .matchParentSize()
                .couiBackdrop(solidBackdrop)
                .background(pageBackground),
        )
        if (useLarge) {
            CouiLargeTopAppBar(
                title = titleContent,
                navigationIcon = couiNavigationIcon,
                actions = couiActions,
                scrollBehavior = scrollBehavior,
                dark = dark,
                colors = colors,
                backdrop = solidBackdrop,
                useCouiBlur = false,
            )
        } else {
            CouiCompactTopAppBar(
                title = titleContent,
                navigationIcon = couiNavigationIcon,
                actions = couiActions,
                dark = dark,
                colors = colors,
                backdrop = solidBackdrop,
                useCouiBlur = false,
            )
        }
    }
}

@Composable
internal fun ModulePageScaffold(
    title: String,
    config: ModuleThemeConfig,
    bottomPadding: PaddingValues,
    listState: LazyListState,
    navigationIcon: @Composable () -> Unit = {},
    actions: @Composable RowScope.() -> Unit = {},
    selectionToolbar: (@Composable () -> Unit)? = null,
    selectionToolbarVisible: Boolean = false,
    content: @Composable (
        listPadding: PaddingValues,
        listModifier: Modifier,
        overscrollEffect: CouiOverscrollEffect?,
    ) -> Unit,
) {
    var toolbarMounted by remember(selectionToolbar != null) {
        mutableStateOf(selectionToolbar != null && selectionToolbarVisible)
    }
    val toolbarVisible = selectionToolbar != null && selectionToolbarVisible
    val toolbarOccupiesSpace = toolbarVisible || toolbarMounted

    if (config.useCouiStyle) {
        val density = LocalDensity.current
        val useLarge = config.coui.topBarStyle == CouiTopBarStyle.Large
        val couiBehavior = if (useLarge) {
            CouiTopAppBarDefaults.exitUntilCollapsedScrollBehavior(listState as ScrollableState)
        } else {
            null
        }
        val couiOverscroll = rememberCouiOverscrollEffect()
        val colors = CouiPageDefaults.themeColors()
        CouiScaffold(
            modifier = Modifier
                .fillMaxSize()
                .then(
                    if (couiBehavior != null) Modifier.nestedScroll(couiBehavior.nestedScrollConnection)
                    else Modifier,
                ),
            containerColor = colors.background,
            // The top and bottom bars handle vertical insets. Cards share the dialog's safe width.
            windowInsets = WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal),
            topBar = {
                CouiModuleTopBar(
                    title = title,
                    config = config,
                    scrollBehavior = couiBehavior,
                    navigationIcon = navigationIcon,
                    actions = actions,
                )
            },
            floatingActionButton = if (selectionToolbar != null) {
                {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = bottomPadding.calculateBottomPadding() + 12.dp),
                        contentAlignment = androidx.compose.ui.Alignment.BottomCenter,
                    ) {
                        ModuleSelectionDeleteBarHost(
                            visible = toolbarVisible,
                            enterDelayMs = 0L,
                            onOccupiedChange = { toolbarMounted = it },
                            content = selectionToolbar,
                        )
                    }
                }
            } else null,
        ) { innerPadding ->
            val topAdjusted = if (couiBehavior != null) {
                remember(couiBehavior.state, innerPadding, density) {
                    couiBehavior.state.contentPadding(innerPadding, density)
                }
            } else {
                innerPadding
            }
            val listPadding = rememberModulePagePadding(
                topAdjusted,
                bottomPadding,
                bottomGap = if (toolbarOccupiesSpace) ModuleSelectionToolbarBottomGap else 8.dp,
            )
            content(
                listPadding,
                Modifier
                    .fillMaxSize()
                    .consumeWindowInsets(innerPadding),
                couiOverscroll,
            )
        }
        return
    }
    val scrollBehavior = MiuixScrollBehavior()
    val pageBackdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    val supported = isRuntimeShaderSupported()
    val recordBackdrop = config.needsPageBackdrop(supported)
    MiuixScaffold(
        modifier = Modifier.fillMaxSize(),
        popupHost = {},
        topBar = {
            ModuleTopBar(
                title = title,
                scrollBehavior = scrollBehavior,
                config = config,
                backdrop = pageBackdrop,
                isContentScrolled = listState.canScrollBackward,
                navigationIcon = navigationIcon,
                actions = actions,
            )
        },
        floatingToolbarPosition = ToolbarPosition.BottomCenter,
        floatingToolbar = {
            if (selectionToolbar != null) {
                CompositionLocalProvider(
                    LocalModuleSelectionBarBackdrop provides if (recordBackdrop) pageBackdrop else null,
                ) {
                    ModuleSelectionDeleteBarHost(
                        visible = toolbarVisible,
                        enterDelayMs = 0L,
                        onOccupiedChange = { toolbarMounted = it },
                        content = selectionToolbar,
                    )
                }
            }
        },
    ) { innerPadding ->
        val listPadding = rememberModulePagePadding(
            innerPadding,
            bottomPadding,
            bottomGap = if (toolbarOccupiesSpace) ModuleSelectionToolbarBottomGap else 8.dp,
        )
        Box(
            Modifier
                .fillMaxSize()
                .then(if (recordBackdrop) Modifier.layerBackdrop(pageBackdrop) else Modifier),
        ) {
            content(
                listPadding,
                Modifier
                    .fillMaxSize()
                    .modulePageScroll(scrollBehavior),
                null,
            )
        }
    }
}

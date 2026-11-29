package com.reamicro.fix.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.reamicro.fix.R
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.theme.MiuixTheme

@Composable
internal fun PersonalizationScreen(
    config: ModuleThemeConfig,
    bottomPadding: PaddingValues,
    selectedIcon: ModuleIconStyle,
    iconChangeRequest: LauncherIconReturnToHome.Request?,
    onIconAnimationFinished: (LauncherIconReturnToHome.Request) -> Unit,
    hideRecentTask: Boolean,
    hideLauncherIcon: Boolean,
    onSelectIcon: (ModuleIconStyle) -> Unit,
    onToggleHideRecentTask: () -> Unit,
    onToggleHideLauncherIcon: (Boolean) -> Unit,
    onBack: () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val pageBackdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    val supported = isRuntimeShaderSupported()
    val recordBackdrop = config.needsPageBackdrop(supported)

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        popupHost = {},
        topBar = {
            ModuleTopBar(
                title = stringResource(R.string.pref_personalization_entry_title),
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
                item(key = "personalization.icon-picker", contentType = "icon-picker") {
                    LauncherIconPickerCard(
                        current = selectedIcon,
                        onSelect = onSelectIcon,
                        iconChangeRequest = iconChangeRequest,
                        onAnimationFinished = onIconAnimationFinished,
                    )
                }
                modulePreferenceGroup(
                    "personalization",
                    listOf("recent", "launcher"),
                    { it },
                ) { row ->
                    when (row) {
                        "recent" -> SwitchPreference(
                            title = stringResource(R.string.pref_hide_recent_title),
                            summary = stringResource(R.string.pref_hide_recent_summary),
                            checked = hideRecentTask,
                            onCheckedChange = { onToggleHideRecentTask() },
                        )
                        "launcher" -> SwitchPreference(
                            title = stringResource(R.string.pref_hide_launcher_title),
                            summary = stringResource(R.string.pref_hide_launcher_summary),
                            checked = hideLauncherIcon,
                            onCheckedChange = onToggleHideLauncherIcon,
                        )
                    }
                }

            }
        }
    }
}

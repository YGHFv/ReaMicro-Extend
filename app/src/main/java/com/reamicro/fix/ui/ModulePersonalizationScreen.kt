package com.reamicro.fix.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.reamicro.fix.R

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
    val listState = rememberLazyListState()

    ModulePageScaffold(
        title = stringResource(R.string.pref_personalization_entry_title),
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
                    "recent" -> ModuleSwitchPreference(
                        title = stringResource(R.string.pref_hide_recent_title),
                        summary = stringResource(R.string.pref_hide_recent_summary),
                        checked = hideRecentTask,
                        onCheckedChange = { onToggleHideRecentTask() },
                    )
                    "launcher" -> ModuleSwitchPreference(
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

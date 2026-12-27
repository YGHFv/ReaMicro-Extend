package com.reamicro.fix.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.theme.CouiTheme
import com.reamicro.fix.R
import com.reamicro.fix.cloud.local.MerchantTransport
import com.reamicro.fix.notification.MerchantPreviewResult
import com.reamicro.fix.notification.NotificationDeviceCapabilities
import com.reamicro.fix.notification.NotificationStyle
import com.reamicro.fix.notification.NotificationStyleConfig
import kotlinx.coroutines.launch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

/** Settings-tab entry row matching `ModuleDropdownPreference` and other `ArrowPreference` rows. */
@Composable
internal fun NotificationSettingsEntryRow(
    styleConfig: NotificationStyleConfig,
    capabilities: NotificationDeviceCapabilities,
    onClick: () -> Unit,
) {
    val activeStyle = capabilities.resolveEffectiveStyle(styleConfig.style)
    val styleLabel = notificationStyleShortLabel(activeStyle)
    val clearText = if (styleConfig.downloadAutoClearSeconds <= 0) {
        stringResource(R.string.notification_entry_clear_never)
    } else {
        stringResource(R.string.notification_entry_clear_seconds, styleConfig.downloadAutoClearSeconds)
    }
    val summary = when (activeStyle) {
        NotificationStyle.MI_ISLAND -> if (!capabilities.focusPermissionGranted) {
            stringResource(R.string.notification_card_summary_island_pending, clearText)
        } else {
            stringResource(
                R.string.notification_card_summary_island,
                stringResource(if (styleConfig.miIslandOuterGlow) R.string.notification_state_on else R.string.notification_state_off),
                clearText,
            )
        }
        NotificationStyle.LIVE_ACTIVITY -> if (!capabilities.promotedNotificationsAllowed) {
            stringResource(R.string.notification_card_summary_live_pending, clearText)
        } else {
            stringResource(
                R.string.notification_card_summary_live,
                stringResource(if (styleConfig.liveActivityDynamicColor) R.string.notification_state_on else R.string.notification_state_off),
                clearText,
            )
        }
        NotificationStyle.STANDARD -> stringResource(R.string.notification_card_summary_standard, clearText)
    }

    ModuleArrowPreference(
        title = stringResource(R.string.permission_notification_settings),
        summary = summary,
        endActions = {
            ModuleRowValueText(
                text = styleLabel,
                modifier = Modifier.padding(end = if (isModuleCouiStyle()) 4.dp else 8.dp),
            )
        },
        onClick = onClick,
    )
}

@Composable
internal fun NotificationSettingsScreen(
    themeConfig: ModuleThemeConfig,
    bottomPadding: PaddingValues,
    styleConfig: NotificationStyleConfig,
    capabilities: NotificationDeviceCapabilities,
    launcherIconStyle: ModuleIconStyle,
    onUpdateStyleConfig: (NotificationStyleConfig) -> Unit,
    onUnsupportedStyleClick: (NotificationStyle) -> Unit,
    onOpenSystemNotificationSettings: () -> Unit,
    onOpenPromotedSettings: () -> Unit,
    onSendProgressPreview: (String?, MerchantTransport) -> Unit,
    onSendResultPreview: (String?, MerchantPreviewResult) -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberLazyListState()
    val surfaceBackdrop = rememberLayerBackdrop(backgroundColor = modulePageBackgroundColor())
    val supported = isRuntimeShaderSupported()
    val glassActive = !themeConfig.useCouiStyle && themeConfig.active.blurEnabled && supported
    val activeStyle = capabilities.resolveEffectiveStyle(styleConfig.style)
    val pagerState = rememberPagerState { NotificationPreviewScene.entries.size }
    var merchantTransport by rememberSaveable { mutableStateOf(MerchantTransport.NONE) }
    var merchantResult by rememberSaveable { mutableStateOf(MerchantPreviewResult.TREASURE) }

    ModulePageScaffold(
        title = stringResource(R.string.permission_notification_settings),
        config = themeConfig,
        bottomPadding = bottomPadding,
        listState = listState,
        navigationIcon = { SubpageBackButton(onClick = onBack) },
    ) { listPadding, listModifier, overscrollEffect ->
        Box(modifier = listModifier) {
            if (glassActive) {
                Box(
                    Modifier
                        .matchParentSize()
                        .layerBackdrop(surfaceBackdrop)
                        .background(MiuixTheme.colorScheme.surface),
                )
            }
            LazyColumn(
                state = listState,
                modifier = Modifier.matchParentSize(),
                overscrollEffect = overscrollEffect,
                contentPadding = listPadding,
            ) {
                item(key = "notification.style.title") {
                    GroupTitle(stringResource(R.string.notification_section_style))
                }
                item(key = "notification.unified.card") {
                    NotificationUnifiedShowcaseCard(
                        pagerState = pagerState,
                        merchantTransport = merchantTransport,
                        merchantResult = merchantResult,
                        activeStyle = activeStyle,
                        styleConfig = styleConfig,
                        capabilities = capabilities,
                        launcherIconStyle = launcherIconStyle,
                        surfaceBackdrop = surfaceBackdrop,
                        glassActive = glassActive,
                        onSelectStyle = { onUpdateStyleConfig(styleConfig.copy(style = it)) },
                        onUnsupportedStyleClick = onUnsupportedStyleClick,
                    )
                }
                item(key = "notification.merchant.preview.options") {
                    MerchantPreviewOptionsCard(
                        visible = NotificationPreviewScene.entries[pagerState.currentPage] == NotificationPreviewScene.TASK_MERCHANT,
                        merchantTransport = merchantTransport,
                        merchantResult = merchantResult,
                        onTransportChange = { merchantTransport = it },
                        onResultChange = { merchantResult = it },
                    )
                }
                item(key = "notification.style.options") {
                    NotificationStyleSpecificOptions(
                        activeStyle = activeStyle,
                        styleConfig = styleConfig,
                        capabilities = capabilities,
                        onUpdateStyleConfig = onUpdateStyleConfig,
                        onOpenSystemNotificationSettings = onOpenSystemNotificationSettings,
                        onOpenPromotedSettings = onOpenPromotedSettings,
                    )
                }
                item(key = "notification.behavior.title") {
                    GroupTitle(stringResource(R.string.notification_section_behavior))
                }
                modulePreferenceGroup(
                    "notification.behavior",
                    listOf("auto-clear", "system-permission"),
                    { it },
                ) { row ->
                    when (row) {
                        "auto-clear" -> DownloadAutoClearDropdownRow(
                            styleConfig = styleConfig,
                            onUpdateStyleConfig = onUpdateStyleConfig,
                        )
                        "system-permission" -> ModuleArrowPreference(
                            title = stringResource(R.string.notification_system_permission_title),
                            summary = stringResource(
                                if (capabilities.notificationsEnabled) R.string.notification_system_permission_granted
                                else R.string.notification_system_permission_denied,
                            ),
                            onClick = onOpenSystemNotificationSettings,
                        )
                    }
                }
                item(key = "notification.test.title") {
                    GroupTitle(stringResource(R.string.notification_section_preview))
                }
                item(key = "notification.test.card") {
                    val scene = NotificationPreviewScene.entries[pagerState.currentPage]
                    NotificationPreviewActionCard(
                        activeStyle = activeStyle,
                        onSendProgressPreview = { onSendProgressPreview(scene.taskType, merchantTransport) },
                        onSendResultPreview = { onSendResultPreview(scene.taskType, merchantResult) },
                    )
                }
            }
        }
    }
}

/**
 * Unified OS4 Glass / COUI Segmented style switcher paired directly with the swipeable
 * notification preview stage and pager indicator.
 */
@Composable
private fun NotificationUnifiedShowcaseCard(
    pagerState: PagerState,
    merchantTransport: MerchantTransport,
    merchantResult: MerchantPreviewResult,
    activeStyle: NotificationStyle,
    styleConfig: NotificationStyleConfig,
    capabilities: NotificationDeviceCapabilities,
    launcherIconStyle: ModuleIconStyle,
    surfaceBackdrop: Backdrop,
    glassActive: Boolean,
    onSelectStyle: (NotificationStyle) -> Unit,
    onUnsupportedStyleClick: (NotificationStyle) -> Unit,
) {
    val coui = isModuleCouiStyle()
    val darkTheme = modulePageBackgroundColor().luminance() < 0.5f
    val haptic = LocalHapticFeedback.current
    val styles = NotificationStyle.entries
    val selectedStyleIdx = styles.indexOf(activeStyle).coerceAtLeast(0)
    val styleLabels = styles.map { notificationStyleShortLabel(it) }
    val scenes = NotificationPreviewScene.entries
    val scope = rememberCoroutineScope()

    ModuleCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (coui) CouiPageDefaults.horizontalMargin else 12.dp)
            .padding(bottom = moduleCardBottomSpacing()),
        insideMargin = PaddingValues(vertical = 14.dp),
    ) {
        ModuleSegmentedTabRow(
            tabs = styleLabels,
            selectedIndex = selectedStyleIdx,
            onSelect = { index ->
                val chosen = styles[index]
                if (capabilities.isSupported(chosen)) onSelectStyle(chosen)
                else onUnsupportedStyleClick(chosen)
            },
            backdrop = surfaceBackdrop,
            glassActive = glassActive,
            allowReselect = true,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = if (coui) 24.dp - CouiPageDefaults.horizontalMargin else 12.dp),
        )

        Spacer(Modifier.height(12.dp))

        UnifiedPreviewViewport(
            pagerState = pagerState,
            scenes = scenes,
            activeStyle = activeStyle,
            styleConfig = styleConfig,
            launcherIconStyle = launcherIconStyle,
            darkTheme = darkTheme,
            merchantTransport = merchantTransport,
            merchantResult = merchantResult,
            modifier = Modifier.padding(horizontal = 12.dp),
        )

        Spacer(Modifier.height(10.dp))

        UnifiedPagerIndicator(
            sceneTitle = previewSceneTitle(scenes[pagerState.currentPage]),
            currentPage = pagerState.currentPage,
            pageCount = scenes.size,
            darkTheme = darkTheme,
            modifier = Modifier.padding(horizontal = 14.dp),
            onSelectPage = { target ->
                if (target != pagerState.currentPage) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    scope.launch { pagerState.animateScrollToPage(target) }
                }
            },
        )

        val capabilityHint = notificationCapabilityLimitHint(capabilities)
        if (capabilityHint != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = capabilityHint,
                modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp),
                style = moduleFieldHintTextStyle(),
                color = moduleSecondaryTextColor(),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun MerchantPreviewOptionsCard(
    visible: Boolean,
    merchantTransport: MerchantTransport,
    merchantResult: MerchantPreviewResult,
    onTransportChange: (MerchantTransport) -> Unit,
    onResultChange: (MerchantPreviewResult) -> Unit,
) {
    val coui = isModuleCouiStyle()
    val horizontalPad = if (coui) CouiPageDefaults.horizontalMargin else 12.dp
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(220)) + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
        exit = fadeOut(tween(160)) + shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)),
    ) {
        ModuleCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = horizontalPad)
                .padding(bottom = moduleCardBottomSpacing()),
            insideMargin = PaddingValues(0.dp),
        ) {
            ModuleDropdownPreference(
                title = stringResource(R.string.merchant_preview_transport),
                items = listOf(
                    stringResource(R.string.merchant_transport_none),
                    stringResource(R.string.merchant_preview_horse),
                    stringResource(R.string.merchant_preview_boat),
                ),
                selectedIndex = merchantTransport.ordinal,
                onSelectedIndexChange = { onTransportChange(MerchantTransport.entries[it]) },
            )
            if (coui) CouiDivider()
            ModuleDropdownPreference(
                title = stringResource(R.string.merchant_preview_result),
                items = MerchantPreviewResult.entries.map { stringResource(it.label) },
                selectedIndex = merchantResult.ordinal,
                onSelectedIndexChange = { onResultChange(MerchantPreviewResult.entries[it]) },
            )
        }
    }
}

@Composable
private fun notificationCapabilityLimitHint(capabilities: NotificationDeviceCapabilities): String? = when {
    capabilities.supportsLiveActivity && capabilities.supportsMiIsland -> null
    !capabilities.supportsLiveActivity && capabilities.supportsMiIsland ->
        stringResource(R.string.notification_style_missing_live_hint)
    capabilities.supportsLiveActivity && !capabilities.supportsMiIsland ->
        stringResource(R.string.notification_style_missing_island_hint)
    else -> stringResource(R.string.notification_style_unsupported_summary)
}

@Composable
private fun UnifiedPagerIndicator(
    sceneTitle: String,
    currentPage: Int,
    pageCount: Int,
    darkTheme: Boolean,
    onSelectPage: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeDot = moduleAccentColor()
    val idleDot = if (darkTheme) Color.White.copy(alpha = 0.22f) else Color.Black.copy(alpha = 0.16f)
    Column(
        modifier = modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "$sceneTitle · ${currentPage + 1}/$pageCount",
            style = moduleFieldHintTextStyle(),
            fontWeight = FontWeight.Medium,
            color = moduleSecondaryTextColor(),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            repeat(pageCount) { index ->
                val active = index == currentPage
                val width by animateDpAsState(
                    targetValue = if (active) 20.dp else 6.dp,
                    animationSpec = spring(stiffness = Spring.StiffnessMedium),
                    label = "pagerDotW",
                )
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onSelectPage(index) }
                        .padding(vertical = 4.dp, horizontal = 1.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .width(width)
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(if (active) activeDot else idleDot),
                    )
                }
            }
        }
    }
}

@Composable
private fun NotificationStyleSpecificOptions(
    activeStyle: NotificationStyle,
    styleConfig: NotificationStyleConfig,
    capabilities: NotificationDeviceCapabilities,
    onUpdateStyleConfig: (NotificationStyleConfig) -> Unit,
    onOpenSystemNotificationSettings: () -> Unit,
    onOpenPromotedSettings: () -> Unit,
) {
    val coui = isModuleCouiStyle()
    val horizontalPad = if (coui) CouiPageDefaults.horizontalMargin else 12.dp
    val notePad = if (coui) moduleGroupTextHorizontalPadding() else 24.dp
    AnimatedVisibility(
        visible = activeStyle == NotificationStyle.MI_ISLAND,
        enter = fadeIn(tween(220)) + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
        exit = fadeOut(tween(160)) + shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)),
    ) {
        Column {
            ModuleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPad)
                    .padding(bottom = moduleCardBottomSpacing()),
                insideMargin = PaddingValues(0.dp),
            ) {
                ModuleSwitchPreference(
                    title = stringResource(R.string.notification_island_outer_glow_title),
                    summary = stringResource(R.string.notification_island_outer_glow_summary),
                    checked = styleConfig.miIslandOuterGlow,
                    onCheckedChange = { onUpdateStyleConfig(styleConfig.copy(miIslandOuterGlow = it)) },
                )
                if (coui) CouiDivider()
                ModuleArrowPreference(
                    title = stringResource(R.string.notification_island_focus_perm_title),
                    summary = stringResource(
                        if (capabilities.focusPermissionGranted) R.string.notification_island_focus_perm_granted
                        else R.string.notification_island_focus_perm_pending,
                    ),
                    endActions = {
                        val granted = capabilities.focusPermissionGranted
                        ModuleRowValueText(
                            text = stringResource(
                                if (granted) R.string.notification_perm_granted else R.string.notification_perm_pending,
                            ),
                            modifier = Modifier.padding(end = if (coui) 4.dp else 8.dp),
                        )
                    },
                    onClick = onOpenSystemNotificationSettings,
                )
            }
            if (coui) {
                CouiText(
                    text = stringResource(R.string.notification_island_permission_note),
                    kind = CouiTextKind.GroupFooter,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = notePad).padding(bottom = 12.dp),
                )
            } else {
                Text(
                    text = stringResource(R.string.notification_island_permission_note),
                    modifier = Modifier.padding(horizontal = notePad).padding(bottom = 12.dp),
                    style = moduleFootnoteTextStyle(),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }

    AnimatedVisibility(
        visible = activeStyle == NotificationStyle.LIVE_ACTIVITY,
        enter = fadeIn(tween(220)) + expandVertically(spring(stiffness = Spring.StiffnessMediumLow)),
        exit = fadeOut(tween(160)) + shrinkVertically(spring(stiffness = Spring.StiffnessMediumLow)),
    ) {
        Column {
            ModuleCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = horizontalPad)
                    .padding(bottom = moduleCardBottomSpacing()),
                insideMargin = PaddingValues(0.dp),
            ) {
                ModuleSwitchPreference(
                    title = stringResource(R.string.notification_live_dynamic_color_title),
                    summary = stringResource(R.string.notification_live_dynamic_color_summary),
                    checked = styleConfig.liveActivityDynamicColor,
                    onCheckedChange = { onUpdateStyleConfig(styleConfig.copy(liveActivityDynamicColor = it)) },
                )
                if (coui) CouiDivider()
                ModuleArrowPreference(
                    title = stringResource(R.string.notification_promoted_permission_title),
                    summary = stringResource(
                        if (capabilities.promotedNotificationsAllowed) R.string.notification_promoted_permission_granted
                        else R.string.notification_promoted_permission_pending,
                    ),
                    endActions = {
                        val granted = capabilities.promotedNotificationsAllowed
                        ModuleRowValueText(
                            text = stringResource(
                                if (granted) R.string.notification_perm_granted else R.string.notification_perm_pending,
                            ),
                            modifier = Modifier.padding(end = if (coui) 4.dp else 8.dp),
                        )
                    },
                    onClick = onOpenPromotedSettings,
                )
            }
            if (coui) {
                CouiText(
                    text = stringResource(R.string.notification_live_adaptation_note),
                    kind = CouiTextKind.GroupFooter,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = notePad).padding(bottom = 12.dp),
                )
            } else {
                Text(
                    text = stringResource(R.string.notification_live_adaptation_note),
                    modifier = Modifier.padding(horizontal = notePad).padding(bottom = 12.dp),
                    style = moduleFootnoteTextStyle(),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun DownloadAutoClearDropdownRow(
    styleConfig: NotificationStyleConfig,
    onUpdateStyleConfig: (NotificationStyleConfig) -> Unit,
) {
    val options = NotificationStyleConfig.AUTO_CLEAR_OPTIONS
    val labels = options.map { autoClearDurationLabel(it) }
    val selectedIdx = options.indexOf(styleConfig.downloadAutoClearSeconds).coerceAtLeast(0)
    val summaryText = if (styleConfig.downloadAutoClearSeconds == 0) {
        stringResource(R.string.notification_auto_clear_never_desc)
    } else {
        stringResource(R.string.notification_auto_clear_seconds_desc, styleConfig.downloadAutoClearSeconds)
    }
    ModuleDropdownPreference(
        title = stringResource(R.string.notification_auto_clear_title),
        summary = summaryText,
        items = labels,
        selectedIndex = selectedIdx,
        onSelectedIndexChange = { index ->
            val chosen = options.getOrElse(index) { NotificationStyleConfig.DEFAULT_AUTO_CLEAR_SECONDS }
            onUpdateStyleConfig(styleConfig.copy(downloadAutoClearSeconds = chosen))
        },
    )
}

/** Uses the app's native `SectionCard` + `CapsuleButton` matching `TasksPage`. */
@Composable
private fun NotificationPreviewActionCard(
    activeStyle: NotificationStyle,
    onSendProgressPreview: () -> Unit,
    onSendResultPreview: () -> Unit,
) {
    SectionCard(
        title = stringResource(R.string.notification_test_title),
        description = stringResource(R.string.notification_test_summary, notificationStyleLabel(activeStyle)),
        showActionDivider = true,
    ) {
        CapsuleButton(
            icon = ModuleActionIcon.Export,
            label = stringResource(R.string.notification_test_progress),
            onClick = onSendProgressPreview,
        )
        Spacer(Modifier.weight(1f))
        CapsuleButton(
            icon = ModuleActionIcon.Play,
            label = stringResource(R.string.notification_test_result),
            onClick = onSendResultPreview,
        )
    }
}

@Composable
internal fun notificationStyleLabel(style: NotificationStyle): String = when (style) {
    NotificationStyle.STANDARD -> stringResource(R.string.notification_style_standard)
    NotificationStyle.LIVE_ACTIVITY -> stringResource(R.string.notification_style_live_activity)
    NotificationStyle.MI_ISLAND -> stringResource(R.string.notification_style_mi_island)
}

@Composable
internal fun notificationStyleShortLabel(style: NotificationStyle): String = when (style) {
    NotificationStyle.STANDARD -> stringResource(R.string.notification_style_standard_short)
    NotificationStyle.LIVE_ACTIVITY -> stringResource(R.string.notification_style_live_short)
    NotificationStyle.MI_ISLAND -> stringResource(R.string.notification_style_island_short)
}

@Composable
internal fun autoClearDurationLabel(seconds: Int): String =
    if (seconds <= 0) {
        stringResource(R.string.notification_auto_clear_never)
    } else {
        stringResource(R.string.notification_auto_clear_seconds, seconds)
    }

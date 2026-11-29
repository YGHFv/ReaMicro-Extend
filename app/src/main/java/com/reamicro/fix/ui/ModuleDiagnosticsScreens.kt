package com.reamicro.fix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.reamicro.fix.R
import com.reamicro.fix.logging.ModuleLogEntry
import com.reamicro.fix.notification.NotificationRecord
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.Scaffold
import top.yukonga.miuix.kmp.basic.SmallTitle
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme

private val DiagStatusGreen = Color(0xFF2E9A57)
private val DiagStatusAmber = Color(0xFFD68910)
private val DiagStatusRed = Color(0xFFD03A2B)
private val DiagStatusBlue = Color(0xFF2F7AE5)

private enum class NotificationFilter { All, Sent, Unsent }

private enum class LogLevelFilter { All, WarningOrError, Info }

@Composable
internal fun NotificationRecordsScreen(
    records: List<NotificationRecord>,
    config: ModuleThemeConfig,
    bottomPadding: PaddingValues,
    formatTime: (Long) -> String,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val pageBackdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    val supported = isRuntimeShaderSupported()
    val recordBackdrop = config.needsPageBackdrop(supported)
    var filter by remember { mutableStateOf(NotificationFilter.All) }
    var selectedRecord by remember { mutableStateOf<NotificationRecord?>(null) }
    val deliveredCount = remember(records) { records.count { it.delivered } }
    val unsentCount = records.size - deliveredCount
    val filtered = remember(records, filter) {
        when (filter) {
            NotificationFilter.All -> records
            NotificationFilter.Sent -> records.filter { it.delivered }
            NotificationFilter.Unsent -> records.filterNot { it.delivered }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        popupHost = {},
        topBar = {
            ModuleTopBar(
                title = stringResource(R.string.notification_records_title),
                scrollBehavior = scrollBehavior,
                config = config,
                backdrop = pageBackdrop,
                isContentScrolled = listState.canScrollBackward,
                navigationIcon = { SubpageBackButton(onClick = onBack) },
                actions = {
                    ModuleToolbarAction(
                        icon = ModuleActionIcon.Delete,
                        description = stringResource(R.string.action_clear),
                        enabled = records.isNotEmpty(),
                        onClick = onClear,
                    )
                },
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
                item(key = "summary") {
                    DiagnosticsOverviewCard(
                        headline = if (records.isEmpty()) {
                            stringResource(R.string.notification_empty)
                        } else {
                            stringResource(
                                R.string.notification_overview_stats,
                                records.size,
                                deliveredCount,
                                unsentCount,
                            )
                        },
                        hint = stringResource(R.string.notification_overview_hint),
                    ) {
                        if (records.isNotEmpty()) {
                            DiagnosticsFilterRow(
                                labels = listOf(
                                    stringResource(R.string.diag_filter_all),
                                    stringResource(R.string.notification_sent),
                                    stringResource(R.string.notification_not_sent),
                                ),
                                selectedIndex = filter.ordinal,
                                onSelect = { filter = NotificationFilter.entries[it] },
                            )
                        }
                    }
                }
                if (filtered.isEmpty()) {
                    item(key = "empty") {
                        DiagnosticsEmptyCard(
                            text = stringResource(
                                if (records.isEmpty()) R.string.notification_empty else R.string.diag_filter_empty,
                            ),
                        )
                    }
                } else {
                    item(key = "list-title") {
                        SmallTitle(text = stringResource(R.string.notification_list_title, filtered.size))
                    }
                    itemsIndexed(
                        items = filtered,
                        key = { index, item -> "${item.at}-${item.messageId}-$index" },
                    ) { _, record ->
                        NotificationRecordCard(
                            record = record,
                            timeText = formatTime(record.at),
                            onClick = { selectedRecord = record },
                        )
                    }
                }
                item(key = "bottom-space") { Spacer(Modifier.height(12.dp)) }
            }
        }
    }

    RetainedWindowContent(selectedRecord) { record, show, onDismissFinished ->
        NotificationDetailDialog(
            record = record,
            show = show,
            timeText = formatTime(record.at),
            onClose = { selectedRecord = null },
            onDismissFinished = onDismissFinished,
        )
    }
}

@Composable
internal fun ModuleLogsScreen(
    logs: List<ModuleLogEntry>,
    logFilePath: String?,
    config: ModuleThemeConfig,
    bottomPadding: PaddingValues,
    formatTime: (Long) -> String,
    onExport: () -> Unit,
    onCopy: () -> Unit,
    onClear: () -> Unit,
    onBack: () -> Unit,
) {
    val scrollBehavior = MiuixScrollBehavior()
    val listState = rememberLazyListState()
    val pageBackdrop = rememberLayerBackdrop(backgroundColor = MiuixTheme.colorScheme.surface)
    val supported = isRuntimeShaderSupported()
    val recordBackdrop = config.needsPageBackdrop(supported)
    var filter by remember { mutableStateOf(LogLevelFilter.All) }
    var selectedEntry by remember { mutableStateOf<ModuleLogEntry?>(null) }
    val warnErrorCount = remember(logs) { logs.count { isWarnOrError(it.level) } }
    val filtered = remember(logs, filter) {
        when (filter) {
            LogLevelFilter.All -> logs
            LogLevelFilter.WarningOrError -> logs.filter { isWarnOrError(it.level) }
            LogLevelFilter.Info -> logs.filterNot { isWarnOrError(it.level) }
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        popupHost = {},
        topBar = {
            ModuleTopBar(
                title = stringResource(R.string.module_logs_title),
                scrollBehavior = scrollBehavior,
                config = config,
                backdrop = pageBackdrop,
                isContentScrolled = listState.canScrollBackward,
                navigationIcon = { SubpageBackButton(onClick = onBack) },
                actions = {
                    ModuleLogsTopActions(
                        hasLogs = logs.isNotEmpty(),
                        hasExportable = logs.isNotEmpty() || logFilePath != null,
                        onExport = onExport,
                        onCopy = onCopy,
                        onClear = onClear,
                    )
                },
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
                item(key = "summary") {
                    DiagnosticsOverviewCard(
                        headline = if (logs.isEmpty()) {
                            stringResource(R.string.logs_empty)
                        } else {
                            stringResource(R.string.logs_overview_stats, logs.size, warnErrorCount)
                        },
                        hint = logFilePath?.let { stringResource(R.string.log_file_path, it) }
                            ?: stringResource(R.string.logs_overview_hint),
                    ) {
                        if (logs.isNotEmpty()) {
                            DiagnosticsFilterRow(
                                labels = listOf(
                                    stringResource(R.string.diag_filter_all),
                                    stringResource(R.string.logs_filter_warn_error),
                                    stringResource(R.string.logs_filter_info),
                                ),
                                selectedIndex = filter.ordinal,
                                onSelect = { filter = LogLevelFilter.entries[it] },
                            )
                        }
                    }
                }
                if (filtered.isEmpty()) {
                    item(key = "empty") {
                        DiagnosticsEmptyCard(
                            text = stringResource(
                                if (logs.isEmpty()) R.string.logs_empty else R.string.diag_filter_empty,
                            ),
                        )
                    }
                } else {
                    item(key = "list-title") {
                        SmallTitle(text = stringResource(R.string.logs_list_title, filtered.size))
                    }
                    itemsIndexed(
                        items = filtered,
                        key = { index, item -> "${item.at}-${item.tag}-$index" },
                    ) { _, entry ->
                        ModuleLogCard(
                            entry = entry,
                            timeText = formatTime(entry.at),
                            onClick = { selectedEntry = entry },
                        )
                    }
                }
                item(key = "bottom-space") { Spacer(Modifier.height(12.dp)) }
            }
        }
    }

    RetainedWindowContent(selectedEntry) { entry, show, onDismissFinished ->
        ModuleLogDetailDialog(
            entry = entry,
            show = show,
            timeText = formatTime(entry.at),
            onClose = { selectedEntry = null },
            onDismissFinished = onDismissFinished,
        )
    }
}

@Composable
private fun ModuleLogsTopActions(
    hasLogs: Boolean,
    hasExportable: Boolean,
    onExport: () -> Unit,
    onCopy: () -> Unit,
    onClear: () -> Unit,
) {
    ModuleToolbarAction(
        icon = ModuleActionIcon.Export,
        description = stringResource(R.string.action_export),
        enabled = hasExportable,
        onClick = onExport,
    )
    ModuleToolbarAction(
        icon = ModuleActionIcon.Copy,
        description = stringResource(R.string.action_copy),
        enabled = hasLogs,
        onClick = onCopy,
    )
    ModuleToolbarAction(
        icon = ModuleActionIcon.Delete,
        description = stringResource(R.string.action_clear),
        enabled = hasExportable,
        onClick = onClear,
    )
}

@Composable
private fun NotificationDetailDialog(
    record: NotificationRecord,
    show: Boolean,
    timeText: String,
    onClose: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    AppWindowDialog(
        show = show,
        title = record.title.ifBlank { stringResource(R.string.notification_records_title) },
        onClose = onClose,
        onDismissFinished = onDismissFinished,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "$timeText · ${
                    stringResource(
                        if (record.delivered) R.string.notification_sent else R.string.notification_not_sent,
                    )
                }",
                style = MiuixTheme.textStyles.footnote1,
                color = if (record.delivered) DiagStatusGreen else DiagStatusAmber,
            )
            if (record.text.isNotBlank()) {
                Text(
                    text = record.text,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurface,
                )
            }
            val meta = buildString {
                if (record.source.isNotBlank()) {
                    append(stringResource(R.string.notification_source_label, record.source))
                }
                if (record.detail.isNotBlank()) {
                    if (isNotEmpty()) append('\n')
                    append(record.detail)
                }
            }
            if (meta.isNotBlank()) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = MiuixTheme.colorScheme.outline.copy(alpha = 0.45f),
                )
                Text(
                    text = meta,
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                )
            }
        }
    }
}

@Composable
private fun ModuleLogDetailDialog(
    entry: ModuleLogEntry,
    show: Boolean,
    timeText: String,
    onClose: () -> Unit,
    onDismissFinished: () -> Unit,
) {
    AppWindowDialog(
        show = show,
        title = "${entry.level}/${entry.tag}",
        onClose = onClose,
        onDismissFinished = onDismissFinished,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = timeText,
                style = MiuixTheme.textStyles.footnote1,
                color = logLevelColor(entry.level),
            )
            Text(
                text = entry.message,
                style = MiuixTheme.textStyles.body2.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                ),
                color = MiuixTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun DiagnosticsOverviewCard(
    headline: String,
    hint: String,
    footer: @Composable () -> Unit = {},
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(top = 6.dp, bottom = 12.dp),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                text = headline,
                style = MiuixTheme.textStyles.headline2,
                fontWeight = FontWeight.Medium,
                color = MiuixTheme.colorScheme.onSurface,
            )
            Text(
                text = hint,
                style = MiuixTheme.textStyles.footnote1,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            footer()
        }
    }
}

@Composable
private fun DiagnosticsFilterRow(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        labels.forEachIndexed { index, label ->
            val selected = index == selectedIndex
            Box(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        if (selected) {
                            MiuixTheme.colorScheme.primary
                        } else {
                            MiuixTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f)
                        },
                    )
                    .clickable { onSelect(index) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    fontSize = 14.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = if (selected) {
                        MiuixTheme.colorScheme.onPrimary
                    } else {
                        MiuixTheme.colorScheme.onSecondaryContainer
                    },
                )
            }
        }
    }
}

@Composable
private fun DiagnosticsEmptyCard(text: String) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 12.dp),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
    ) {
        Text(
            text = text,
            style = MiuixTheme.textStyles.body2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
        )
    }
}

@Composable
private fun NotificationRecordCard(
    record: NotificationRecord,
    timeText: String,
    onClick: () -> Unit,
) {
    val statusColor = if (record.delivered) DiagStatusGreen else DiagStatusAmber
    val statusLabel = stringResource(
        if (record.delivered) R.string.notification_sent else R.string.notification_not_sent,
    )
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 8.dp),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        onClick = onClick,
        showIndication = true,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(statusColor),
                    )
                    Text(
                        text = record.title.ifBlank { statusLabel },
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = statusLabel,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = statusColor,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (record.text.isNotBlank()) {
                Text(
                    text = record.text,
                    style = MiuixTheme.textStyles.body2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val meta = buildString {
                append(timeText)
                if (record.source.isNotBlank()) {
                    append(" · ")
                    append(record.source)
                }
                if (record.detail.isNotBlank()) {
                    append(" · ")
                    append(record.detail)
                }
            }
            Text(
                text = meta,
                fontSize = 11.sp,
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary.copy(alpha = 0.85f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun ModuleLogCard(
    entry: ModuleLogEntry,
    timeText: String,
    onClick: () -> Unit,
) {
    val accent = logLevelColor(entry.level)
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 8.dp),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        onClick = onClick,
        showIndication = true,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(accent.copy(alpha = 0.14f))
                            .padding(horizontal = 7.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = entry.level,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold,
                            fontFamily = FontFamily.Monospace,
                            color = accent,
                        )
                    }
                    Text(
                        text = entry.tag,
                        style = MiuixTheme.textStyles.body1,
                        fontWeight = FontWeight.Medium,
                        color = MiuixTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = timeText,
                    fontSize = 11.5.sp,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Text(
                text = entry.message,
                style = MiuixTheme.textStyles.body2.copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                ),
                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun isWarnOrError(level: String): Boolean {
    val upper = level.uppercase()
    return upper.startsWith("W") || upper.startsWith("E")
}

private fun logLevelColor(level: String): Color = when {
    level.equals("E", ignoreCase = true) || level.startsWith("E", ignoreCase = true) -> DiagStatusRed
    level.equals("W", ignoreCase = true) || level.startsWith("W", ignoreCase = true) -> DiagStatusAmber
    else -> DiagStatusBlue
}

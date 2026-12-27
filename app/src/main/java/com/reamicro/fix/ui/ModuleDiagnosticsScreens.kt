package com.reamicro.fix.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.CapturedAnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.OverscrollEffect
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.itos.coui.effect.couiButtonFeedback
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider as CouiDivider
import com.itos.coui.text.CouiTextKind
import com.itos.coui.text.Text as CouiText
import com.itos.coui.text.rememberCouiTextStyle
import com.itos.coui.theme.CouiTheme
import com.reamicro.fix.R
import com.reamicro.fix.logging.ModuleLogEntry
import com.reamicro.fix.notification.NotificationRecord
import kotlinx.coroutines.delay
import top.yukonga.miuix.kmp.basic.Card
import top.yukonga.miuix.kmp.basic.CardDefaults
import top.yukonga.miuix.kmp.basic.HorizontalDivider
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.blur.Backdrop
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.utils.SinkFeedback
import top.yukonga.miuix.kmp.utils.pressable

private val DiagStatusGreen = Color(0xFF2E9A57)
private val DiagStatusAmber = Color(0xFFD68910)
private val DiagStatusRed = Color(0xFFD03A2B)
private val DiagStatusBlue = Color(0xFF2F7AE5)

@Composable
private fun warningColor(): Color = when {
    !isModuleCouiStyle() -> DiagStatusAmber
    CouiTheme.isDark -> Color(0xFFFFB74D)
    else -> Color(0xFFA05A00)
}

@Composable
private fun deliveryColor(delivered: Boolean): Color = when {
    !delivered -> warningColor()
    !isModuleCouiStyle() -> DiagStatusGreen
    CouiTheme.isDark -> Color(0xFF65CE8D)
    else -> Color(0xFF207746)
}

private enum class NotificationFilter { All, Sent, Unsent }

private enum class LogLevelFilter { All, WarningOrError, Info }

internal data class DiagnosticsRow<T>(val key: String, val item: T)

internal fun notificationRecordRows(records: List<NotificationRecord>): List<DiagnosticsRow<NotificationRecord>> {
    val occurrences = mutableMapOf<String, Int>()
    return records.map { record ->
        val identity = "${record.at}:${record.messageId}:${record.title}:${record.result}:${record.source}:${record.delivered}"
        val occurrence = occurrences.getOrDefault(identity, 0)
        occurrences[identity] = occurrence + 1
        DiagnosticsRow("$identity:$occurrence", record)
    }
}

internal fun moduleLogRows(logs: List<ModuleLogEntry>): List<DiagnosticsRow<ModuleLogEntry>> {
    val occurrences = mutableMapOf<String, Int>()
    return logs.map { entry ->
        val identity = "${entry.at}:${entry.level}:${entry.tag}:${entry.message}"
        val occurrence = occurrences.getOrDefault(identity, 0)
        occurrences[identity] = occurrence + 1
        DiagnosticsRow("$identity:$occurrence", entry)
    }
}

/** Fills every contiguous key between the first and last selected row in [visibleKeys]. */
internal fun fillDiagnosticsSelectionRange(
    visibleKeys: List<String>,
    selectedKeys: Set<String>,
): Set<String> {
    val first = visibleKeys.indexOfFirst { it in selectedKeys }
    val last = visibleKeys.indexOfLast { it in selectedKeys }
    if (first < 0 || last <= first) return selectedKeys
    return selectedKeys + visibleKeys.subList(first, last + 1)
}

internal fun hasDiagnosticsSelectionRangeGap(
    visibleKeys: List<String>,
    selectedKeys: Set<String>,
): Boolean {
    val first = visibleKeys.indexOfFirst { it in selectedKeys }
    val last = visibleKeys.indexOfLast { it in selectedKeys }
    if (first < 0 || last <= first) return false
    for (index in first..last) {
        if (visibleKeys[index] !in selectedKeys) return true
    }
    return false
}

private class DiagnosticsSelectionState<T>(
    val rows: List<DiagnosticsRow<T>>,
    val selecting: Boolean,
    val selectedKeys: Set<String>,
    val confirmDelete: Boolean,
    val deletingKeys: Set<String>,
    val exitingKeys: Set<String>,
    val enterSelection: () -> Unit,
    val enterWithKey: (String) -> Unit,
    val toggleKey: (String) -> Unit,
    val setKeys: (Set<String>) -> Unit,
    val toggleSelectAll: (List<String>) -> Unit,
    val requestDelete: () -> Unit,
    val cancelDelete: () -> Unit,
    val confirmDeletion: () -> Unit,
    val exitSelection: () -> Unit,
) {
    val deleting: Boolean get() = deletingKeys.isNotEmpty()
}

@Composable
private fun <T> rememberDiagnosticsSelectionState(
    filteredRows: List<DiagnosticsRow<T>>,
    onDeleteSelected: (List<T>) -> Unit,
): DiagnosticsSelectionState<T> {
    val haptic = LocalHapticFeedback.current
    var selecting by remember { mutableStateOf(false) }
    var rawSelectedKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var confirmDelete by remember { mutableStateOf(false) }
    var deletingKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var exitingKeys by remember { mutableStateOf<Set<String>>(emptySet()) }
    var exitRows by remember { mutableStateOf<List<DiagnosticsRow<T>>?>(null) }
    val rows = exitRows ?: filteredRows
    val visibleKeySet = remember(rows) { rows.mapTo(mutableSetOf()) { it.key } }
    val deleting = deletingKeys.isNotEmpty()
    val effectiveSelectedKeys = remember(rawSelectedKeys, visibleKeySet) { rawSelectedKeys.intersect(visibleKeySet) }

    fun exit() {
        selecting = false
        rawSelectedKeys = emptySet()
        confirmDelete = false
    }

    BackHandler(enabled = selecting && !deleting && !confirmDelete) { exit() }

    LaunchedEffect(deletingKeys) {
        val toDelete = deletingKeys
        if (toDelete.isNotEmpty()) {
            delay(140)
            exitingKeys = toDelete
            delay(280)
            exitRows = null
            deletingKeys = emptySet()
            exitingKeys = emptySet()
            exit()
        }
    }

    return DiagnosticsSelectionState(
        rows = rows,
        selecting = selecting,
        selectedKeys = effectiveSelectedKeys,
        confirmDelete = confirmDelete,
        deletingKeys = deletingKeys,
        exitingKeys = exitingKeys,
        enterSelection = { if (!deleting) selecting = true },
        enterWithKey = { key ->
            if (!deleting) {
                selecting = true
                rawSelectedKeys = effectiveSelectedKeys + key
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            }
        },
        toggleKey = { key ->
            if (!deleting) {
                rawSelectedKeys = if (key in effectiveSelectedKeys) effectiveSelectedKeys - key else effectiveSelectedKeys + key
            }
        },
        setKeys = { keys -> if (!deleting) rawSelectedKeys = keys },
        toggleSelectAll = { visibleKeys ->
            if (!deleting) {
                rawSelectedKeys = if (effectiveSelectedKeys.size == visibleKeys.size) emptySet()
                else visibleKeys.toCollection(linkedSetOf())
            }
        },
        requestDelete = { if (effectiveSelectedKeys.isNotEmpty() && !deleting) confirmDelete = true },
        cancelDelete = { if (!deleting) confirmDelete = false },
        confirmDeletion = {
            if (confirmDelete && deletingKeys.isEmpty() && effectiveSelectedKeys.isNotEmpty()) {
                confirmDelete = false
                // Commit now. Only the visual snapshot depends on the composable's lifetime.
                exitRows = rows
                deletingKeys = effectiveSelectedKeys
                onDeleteSelected(rows.filter { it.key in effectiveSelectedKeys }.map { it.item })
            }
        },
        exitSelection = ::exit,
    )
}

@Composable
internal fun NotificationRecordsScreen(
    records: List<NotificationRecord>,
    config: ModuleThemeConfig,
    bottomPadding: PaddingValues,
    formatTime: (Long) -> String,
    onDeleteSelected: (List<NotificationRecord>) -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberLazyListState()
    val surfaceBackdrop = rememberLayerBackdrop(backgroundColor = modulePageBackgroundColor())
    val glassActive = !config.useCouiStyle && config.active.blurEnabled && isRuntimeShaderSupported()

    var filter by remember { mutableStateOf(NotificationFilter.All) }
    var selectedRecord by remember { mutableStateOf<NotificationRecord?>(null) }

    val allRows = remember(records) { notificationRecordRows(records) }
    val deliveredCount = remember(records) { records.count { it.delivered } }
    val filteredRows = remember(allRows, filter) {
        when (filter) {
            NotificationFilter.All -> allRows
            NotificationFilter.Sent -> allRows.filter { it.item.delivered }
            NotificationFilter.Unsent -> allRows.filterNot { it.item.delivered }
        }
    }
    val selection = rememberDiagnosticsSelectionState(filteredRows, onDeleteSelected)
    val visibleKeys = remember(selection.rows) { selection.rows.map { it.key } }

    ModulePageScaffold(
        title = diagnosticsTopBarTitle(stringResource(R.string.notification_records_title), selection),
        config = config,
        bottomPadding = bottomPadding,
        listState = listState,
        navigationIcon = { DiagnosticsNavigationIcon(selection, onBack) },
        actions = {
            DiagnosticsTopBarActions(
                selection = selection,
                visibleKeys = visibleKeys,
                normalActions = {
                    ModuleToolbarAction(
                        icon = ModuleActionIcon.Delete,
                        description = stringResource(R.string.diag_select_enter),
                        enabled = filteredRows.isNotEmpty() && !selection.deleting,
                        onClick = selection.enterSelection,
                    )
                },
            )
        },
        selectionToolbarVisible = selection.selecting,
        selectionToolbar = {
            ModuleSelectionDeleteBar(
                canDelete = selection.selectedKeys.isNotEmpty() && !selection.deleting,
                onDelete = selection.requestDelete,
            )
        },
    ) { listPadding, listModifier, overscrollEffect ->
        DiagnosticsGlassSurface(listModifier, surfaceBackdrop, glassActive) {
            NotificationRecordsList(
                listState = listState,
                overscrollEffect = overscrollEffect,
                contentPadding = listPadding,
                totalCount = records.size,
                deliveredCount = deliveredCount,
                filter = filter,
                filteredRows = selection.rows,
                selection = selection,
                surfaceBackdrop = surfaceBackdrop,
                glassActive = glassActive,
                formatTime = formatTime,
                onSelectFilter = {
                    if (!selection.deleting) {
                        filter = it
                        selection.setKeys(emptySet())
                    }
                },
                onInspectRecord = { selectedRecord = it },
            )
        }
    }

    DiagnosticsDeleteDialog(
        show = selection.confirmDelete,
        title = stringResource(R.string.notification_delete_title),
        message = pluralStringResource(R.plurals.notification_delete_confirm, selection.selectedKeys.size, selection.selectedKeys.size),
        selection = selection,
    )

    RetainedWindowContent(selectedRecord) { record, show, onDismissFinished ->
        NotificationDetailDialog(record, show, formatTime(record.at), { selectedRecord = null }, onDismissFinished)
    }
}

@Composable
private fun NotificationRecordsList(
    listState: androidx.compose.foundation.lazy.LazyListState,
    overscrollEffect: OverscrollEffect?,
    contentPadding: PaddingValues,
    totalCount: Int,
    deliveredCount: Int,
    filter: NotificationFilter,
    filteredRows: List<DiagnosticsRow<NotificationRecord>>,
    selection: DiagnosticsSelectionState<NotificationRecord>,
    surfaceBackdrop: Backdrop,
    glassActive: Boolean,
    formatTime: (Long) -> String,
    onSelectFilter: (NotificationFilter) -> Unit,
    onInspectRecord: (NotificationRecord) -> Unit,
) {
    val selectionProgress by rememberSelectionModeProgress(selecting = selection.selecting)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        overscrollEffect = overscrollEffect,
        contentPadding = contentPadding,
    ) {
        item(key = "summary") {
            DiagnosticsOverviewCard(
                headline = if (totalCount == 0) {
                    stringResource(R.string.notification_empty)
                } else {
                    stringResource(R.string.notification_overview_stats, totalCount, deliveredCount, totalCount - deliveredCount)
                },
                hint = stringResource(R.string.notification_overview_hint),
            ) {
                if (totalCount > 0) {
                    DiagnosticsFilterRow(
                        labels = listOf(
                            stringResource(R.string.diag_filter_all),
                            stringResource(R.string.notification_sent),
                            stringResource(R.string.notification_not_sent),
                        ),
                        selectedIndex = filter.ordinal,
                        surfaceBackdrop = surfaceBackdrop,
                        glassActive = glassActive,
                        onSelect = { onSelectFilter(NotificationFilter.entries[it]) },
                    )
                }
            }
        }
        if (filteredRows.isEmpty()) {
            item(key = "empty") {
                DiagnosticsEmptyCard(
                    text = stringResource(if (totalCount == 0) R.string.notification_empty else R.string.diag_filter_empty),
                )
            }
        } else {
            item(key = "list-title") {
                GroupTitle(stringResource(R.string.notification_list_title, filteredRows.size))
            }
            items(items = filteredRows, key = { it.key }, contentType = { "notif-record" }) { row ->
                CapturedAnimatedVisibility(
                    visible = row.key !in selection.exitingKeys,
                    modifier = if (selection.deleting) Modifier else Modifier.animateItem(),
                    exit = fadeOut(tween(220)) + shrinkVertically(tween(260)),
                ) {
                    NotificationRecordCard(
                        record = row.item,
                        timeText = formatTime(row.item.at),
                        selecting = selection.selecting,
                        selectionProgress = { selectionProgress },
                        selected = row.key in selection.selectedKeys,
                        deleting = row.key in selection.deletingKeys,
                        enabled = !selection.deleting,
                        onClick = {
                            if (!selection.deleting) {
                                if (selection.selecting) selection.toggleKey(row.key) else onInspectRecord(row.item)
                            }
                        },
                        onLongPress = { selection.enterWithKey(row.key) },
                        onToggle = { selection.toggleKey(row.key) },
                    )
                }
            }
        }
        item(key = "bottom-space") { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
internal fun ModuleLogsScreen(
    logs: List<ModuleLogEntry>,
    logFilePath: String?,
    config: ModuleThemeConfig,
    bottomPadding: PaddingValues,
    formatTime: (Long) -> String,
    onExport: (List<ModuleLogEntry>?) -> Unit,
    onCopy: (List<ModuleLogEntry>?) -> Unit,
    onDeleteSelected: (List<ModuleLogEntry>) -> Unit,
    onBack: () -> Unit,
) {
    val listState = rememberLazyListState()
    val surfaceBackdrop = rememberLayerBackdrop(backgroundColor = modulePageBackgroundColor())
    val glassActive = !config.useCouiStyle && config.active.blurEnabled && isRuntimeShaderSupported()

    var filter by remember { mutableStateOf(LogLevelFilter.All) }
    var selectedEntry by remember { mutableStateOf<ModuleLogEntry?>(null) }

    val allRows = remember(logs) { moduleLogRows(logs) }
    val warnErrorCount = remember(logs) { logs.count { isWarnOrError(it.level) } }
    val filteredRows = remember(allRows, filter) {
        when (filter) {
            LogLevelFilter.All -> allRows
            LogLevelFilter.WarningOrError -> allRows.filter { isWarnOrError(it.item.level) }
            LogLevelFilter.Info -> allRows.filterNot { isWarnOrError(it.item.level) }
        }
    }
    val selection = rememberDiagnosticsSelectionState(filteredRows, onDeleteSelected)
    val visibleKeys = remember(selection.rows) { selection.rows.map { it.key } }
    val selectedEntries = remember(filteredRows, selection.selectedKeys) {
        filteredRows.filter { it.key in selection.selectedKeys }.map { it.item }
    }

    ModulePageScaffold(
        title = diagnosticsTopBarTitle(stringResource(R.string.module_logs_title), selection),
        config = config,
        bottomPadding = bottomPadding,
        listState = listState,
        navigationIcon = { DiagnosticsNavigationIcon(selection, onBack) },
        actions = {
            DiagnosticsTopBarActions(
                selection = selection,
                visibleKeys = visibleKeys,
                normalActions = {
                    ModuleLogsTopActions(
                        hasLogs = logs.isNotEmpty(),
                        hasExportable = logs.isNotEmpty() || logFilePath != null,
                        onExport = { onExport(if (filter == LogLevelFilter.All) null else filteredRows.map { it.item }) },
                        onCopy = { onCopy(if (filter == LogLevelFilter.All) null else filteredRows.map { it.item }) },
                        onEnterSelection = selection.enterSelection,
                    )
                },
                selectionLeadingActions = {
                    val canActOnSelection = selectedEntries.isNotEmpty() && !selection.deleting
                    ModuleToolbarAction(
                        icon = ModuleActionIcon.Export,
                        description = stringResource(R.string.action_export),
                        enabled = canActOnSelection,
                        onClick = { onExport(selectedEntries) },
                    )
                    ModuleToolbarAction(
                        icon = ModuleActionIcon.Copy,
                        description = stringResource(R.string.action_copy),
                        enabled = canActOnSelection,
                        onClick = {
                            onCopy(selectedEntries)
                            selection.exitSelection()
                        },
                    )
                },
            )
        },
        selectionToolbarVisible = selection.selecting,
        selectionToolbar = {
            ModuleSelectionDeleteBar(
                canDelete = selection.selectedKeys.isNotEmpty() && !selection.deleting,
                onDelete = selection.requestDelete,
            )
        },
    ) { listPadding, listModifier, overscrollEffect ->
        DiagnosticsGlassSurface(listModifier, surfaceBackdrop, glassActive) {
            ModuleLogsList(
                listState = listState,
                overscrollEffect = overscrollEffect,
                contentPadding = listPadding,
                totalCount = logs.size,
                warnErrorCount = warnErrorCount,
                logFilePath = logFilePath,
                filter = filter,
                filteredRows = selection.rows,
                selection = selection,
                surfaceBackdrop = surfaceBackdrop,
                glassActive = glassActive,
                formatTime = formatTime,
                onSelectFilter = {
                    if (!selection.deleting) {
                        filter = it
                        selection.setKeys(emptySet())
                    }
                },
                onInspectEntry = { selectedEntry = it },
            )
        }
    }

    DiagnosticsDeleteDialog(
        show = selection.confirmDelete,
        title = stringResource(R.string.logs_delete_title),
        message = pluralStringResource(R.plurals.logs_delete_confirm, selection.selectedKeys.size, selection.selectedKeys.size),
        selection = selection,
    )

    RetainedWindowContent(selectedEntry) { entry, show, onDismissFinished ->
        ModuleLogDetailDialog(entry, show, formatTime(entry.at), { selectedEntry = null }, onDismissFinished)
    }
}

@Composable
private fun ModuleLogsList(
    listState: androidx.compose.foundation.lazy.LazyListState,
    overscrollEffect: OverscrollEffect?,
    contentPadding: PaddingValues,
    totalCount: Int,
    warnErrorCount: Int,
    logFilePath: String?,
    filter: LogLevelFilter,
    filteredRows: List<DiagnosticsRow<ModuleLogEntry>>,
    selection: DiagnosticsSelectionState<ModuleLogEntry>,
    surfaceBackdrop: Backdrop,
    glassActive: Boolean,
    formatTime: (Long) -> String,
    onSelectFilter: (LogLevelFilter) -> Unit,
    onInspectEntry: (ModuleLogEntry) -> Unit,
) {
    val selectionProgress by rememberSelectionModeProgress(selecting = selection.selecting)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxWidth(),
        overscrollEffect = overscrollEffect,
        contentPadding = contentPadding,
    ) {
        item(key = "summary") {
            DiagnosticsOverviewCard(
                headline = if (totalCount == 0) {
                    stringResource(R.string.logs_empty)
                } else {
                    stringResource(R.string.logs_overview_stats, totalCount, warnErrorCount)
                },
                hint = logFilePath?.let { stringResource(R.string.log_file_path, it) }
                    ?: stringResource(R.string.logs_overview_hint),
            ) {
                if (totalCount > 0) {
                    DiagnosticsFilterRow(
                        labels = listOf(
                            stringResource(R.string.diag_filter_all),
                            stringResource(R.string.logs_filter_warn_error),
                            stringResource(R.string.logs_filter_info),
                        ),
                        selectedIndex = filter.ordinal,
                        surfaceBackdrop = surfaceBackdrop,
                        glassActive = glassActive,
                        onSelect = { onSelectFilter(LogLevelFilter.entries[it]) },
                    )
                }
            }
        }
        if (filteredRows.isEmpty()) {
            item(key = "empty") {
                DiagnosticsEmptyCard(
                    text = stringResource(if (totalCount == 0) R.string.logs_empty else R.string.diag_filter_empty),
                )
            }
        } else {
            item(key = "list-title") {
                GroupTitle(stringResource(R.string.logs_list_title, filteredRows.size))
            }
            items(items = filteredRows, key = { it.key }, contentType = { "module-log" }) { row ->
                CapturedAnimatedVisibility(
                    visible = row.key !in selection.exitingKeys,
                    modifier = if (selection.deleting) Modifier else Modifier.animateItem(),
                    exit = fadeOut(tween(220)) + shrinkVertically(tween(260)),
                ) {
                    ModuleLogCard(
                        entry = row.item,
                        timeText = formatTime(row.item.at),
                        selecting = selection.selecting,
                        selectionProgress = { selectionProgress },
                        selected = row.key in selection.selectedKeys,
                        deleting = row.key in selection.deletingKeys,
                        enabled = !selection.deleting,
                        onClick = {
                            if (!selection.deleting) {
                                if (selection.selecting) selection.toggleKey(row.key) else onInspectEntry(row.item)
                            }
                        },
                        onLongPress = { selection.enterWithKey(row.key) },
                        onToggle = { selection.toggleKey(row.key) },
                    )
                }
            }
        }
        item(key = "bottom-space") {
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun DiagnosticsDeleteDialog(
    show: Boolean,
    title: String,
    message: String,
    selection: DiagnosticsSelectionState<*>,
) {
    AppWindowDialog(
        show = show,
        title = title,
        onClose = selection.cancelDelete,
        primaryLabel = stringResource(R.string.accounts_delete_action),
        onPrimary = selection.confirmDeletion,
        primaryEnabled = selection.selectedKeys.isNotEmpty() && !selection.deleting,
        dangerous = true,
        dismissEnabled = !selection.deleting,
    ) {
        Text(message, style = moduleBodyTextStyle(), color = moduleOnSurfaceColor())
    }
}

@Composable
private fun diagnosticsTopBarTitle(
    defaultTitle: String,
    selection: DiagnosticsSelectionState<*>,
): String = if (selection.selecting) {
    val selectedCount = selection.selectedKeys.size
    pluralStringResource(R.plurals.records_selected_count, selectedCount, selectedCount)
} else {
    defaultTitle
}

@Composable
private fun DiagnosticsNavigationIcon(
    selection: DiagnosticsSelectionState<*>,
    onBack: () -> Unit,
) {
    ModuleSelectionActionSwap(
        selecting = selection.selecting,
        label = "diagSelectionNavIcon",
    ) { selecting ->
        if (selecting) {
            ModuleToolbarAction(
                icon = ModuleActionIcon.Close,
                description = stringResource(R.string.records_selection_exit),
                onClick = selection.exitSelection,
                enabled = !selection.deleting,
            )
        } else {
            SubpageBackButton(onClick = onBack)
        }
    }
}

@Composable
private fun RowScope.DiagnosticsTopBarActions(
    selection: DiagnosticsSelectionState<*>,
    visibleKeys: List<String>,
    normalActions: @Composable RowScope.() -> Unit,
    selectionLeadingActions: @Composable RowScope.() -> Unit = {},
) {
    ModuleSelectionActionSwap(
        selecting = selection.selecting,
        label = "diagSelectionActions",
    ) { selecting ->
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecting) {
                selectionLeadingActions()
                val selectedCount = selection.selectedKeys.size
                val allSelected = visibleKeys.isNotEmpty() && selectedCount == visibleKeys.size
                ModuleToolbarAction(
                    icon = if (allSelected) ModuleActionIcon.Close else ModuleActionIcon.SelectAll,
                    description = stringResource(
                        if (allSelected) R.string.records_deselect_all else R.string.records_select_all,
                    ),
                    onClick = { selection.toggleSelectAll(visibleKeys) },
                    enabled = !selection.deleting,
                )
            } else {
                normalActions()
            }
        }
    }
}

@Composable
private fun ModuleLogsTopActions(
    hasLogs: Boolean,
    hasExportable: Boolean,
    onExport: () -> Unit,
    onCopy: () -> Unit,
    onEnterSelection: () -> Unit,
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
        description = stringResource(R.string.diag_select_enter),
        enabled = hasLogs,
        onClick = onEnterSelection,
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
                style = moduleFieldHintTextStyle(),
                color = deliveryColor(record.delivered),
            )
            if (record.text.isNotBlank()) {
                Text(
                    text = record.text,
                    style = moduleBodyTextStyle(),
                    color = moduleOnSurfaceColor(),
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
                if (isModuleCouiStyle()) {
                    CouiDivider()
                } else {
                    HorizontalDivider(
                        thickness = 0.5.dp,
                        color = MiuixTheme.colorScheme.outline.copy(alpha = 0.45f),
                    )
                }
                Text(
                    text = meta,
                    style = moduleFootnoteTextStyle(),
                    color = moduleSecondaryTextColor(),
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
                style = moduleFieldHintTextStyle(),
                color = logLevelColor(entry.level),
            )
            Text(
                text = entry.message,
                style = moduleBodyTextStyle().copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 19.sp,
                ),
                color = moduleOnSurfaceColor(),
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
    val coui = isModuleCouiStyle()
    val cardMargin = if (coui) CouiPageDefaults.horizontalMargin else 12.dp
    val filterInset = 28.dp - cardMargin
    ModuleCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = cardMargin)
            .padding(top = 6.dp, bottom = if (coui) CouiPageDefaults.groupSpacing else 12.dp),
        insideMargin = PaddingValues(horizontal = filterInset, vertical = 14.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            if (coui) {
                val textModifier = Modifier.padding(horizontal = CouiPageDefaults.rowPadding - filterInset)
                CouiText(
                    text = headline,
                    modifier = textModifier,
                    kind = CouiTextKind.ItemTitle,
                    color = CouiTheme.colorScheme.onSurface,
                )
                CouiText(
                    text = hint,
                    modifier = textModifier,
                    kind = CouiTextKind.ItemSummary,
                    color = CouiTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            } else {
                Text(
                    text = headline,
                    style = MiuixTheme.textStyles.headline2,
                    fontWeight = FontWeight.Medium,
                    color = MiuixTheme.colorScheme.onSurface,
                )
                Text(
                    text = hint,
                    style = moduleFootnoteTextStyle(),
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            footer()
        }
    }
}

@Composable
private fun DiagnosticsGlassSurface(
    modifier: Modifier,
    surfaceBackdrop: top.yukonga.miuix.kmp.blur.LayerBackdrop,
    glassActive: Boolean,
    content: @Composable () -> Unit,
) {
    Box(modifier = modifier) {
        if (glassActive) {
            Box(
                Modifier
                    .matchParentSize()
                    .layerBackdrop(surfaceBackdrop)
                    .background(MiuixTheme.colorScheme.surface),
            )
        }
        content()
    }
}

@Composable
private fun DiagnosticsFilterRow(
    labels: List<String>,
    selectedIndex: Int,
    surfaceBackdrop: Backdrop,
    glassActive: Boolean,
    onSelect: (Int) -> Unit,
) {
    ModuleSegmentedTabRow(
        tabs = labels,
        selectedIndex = selectedIndex,
        onSelect = onSelect,
        backdrop = surfaceBackdrop,
        glassActive = glassActive,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp),
    )
}

@Composable
private fun DiagnosticsEmptyCard(text: String) {
    val coui = isModuleCouiStyle()
    ModuleCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (coui) CouiPageDefaults.horizontalMargin else 12.dp)
            .padding(bottom = if (coui) CouiPageDefaults.groupSpacing else 12.dp),
        insideMargin = PaddingValues(horizontal = 16.dp, vertical = 20.dp),
    ) {
        Text(
            text = text,
            style = moduleBodyTextStyle(),
            color = moduleSecondaryTextColor(),
        )
    }
}

/**
 * Matches `ModuleRecordCard` from RecordsPage across both Miuix and COUI styles.
 */
@Composable
private fun DiagnosticsSelectableCard(
    selecting: Boolean,
    selectionProgress: () -> Float,
    selected: Boolean,
    deleting: Boolean,
    enabled: Boolean,
    enterActionLabel: String,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onToggle: () -> Unit,
    content: @Composable RowScope.(titleColor: Color) -> Unit,
) {
    val coui = isModuleCouiStyle()
    val dangerColor = moduleDangerColor()
    val targetBg = when {
        deleting -> if (coui) dangerColor.copy(alpha = 0.16f) else MiuixTheme.colorScheme.errorContainer
        selected -> moduleSelectionRowColor()
        else -> moduleCardColor()
    }
    val background by animateColorAsState(
        targetValue = targetBg,
        animationSpec = tween(ModuleSelectionMotion.BOTTOM_MENU_FADE_MS),
        label = "diagSelectionSurface",
    )
    val titleColor = if (deleting) {
        if (coui) dangerColor else MiuixTheme.colorScheme.onErrorContainer
    } else {
        moduleOnSurfaceColor()
    }
    val interactions = remember { MutableInteractionSource() }
    val currentClick = rememberUpdatedState(onClick)
    val currentLongPress = rememberUpdatedState(onLongPress)
    val longClickHandler: (() -> Unit)? = if (selecting) null else ({ currentLongPress.value() })
    val semanticsModifier = Modifier.semantics {
        this.selected = selected
        if (!selecting) {
            customActions = listOf(CustomAccessibilityAction(enterActionLabel) {
                currentLongPress.value()
                true
            })
        }
    }

    if (coui) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = CouiPageDefaults.horizontalMargin)
                .padding(bottom = CouiPageDefaults.groupSpacing)
                .then(semanticsModifier)
                .couiButtonFeedback(
                    dark = CouiTheme.isDark,
                    interactionSource = interactions,
                    enabled = enabled,
                    list = true,
                )
                .clip(CouiPageDefaults.shape)
                .background(background)
                .combinedClickable(
                    interactionSource = interactions,
                    indication = null,
                    enabled = enabled,
                    onClick = { currentClick.value() },
                    onLongClick = longClickHandler,
                    hapticFeedbackEnabled = false,
                )
                .padding(horizontal = 16.dp, vertical = 14.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                content(titleColor)
                ModuleSelectionCheckbox(
                    visible = selecting,
                    checked = selected,
                    enabled = enabled,
                    onCheckedChange = { onToggle() },
                    progress = selectionProgress,
                )
            }
        }
        return
    }

    val sink = remember { ModuleJoinedPressIndication(SinkFeedback()) }
    val indication = LocalIndication.current
    val dim = remember(indication) {
        if (indication is IndicationNodeFactory) ModuleJoinedPressIndication(indication) else indication
    }
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .padding(bottom = 8.dp)
            .then(semanticsModifier)
            .pressable(
                interactionSource = interactions,
                indication = sink,
                enabled = enabled,
                delay = null,
            ),
        insideMargin = PaddingValues(0.dp),
        colors = CardDefaults.defaultColors(color = background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    interactionSource = interactions,
                    indication = dim,
                    enabled = enabled,
                    onClick = { currentClick.value() },
                    onLongClick = longClickHandler,
                    hapticFeedbackEnabled = false,
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            content(titleColor)
            ModuleSelectionCheckbox(
                visible = selecting,
                checked = selected,
                enabled = enabled,
                onCheckedChange = { onToggle() },
                progress = selectionProgress,
            )
        }
    }
}

@Composable
private fun NotificationRecordCard(
    record: NotificationRecord,
    timeText: String,
    selecting: Boolean,
    selectionProgress: () -> Float,
    selected: Boolean,
    deleting: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onToggle: () -> Unit,
) {
    val coui = isModuleCouiStyle()
    val statusColor = deliveryColor(record.delivered)
    val statusLabel = stringResource(
        if (record.delivered) R.string.notification_sent else R.string.notification_not_sent,
    )
    DiagnosticsSelectableCard(
        selecting = selecting,
        selectionProgress = selectionProgress,
        selected = selected,
        deleting = deleting,
        enabled = enabled,
        enterActionLabel = stringResource(R.string.diag_select_enter),
        onClick = onClick,
        onLongPress = onLongPress,
        onToggle = onToggle,
    ) { titleColor ->
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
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
                        style = moduleTitleTextStyle().copy(fontWeight = FontWeight.Medium),
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = statusLabel,
                    style = if (coui) moduleBodyTextStyle() else MiuixTheme.textStyles.main.copy(
                        fontSize = 11.sp, fontWeight = FontWeight.Medium,
                    ),
                    color = statusColor,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            if (record.text.isNotBlank()) {
                Text(
                    text = record.text,
                    style = moduleBodyTextStyle(),
                    color = moduleSecondaryTextColor(),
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
                style = if (coui) moduleFootnoteTextStyle() else MiuixTheme.textStyles.main.copy(fontSize = 11.sp),
                color = if (coui) moduleSecondaryTextColor() else moduleSecondaryTextColor().copy(alpha = 0.85f),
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
    selecting: Boolean,
    selectionProgress: () -> Float,
    selected: Boolean,
    deleting: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    onLongPress: () -> Unit,
    onToggle: () -> Unit,
) {
    val coui = isModuleCouiStyle()
    val accent = logLevelColor(entry.level)
    DiagnosticsSelectableCard(
        selecting = selecting,
        selectionProgress = selectionProgress,
        selected = selected,
        deleting = deleting,
        enabled = enabled,
        enterActionLabel = stringResource(R.string.diag_select_enter),
        onClick = onClick,
        onLongPress = onLongPress,
        onToggle = onToggle,
    ) { titleColor ->
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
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
                            style = if (coui) rememberCouiTextStyle(CouiTextKind.GroupTitle)
                                else MiuixTheme.textStyles.main.copy(fontSize = 11.sp, fontWeight = FontWeight.SemiBold),
                            fontFamily = FontFamily.Monospace,
                            color = accent,
                        )
                    }
                    Text(
                        text = entry.tag,
                        style = moduleTitleTextStyle().copy(fontWeight = FontWeight.Medium),
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Text(
                    text = timeText,
                    style = if (coui) moduleFootnoteTextStyle() else MiuixTheme.textStyles.main.copy(fontSize = 11.5.sp),
                    color = moduleSecondaryTextColor(),
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
            Text(
                text = entry.message,
                style = moduleBodyTextStyle().copy(
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                ),
                color = moduleSecondaryTextColor(),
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

@Composable
private fun logLevelColor(level: String): Color = when {
    level.startsWith("E", ignoreCase = true) -> if (isModuleCouiStyle()) moduleDangerColor() else DiagStatusRed
    level.startsWith("W", ignoreCase = true) -> warningColor()
    isModuleCouiStyle() -> CouiTheme.colorScheme.accentOnSurface
    else -> DiagStatusBlue
}

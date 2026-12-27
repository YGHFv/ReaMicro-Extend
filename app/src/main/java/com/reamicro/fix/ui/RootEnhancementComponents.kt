package com.reamicro.fix.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.itos.coui.layout.CouiPageDefaults
import com.itos.coui.layout.Divider as CouiDivider
import com.reamicro.fix.BuildConfig
import com.reamicro.fix.R
import com.reamicro.fix.cloud.root.RootModuleStatus
import top.yukonga.miuix.kmp.basic.CircularProgressIndicator

internal enum class RootEnhancementAction { ENABLE, DISABLE, UNINSTALL }

@Composable
internal fun RootEnhancementDialog(
    show: Boolean, title: String, onClose: () -> Unit,
    primaryLabel: String? = null, onPrimary: (() -> Unit)? = null,
    primaryEnabled: Boolean = true, dangerous: Boolean = false,
    onDismissFinished: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) = AppWindowDialog(show, title, onClose, primaryLabel, onPrimary, primaryEnabled, dangerous,
    onDismissFinished = onDismissFinished, content = content)

@Composable
internal fun RootEnhancementCard(
    enabled: Boolean, busy: Boolean, status: RootModuleStatus?,
    checking: Boolean, syncing: Boolean, syncedAt: Long, syncError: String,
    onToggle: (Boolean) -> Unit, onInspect: () -> Unit,
    onManage: () -> Unit, onSync: () -> Unit,
) {
    val accessLine = when {
        checking -> stringResource(R.string.execution_status_checking)
        status != null -> stringResource(status.accessResource())
        else -> stringResource(R.string.root_not_checked)
    }
    val switchLabel = stringResource(R.string.root_enable_switch)
    val daemonLine = taskSummary(status, enabled)
    val syncLine = when {
        !enabled -> stringResource(R.string.root_sync_disabled)
        syncing -> stringResource(R.string.root_sync_running)
        syncError.isNotBlank() -> stringResource(R.string.root_sync_failed, syncError)
        syncedAt > 0L -> stringResource(R.string.root_synced_at, formatRootTime(syncedAt))
        status != null && status.checkedAt > 0L -> stringResource(R.string.root_checked_at, formatRootTime(status.checkedAt))
        else -> stringResource(R.string.root_sync_hint)
    }
    val coui = isModuleCouiStyle()
    val indicatorColor = when {
        checking || syncing -> moduleAccentColor()
        syncError.isNotBlank() -> moduleDangerColor()
        status != null && !status.rootAvailable -> moduleDangerColor()
        enabled && status?.daemonRunning == true && !status.stopRequested &&
            status.moduleResource() == R.string.root_module_ready -> moduleAccentColor()
        else -> moduleSecondaryTextColor().copy(alpha = 0.5f)
    }
    ModuleCard(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = if (coui) CouiPageDefaults.horizontalMargin else 12.dp)
            .padding(bottom = if (coui) CouiPageDefaults.groupSpacing else 12.dp),
        insideMargin = PaddingValues(0.dp),
    ) {
        ModuleBasicRow(
            title = stringResource(R.string.root_enable_switch),
            summary = stringResource(if (enabled) R.string.root_enhancement_on_summary else R.string.root_enhancement_off_summary),
            endActions = {
                ModuleSwitch(
                    checked = enabled,
                    modifier = Modifier.semantics { contentDescription = switchLabel },
                    enabled = !busy,
                    onCheckedChange = onToggle,
                )
            },
        )
        if (coui) CouiDivider()
        ModuleArrowPreference(
            title = stringResource(R.string.root_inspect),
            summary = accessLine,
            enabled = !busy,
            endActions = {
                if (checking) {
                    CircularProgressIndicator(size = 16.dp, strokeWidth = 1.8.dp)
                } else {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(indicatorColor),
                    )
                }
            },
            onClick = onInspect,
        )
        if (coui) CouiDivider()
        ModuleArrowPreference(
            title = stringResource(R.string.root_sync),
            summary = if (enabled) "$daemonLine\n$syncLine" else syncLine,
            summaryDanger = syncError.isNotBlank(),
            enabled = enabled && !busy,
            endActions = {
                if (syncing) {
                    CircularProgressIndicator(size = 16.dp, strokeWidth = 1.8.dp)
                }
            },
            onClick = onSync,
        )
        if (coui) CouiDivider()
        ModuleArrowPreference(
            title = stringResource(R.string.root_module_title),
            summary = if (busy && !checking && !syncing) stringResource(R.string.root_module_busy)
            else moduleSummary(status),
            enabled = !busy,
            onClick = onManage,
        )
    }
}

@Composable
internal fun RootModuleDialog(
    show: Boolean, busy: Boolean, status: RootModuleStatus?, lastError: String, customSuPath: String,
    onClose: () -> Unit, onInstall: () -> Unit, onSuPath: () -> Unit, onUninstall: () -> Unit,
) {
    val coui = isModuleCouiStyle()
    RootEnhancementDialog(show, stringResource(R.string.root_module_title), onClose) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            ModuleDialogCard {
                ModuleArrowPreference(
                    title = stringResource(R.string.execution_install_update),
                    summary = stringResource(R.string.root_install_hint), enabled = !busy, onClick = onInstall,
                )
                if (coui) CouiDivider()
                ModuleArrowPreference(
                    title = stringResource(R.string.execution_su_path),
                    summary = customSuPath.takeIf { it.isNotBlank() }
                        ?: status?.access?.executable?.takeIf { it.isNotBlank() }
                        ?: stringResource(R.string.execution_su_path_hint),
                    enabled = !busy, onClick = onSuPath,
                )
                if (coui) CouiDivider()
                ModuleArrowPreference(
                    title = stringResource(R.string.root_uninstall),
                    titleDanger = true,
                    summary = stringResource(R.string.root_uninstall_hint), enabled = !busy, onClick = onUninstall,
                )
            }
            ModuleDialogCard {
                ModuleBasicRow(
                    title = stringResource(R.string.root_versions),
                    summary = if (status != null && status.rootAvailable && status.inspectionComplete)
                        stringResource(R.string.root_version_details,
                            status.installedVersion, status.stagedVersion, BuildConfig.ROOT_MODULE_VERSION_CODE)
                    else stringResource(R.string.root_module_bundled_version, BuildConfig.ROOT_MODULE_VERSION_CODE),
                )
                if (status?.legacyWakeInstalled == true) {
                    if (coui) CouiDivider()
                    ModuleBasicRow(
                        title = stringResource(R.string.root_legacy_title),
                        summary = stringResource(R.string.execution_legacy_cleanup),
                    )
                }
                if (!status?.error.isNullOrBlank()) {
                    if (coui) CouiDivider()
                    ModuleBasicRow(
                        title = stringResource(R.string.root_inspection_detail), summary = status.error,
                    )
                }
                if (lastError.isNotBlank() && lastError != status?.error) {
                    if (coui) CouiDivider()
                    ModuleBasicRow(
                        title = stringResource(R.string.root_last_error), summary = lastError,
                    )
                }
            }
            ModuleDialogCard {
                ModuleBasicRow(title = stringResource(R.string.root_permission_help_title),
                    summary = stringResource(R.string.root_permission_help))
                if (coui) CouiDivider()
                ModuleBasicRow(title = stringResource(R.string.root_module_help_title),
                    summary = stringResource(R.string.root_module_help))
                if (coui) CouiDivider()
                ModuleBasicRow(title = stringResource(R.string.root_scheduler_help_title),
                    summary = stringResource(R.string.root_scheduler_help))
            }
        }
    }
}

private fun formatRootTime(time: Long): String =
    java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.MEDIUM)
        .format(java.util.Date(time))

@Composable
private fun moduleSummary(status: RootModuleStatus?): String = when {
    status == null -> stringResource(R.string.root_module_hint)
    status.moduleResource() == R.string.execution_module_pending &&
        status.stagedVersion in 1 until BuildConfig.ROOT_MODULE_VERSION_CODE ->
        stringResource(R.string.root_staged_older)
    status.moduleResource() == R.string.root_module_ready &&
        status.installedVersion < BuildConfig.ROOT_MODULE_VERSION_CODE ->
        stringResource(R.string.root_module_update_available, BuildConfig.ROOT_MODULE_VERSION_CODE)
    else -> stringResource(status.moduleResource())
}

@Composable
private fun taskSummary(status: RootModuleStatus?, enabled: Boolean): String = when {
    !enabled -> stringResource(R.string.root_tasks_disabled)
    status == null -> stringResource(R.string.root_task_unknown)
    status.daemonActiveDuringUpdate(BuildConfig.ROOT_MODULE_VERSION_CODE) ->
        stringResource(R.string.root_update_still_running)
    status.moduleResource() != R.string.root_module_ready -> stringResource(status.moduleResource())

    else -> {
        val state = status.stateResource(enabled, status.checkedAt)
        when {
            state == R.string.root_wake_scheduled -> stringResource(R.string.root_wake_at, formatRootTime(status.wakeAt))
            (state == R.string.execution_status_running || state == R.string.execution_status_no_heartbeat) &&
                (status.wakeMode == "unavailable" || status.installedVersion < 10) ->
                stringResource(state) + "\n" + stringResource(R.string.root_wake_polling)
            else -> stringResource(state)
        }
    }
}

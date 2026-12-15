package com.reamicro.fix.hook

import android.app.Activity
import android.app.Dialog
import android.os.Looper
import android.widget.Toast
import com.reamicro.fix.core.HostAutoScanner

internal fun ReaMicroSettingsHook.openDexKitScanDialog() {
    val activity = activityProvider() ?: return
    showDexKitDialog(
        activity = activity,
        report = HostAutoScanner.snapshot(),
        onRescan = {
            if (DexKitUpdateScan.requestManualScan(activity)) {
                Toast.makeText(activity, "正在扫描，结果将自动显示", Toast.LENGTH_SHORT).show()
            }
        },
    )
}

internal fun isManualDexKitScanning(): Boolean = DexKitUpdateScan.isManualScanning()

internal fun ReaMicroSettingsHook.showDexKitUpdateDialog(
    activity: Activity,
    reason: String,
    finished: Boolean,
    report: HostAutoScanner.Report?,
    error: String?,
    hostVersion: String? = null,
    onClose: () -> Unit,
): Dialog = showDexKitDialog(activity, report, reason, !finished, error, hostVersion, onClose)

internal fun ReaMicroSettingsHook.buildDexKitScanState(
    activity: Activity,
    report: HostAutoScanner.Report?,
    reason: String? = null,
    scanning: Boolean = false,
    error: String? = null,
    hostVersion: String? = null,
    onClose: (() -> Unit)? = null,
    onRescan: (() -> Unit)? = null,
): HostDexKitScanState {
    val reloadAction: () -> Unit = {
        onClose?.invoke()
        // 宿主弹窗的退出需要一个主线程队列回合，随后再让框架接管重载。
        com.reamicro.fix.reload.ModuleResources.handler(Looper.getMainLooper()).post {
            com.reamicro.fix.reload.HostHotReload.request(activity)
        }
    }
    return HostDexKitScanState(
        scanning = scanning,
        reason = reason,
        report = report,
        error = error,
        resultText = null,
        hostVersion = hostVersion ?: readHostVersionName(activity),
        moduleVersion = moduleBuildVersionLine(),
        onRescan = if (scanning) null else onRescan,
        onReload = if (scanning) null else reloadAction,
        onClose = if (scanning) null else onClose,
    )
}

private fun ReaMicroSettingsHook.showDexKitDialog(
    activity: Activity,
    report: HostAutoScanner.Report?,
    reason: String? = null,
    scanning: Boolean = false,
    error: String? = null,
    hostVersion: String? = null,
    onClose: (() -> Unit)? = null,
    onRescan: (() -> Unit)? = null,
): Dialog {
    val state = buildDexKitScanState(
        activity, report, reason, scanning, error, hostVersion, onClose, onRescan,
    )
    val dialog = HostDexKitScanDialog(activity, state)
    dialog.show()
    return dialog
}

package com.reamicro.fix.hook

import android.app.Activity
import android.app.Dialog
import android.view.Window
import com.reamicro.fix.BuildConfig
import com.reamicro.fix.core.HostAutoScanner
import com.reamicro.fix.xposed.HookRuntime

/** UI 契约先于其余功能查询就绪，扫描窗口直接使用宿主动态主题、字体与居中卡片规范。 */
internal fun showStartupScanProgress(
    activity: Activity,
    result: String? = null,
    reload: (() -> Unit)? = null,
    reason: String? = null,
    report: HostAutoScanner.Report? = null,
    error: String? = null,
    hostVersion: String? = null,
    onClose: (() -> Unit)? = null,
): Dialog {
    check(HostSettingsDialogs.ready && HostThemeColors.applicationSnapshot() != null) {
        "Host application theme is not ready for the scan dialog"
    }
    val state = buildStartupScanState(activity, result, reload, reason, report, error, hostVersion, onClose)
    val dialog = HostDexKitScanDialog(activity, state)
    dialog.show()
    HookRuntime.logAlways("ReaMicro DexKit startup ${if (state.scanning) "progress" else "result"} shown with host theme")
    return dialog
}

internal fun buildStartupScanState(
    activity: Activity,
    result: String? = null,
    reload: (() -> Unit)? = null,
    reason: String? = null,
    report: HostAutoScanner.Report? = null,
    error: String? = null,
    hostVersion: String? = null,
    onClose: (() -> Unit)? = null,
): HostDexKitScanState {
    val scanning = result == null && report == null && error == null
    val moduleVer = ReaMicroSettingsHook.activeInstanceOrNull()?.moduleBuildVersionLine()
        ?: "v${BuildConfig.VERSION_NAME}"
    return HostDexKitScanState(
        scanning = scanning,
        reason = reason,
        report = report,
        error = error,
        resultText = result,
        hostVersion = hostVersion ?: readHostVersionName(activity),
        moduleVersion = moduleVer,
        onRescan = null,
        onReload = reload,
        onClose = onClose,
    )
}

/** 在完整窗口内绘制一次遮罩，系统栏和内容区使用同一层压暗背景。 */
@Suppress("DEPRECATION")
internal fun inheritScanSystemBars(window: Window, activity: Activity) {
    com.reamicro.fix.ui.DialogWindowStyle.apply(
        window, activity.window, com.reamicro.fix.ui.DialogWindowStyle.SCRIM,
    )
}

package com.reamicro.fix.hook

import android.content.SharedPreferences
import com.reamicro.fix.core.HostScanUpdateStamp

internal const val DEXKIT_COMPLETED_UPDATE = "completed_update_v1"
internal const val DEXKIT_ATTEMPTED_UPDATE = "attempted_update_v1"

/** 提示按安装尝试去重；失败记录不代替功能验证，也不清除尚未确认的成功结果。 */
internal fun recordAutomaticAttempt(
    prefs: SharedPreferences,
    current: HostScanUpdateStamp,
    onWriteFailure: () -> Unit,
): HostScanUpdateStamp? {
    val attempted = HostScanUpdateStamp.decode(prefs.getString(DEXKIT_ATTEMPTED_UPDATE, null))
    val completed = HostScanUpdateStamp.decode(prefs.getString(DEXKIT_COMPLETED_UPDATE, null))
    val previous = if (current == attempted || current == completed) current else attempted ?: completed
    if (attempted != current && !prefs.edit().putString(DEXKIT_ATTEMPTED_UPDATE, current.encode()).commit()) {
        onWriteFailure()
    }
    return previous
}

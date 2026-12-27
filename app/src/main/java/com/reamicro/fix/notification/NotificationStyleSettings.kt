package com.reamicro.fix.notification

import android.app.NotificationManager
import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Immutable

internal enum class NotificationStyle(val wireValue: String) {
    STANDARD("standard"),
    LIVE_ACTIVITY("live_activity"),
    MI_ISLAND("mi_island");

    companion object {
        fun fromWireValue(value: String?): NotificationStyle =
            entries.firstOrNull { it.wireValue == value } ?: STANDARD
    }
}

@Immutable
internal data class NotificationStyleConfig(
    val style: NotificationStyle = NotificationStyle.STANDARD,
    val miIslandOuterGlow: Boolean = true,
    val liveActivityDynamicColor: Boolean = true,
    val downloadAutoClearSeconds: Int = DEFAULT_AUTO_CLEAR_SECONDS,
) {
    companion object {
        const val DEFAULT_AUTO_CLEAR_SECONDS = 3
        val AUTO_CLEAR_OPTIONS = listOf(0, 3, 5, 10, 15, 30)
    }
}

@Immutable
internal data class NotificationDeviceCapabilities(
    val sdkInt: Int,
    val focusProtocolVersion: Int,
    val notificationsEnabled: Boolean,
    val promotedNotificationsAllowed: Boolean,
    val focusPermissionGranted: Boolean = false,
) {
    val supportsLiveActivity: Boolean
        get() = sdkInt >= ANDROID_16_API_LEVEL

    val supportsMiIsland: Boolean
        get() = focusProtocolVersion >= HYPEROS_ISLAND_PROTOCOL_VERSION

    val hasAnyEnhancedStyle: Boolean
        get() = supportsLiveActivity || supportsMiIsland

    fun isSupported(style: NotificationStyle): Boolean = when (style) {
        NotificationStyle.STANDARD -> true
        NotificationStyle.LIVE_ACTIVITY -> supportsLiveActivity
        NotificationStyle.MI_ISLAND -> supportsMiIsland
    }

    fun availableStyles(): List<NotificationStyle> = buildList {
        add(NotificationStyle.STANDARD)
        if (supportsLiveActivity) add(NotificationStyle.LIVE_ACTIVITY)
        if (supportsMiIsland) add(NotificationStyle.MI_ISLAND)
    }

    fun resolveEffectiveStyle(requested: NotificationStyle): NotificationStyle =
        if (isSupported(requested)) requested else NotificationStyle.STANDARD

    companion object {
        const val ANDROID_16_API_LEVEL = 36
        const val HYPEROS_ISLAND_PROTOCOL_VERSION = 3
    }
}

internal object NotificationStyleValues {
    const val KEY_STYLE = "notification_style"
    const val KEY_MI_ISLAND_OUTER_GLOW = "mi_island_outer_glow"
    const val KEY_LIVE_ACTIVITY_DYNAMIC_COLOR = "live_activity_dynamic_color"
    const val KEY_DOWNLOAD_AUTO_CLEAR_SECONDS = "download_auto_clear_seconds"

    fun normalizeAutoClearSeconds(seconds: Int): Int =
        if (seconds in NotificationStyleConfig.AUTO_CLEAR_OPTIONS) {
            seconds
        } else {
            NotificationStyleConfig.DEFAULT_AUTO_CLEAR_SECONDS
        }

    fun read(values: Map<String, *>): NotificationStyleConfig = NotificationStyleConfig(
        style = NotificationStyle.fromWireValue(values[KEY_STYLE] as? String),
        miIslandOuterGlow = values[KEY_MI_ISLAND_OUTER_GLOW] as? Boolean ?: true,
        liveActivityDynamicColor = values[KEY_LIVE_ACTIVITY_DYNAMIC_COLOR] as? Boolean ?: true,
        downloadAutoClearSeconds = normalizeAutoClearSeconds(
            (values[KEY_DOWNLOAD_AUTO_CLEAR_SECONDS] as? Number)?.toInt()
                ?: NotificationStyleConfig.DEFAULT_AUTO_CLEAR_SECONDS,
        ),
    )

    fun write(config: NotificationStyleConfig): Map<String, Any> = linkedMapOf(
        KEY_STYLE to config.style.wireValue,
        KEY_MI_ISLAND_OUTER_GLOW to config.miIslandOuterGlow,
        KEY_LIVE_ACTIVITY_DYNAMIC_COLOR to config.liveActivityDynamicColor,
        KEY_DOWNLOAD_AUTO_CLEAR_SECONDS to normalizeAutoClearSeconds(config.downloadAutoClearSeconds),
    )
}

internal object NotificationStyleStore {
    const val PREFS_NAME = "reamicro_notification_style"
    private const val FOCUS_PROTOCOL_SETTING = "notification_focus_protocol"
    private const val LAST_FOCUS_PROTOCOL = "last_focus_protocol"
    private const val MIUI_FOCUS_PUBLIC_URI = "content://miui.statusbar.notification.public"
    private const val METHOD_CAN_SHOW_FOCUS = "canShowFocus"

    fun read(context: Context): NotificationStyleConfig {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return NotificationStyleValues.read(prefs.all)
    }

    fun write(context: Context, config: NotificationStyleConfig) {
        val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val current = prefs.all
        val editor = prefs.edit()
        NotificationStyleValues.write(config).forEach { (key, value) ->
            if (current[key] != value) {
                when (value) {
                    is Boolean -> editor.putBoolean(key, value)
                    is Int -> editor.putInt(key, value)
                    is String -> editor.putString(key, value)
                }
            }
        }
        editor.apply()
    }

    fun inspectCapabilities(context: Context): NotificationDeviceCapabilities {
        val app = context.applicationContext
        val manager = app.getSystemService(NotificationManager::class.java)
        val focusProtocol = focusProtocolVersion(app)
        val notificationsEnabled = CloudTaskNotifications.hasPermission(app) &&
            (manager?.areNotificationsEnabled() == true)
        val promotedAllowed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            runCatching { manager?.canPostPromotedNotifications() == true }.getOrDefault(false)
        } else {
            false
        }
        val focusGranted = if (focusProtocol > 0) {
            queryMiuiFocusPermission(app)
        } else {
            false
        }
        return NotificationDeviceCapabilities(
            sdkInt = Build.VERSION.SDK_INT,
            focusProtocolVersion = focusProtocol,
            notificationsEnabled = notificationsEnabled,
            promotedNotificationsAllowed = promotedAllowed,
            focusPermissionGranted = focusGranted,
        )
    }

    /** Official Xiaomi HyperOS check (`pId=2146` Q&A #3.1) for per-app Focus / Super Island permission. */
    private fun queryMiuiFocusPermission(context: Context): Boolean = runCatching {
        val uri = android.net.Uri.parse(MIUI_FOCUS_PUBLIC_URI)
        val extras = android.os.Bundle().apply { putString("package", context.packageName) }
        context.contentResolver.call(uri, METHOD_CAN_SHOW_FOCUS, null, extras)
            ?.getBoolean(METHOD_CAN_SHOW_FOCUS, false) == true
    }.getOrDefault(false)

    private fun focusProtocolVersion(context: Context): Int {
        // SystemUI publishes the protocol during startup and user switches. A missing value can be temporary.
        val protocol = try {
            Settings.System.getInt(context.contentResolver, FOCUS_PROTOCOL_SETTING, -1)
        } catch (_: RuntimeException) {
            -1
        }
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val previous = prefs.getInt(LAST_FOCUS_PROTOCOL, 0)
        if (protocol < 0) return previous
        if (protocol != previous) prefs.edit().putInt(LAST_FOCUS_PROTOCOL, protocol).apply()
        return protocol
    }

    fun readForDelivery(context: Context): NotificationStyleConfig {
        val config = read(context)
        val style = resolveEffectiveStyle(context, config)
        return if (style == config.style) config else config.copy(style = style)
    }

    fun resolveEffectiveStyle(context: Context, config: NotificationStyleConfig = read(context)): NotificationStyle =
        resolveEffectiveStyle(config.style, Build.VERSION.SDK_INT) { focusProtocolVersion(context.applicationContext) }

    internal fun resolveEffectiveStyle(
        requested: NotificationStyle,
        sdkInt: Int,
        focusProtocolVersion: () -> Int,
    ): NotificationStyle = when (requested) {
        NotificationStyle.STANDARD -> NotificationStyle.STANDARD
        NotificationStyle.LIVE_ACTIVITY -> if (sdkInt >= NotificationDeviceCapabilities.ANDROID_16_API_LEVEL) {
            NotificationStyle.LIVE_ACTIVITY
        } else {
            NotificationStyle.STANDARD
        }
        NotificationStyle.MI_ISLAND -> if (focusProtocolVersion() >= NotificationDeviceCapabilities.HYPEROS_ISLAND_PROTOCOL_VERSION) {
            NotificationStyle.MI_ISLAND
        } else {
            NotificationStyle.STANDARD
        }
    }
}

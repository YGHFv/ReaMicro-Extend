package com.reamicro.fix.ui

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

internal object ModuleLauncherIcons {
    const val UI_PREFS = "reamicro_module_ui"
    private const val KEY_HIDE_LAUNCHER_ICON = "hideLauncherIcon"
    private const val KEY_LAUNCHER_ICON_STYLE = "launcherIconStyle"
    private const val KEY_LAUNCHER_ICON_PENDING = "launcherIconPending"
    private const val KEY_LAUNCHER_ICON_PENDING_HIDDEN = "launcherIconPendingHidden"

    private var instance: LauncherIconWriter? = null

    @Synchronized
    fun writer(context: Context): LauncherIconWriter = instance ?: run {
        val app = context.applicationContext
        LauncherIconWriter(
            LauncherIconController(ModuleIconStyle.aliases(), ModuleIconStyle.androidComponents(app), preferences(app)),
            CoroutineScope(SupervisorJob() + Dispatchers.IO),
        ).also { instance = it }
    }

    fun readChoice(context: Context): LauncherIconChoice = preferences(context).read().let { it.pending ?: it.confirmed }

    private fun preferences(context: Context): LauncherIconPreferences {
        val prefs = context.getSharedPreferences(UI_PREFS, Context.MODE_PRIVATE)
        return object : LauncherIconPreferences {
            override fun read(): LauncherIconRecord {
                // Read one snapshot while the process-owned writer may be committing another choice.
                val saved = prefs.all
                val confirmed = LauncherIconChoice(
                    ModuleIconStyle.fromKey(saved[KEY_LAUNCHER_ICON_STYLE] as? String).key,
                    saved[KEY_HIDE_LAUNCHER_ICON] as? Boolean ?: false,
                )
                val pending = (saved[KEY_LAUNCHER_ICON_PENDING] as? String)?.let {
                    LauncherIconChoice(ModuleIconStyle.fromKey(it).key, saved[KEY_LAUNCHER_ICON_PENDING_HIDDEN] as? Boolean ?: false)
                }
                return LauncherIconRecord(confirmed, pending, saved.containsKey(KEY_LAUNCHER_ICON_STYLE) || confirmed.hidden)
            }

            override fun write(record: LauncherIconRecord): Boolean = prefs.edit()
                .putString(KEY_LAUNCHER_ICON_STYLE, record.confirmed.key)
                .putBoolean(KEY_HIDE_LAUNCHER_ICON, record.confirmed.hidden)
                .apply {
                    if (record.pending == null) {
                        remove(KEY_LAUNCHER_ICON_PENDING)
                        remove(KEY_LAUNCHER_ICON_PENDING_HIDDEN)
                    } else {
                        putString(KEY_LAUNCHER_ICON_PENDING, record.pending.key)
                        putBoolean(KEY_LAUNCHER_ICON_PENDING_HIDDEN, record.pending.hidden)
                    }
                }.commit()
        }
    }
}

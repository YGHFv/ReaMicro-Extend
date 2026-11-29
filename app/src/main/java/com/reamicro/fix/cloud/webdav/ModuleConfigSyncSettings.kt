package com.reamicro.fix.cloud.webdav

import android.content.Context
import com.reamicro.fix.settings.commitChecked

internal class ModuleConfigSyncSettings(context: Context) {
    private val prefs = context.getSharedPreferences(ModuleConfigPolicy.PREFS, Context.MODE_PRIVATE)
    val enabled get() = prefs.getBoolean("enabled", false)
    val backupOnly get() = prefs.getBoolean("backup_only", false)
    val skipOnlineBooks get() = prefs.getBoolean("skip_online_books", false)
    val onlineProgressOnly get() = prefs.getBoolean("online_progress_only", false)
    val scopes: Set<ModuleConfigScope> get() {
        val names = prefs.getStringSet("scopes", ModuleConfigScope.entries.map { it.name }.toSet()).orEmpty()
        return ModuleConfigScope.entries.filterTo(linkedSetOf()) { it.name in names }
    }
    fun setEnabled(value: Boolean) = prefs.commitChecked("enabled" to value)
    fun setBackupOnly(value: Boolean) = prefs.commitChecked("backup_only" to value)
    fun setSkipOnlineBooks(value: Boolean) = prefs.commitChecked("skip_online_books" to value)
    fun setOnlineProgressOnly(value: Boolean) = prefs.commitChecked("online_progress_only" to value)
    fun setScope(scope: ModuleConfigScope, enabled: Boolean) = synchronized(prefs) {
        val selected = scopes.toMutableSet()
        if (enabled) selected += scope else selected -= scope
        prefs.commitChecked("scopes" to selected.map { it.name }.toSet())
    }
}

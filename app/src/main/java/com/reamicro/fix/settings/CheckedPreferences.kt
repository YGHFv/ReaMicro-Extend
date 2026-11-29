package com.reamicro.fix.settings

import android.content.SharedPreferences

internal fun SharedPreferences.commitChecked(vararg changes: Pair<String, Any>) {
    synchronized(this) {
        val stored = all
        val previous = changes.associate { (key, _) -> key to stored[key] }
        val editor = edit()
        changes.forEach { (key, value) -> editor.putStoredValue(key, value) }
        try {
            check(editor.commit()) { "设置保存失败" }
        } catch (error: Exception) {
            runCatching {
                val rollback = edit()
                previous.forEach { (key, value) -> rollback.putStoredValue(key, value) }
                check(rollback.commit()) { "设置回滚失败" }
            }.onFailure { if (it !== error) error.addSuppressed(it) }
            throw error
        }
    }
}

internal fun SharedPreferences.Editor.putStoredValue(key: String, value: Any?) {
    when (value) {
        null -> remove(key)
        is Boolean -> putBoolean(key, value)
        is Int -> putInt(key, value)
        is Long -> putLong(key, value)
        is Float -> putFloat(key, value)
        is String -> putString(key, value)
        is Set<*> -> putStringSet(key, value.filterIsInstance<String>().toSet())
        else -> error("不支持的配置类型")
    }
}

package com.reamicro.fix.ui

import android.content.SharedPreferences

internal class ModuleThemePreferences(private val preferences: SharedPreferences) {
    fun read(): ModuleThemeConfig {
        val current = preferences.all
        val config = ModuleThemeValues.read(current)
        val legacyBottomBar = ModuleThemeValues.LEGACY_FLOATING_NAVIGATION in current ||
            current[ModuleThemeValues.BOTTOM_BAR_STYLE] == ModuleThemeValues.LEGACY_LIQUID_STYLE
        val legacyGlass = ModuleThemeValues.LEGACY_GLASS in current
        val legacyBlur = ModuleThemeValues.LEGACY_PROGRESSIVE_BLUR in current
        if (legacyBottomBar || legacyGlass || legacyBlur) {
            // Store migrated values under their current keys and drop the retired ones.
            val editor = preferences.edit()
            if (legacyBottomBar) {
                editor.putString(ModuleThemeValues.BOTTOM_BAR_STYLE, config.active.bottomBarStyle.name)
                    .remove(ModuleThemeValues.LEGACY_FLOATING_NAVIGATION)
            }
            if (legacyGlass) {
                editor.putString(ModuleThemeValues.TOP_BAR_STYLE, config.active.topBarStyle.name)
                    .remove(ModuleThemeValues.LEGACY_GLASS)
            }
            if (legacyBlur) {
                editor.putString(ModuleThemeValues.TOP_BAR_BLUR, config.active.topBarBlur.name)
                    .remove(ModuleThemeValues.LEGACY_PROGRESSIVE_BLUR)
            }
            editor.apply()
        }
        return config
    }

    fun write(config: ModuleThemeConfig) {
        val current = preferences.all
        val editor = preferences.edit()
        // Write only changed options so unrelated preferences keep their values.
        ModuleThemeValues.write(config).forEach { (key, value) ->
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
}

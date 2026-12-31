package com.reamicro.fix.core

import android.content.Context
import android.content.Intent
import android.os.Build

internal object HostPackages {
    const val PRIMARY = "app.zhendong.reamicro"
    const val FIX = "app.zhendong.reamicro.fix"
    const val DEFAULT_ACTIVITY = "$PRIMARY.MainActivity"
    val all: Set<String> = setOf(PRIMARY, FIX)

    fun contains(packageName: String?): Boolean = packageName in all

    // Native callbacks receive the original name. Match YukiHook's package dispatch normalization.
    fun processName(raw: String): String = raw.substringBefore('\u0000').trimEnd('\uFFFD')

    /** Resolve activity aliases as well as renamed launcher classes. */
    @Suppress("DEPRECATION")
    fun mainActivity(context: Context): String {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            .setPackage(context.packageName)
        val info = runCatching { context.packageManager.resolveActivity(intent, 0)?.activityInfo }.getOrNull()
        if (info == null || info.packageName != context.packageName) return DEFAULT_ACTIVITY
        return info.targetActivity ?: info.name ?: DEFAULT_ACTIVITY
    }

    data class Check(val accepted: Boolean, val reason: String)

    fun matchesArchive(packageName: String?, archivePackageName: String?): Boolean =
        contains(packageName) && packageName == archivePackageName

    fun inspect(context: Context, sourceDir: String): Check = try {
        if (!contains(context.packageName)) {
            Check(false, "unexpected host package: ${context.packageName}")
        } else if (sourceDir.isBlank()) {
            Check(false, "host APK path unavailable")
        } else {
            @Suppress("DEPRECATION")
            val info = context.packageManager.getPackageArchiveInfo(sourceDir, 0)
            if (info == null) {
                Check(false, "host APK package metadata unavailable")
            } else {
                @Suppress("DEPRECATION")
                val code = if (Build.VERSION.SDK_INT >= 28) info.longVersionCode else info.versionCode.toLong()
                val metadata = "host APK: ${info.packageName} ${info.versionName?.trim().orEmpty()} ($code)"
                val accepted = matchesArchive(context.packageName, info.packageName)
                Check(accepted, if (accepted) metadata else "$metadata; expected ${context.packageName}")
            }
        }
    } catch (error: Exception) {
        Check(false, "host APK package metadata failed: ${error.javaClass.simpleName}")
    }
}

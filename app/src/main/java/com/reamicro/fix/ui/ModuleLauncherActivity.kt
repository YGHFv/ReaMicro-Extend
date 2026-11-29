package com.reamicro.fix.ui

import android.app.Activity
import android.app.ActivityManager
import android.app.ActivityOptions
import android.content.Intent
import android.os.Bundle

/** Launcher aliases can be disabled without closing the Activity that renders the settings. */
class ModuleLauncherActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(Intent(intent).apply {
            setClass(this@ModuleLauncherActivity, ModuleMainActivity::class.java)
            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        })
        finish()
    }
}

/** Android preserves a task's old, non-relinquishable alias identity across an APK update. */
@Suppress("DEPRECATION") // RecentTaskInfo.id and defaultDisplay also support the app's API 26 minimum.
internal fun Activity.relaunchLegacyLauncherTask(): Boolean {
    val task = getSystemService(ActivityManager::class.java)?.appTasks
        ?.firstNotNullOfOrNull { candidate -> candidate.taskInfo?.takeIf { it.id == taskId } } ?: return false
    val entry = task.baseIntent.component ?: return false
    if (entry.packageName != packageName || ModuleIconStyle.entries.none {
            entry.className == packageName + it.aliasClass
        }) return false

    // A new task is required: reusing the old task cannot replace its locked base Intent.
    val launcher = Intent(intent).apply {
        // Going through the standard-mode entry avoids singleTop delivering back to this Activity.
        setClass(this@relaunchLegacyLauncherTask, ModuleLauncherActivity::class.java)
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_MULTIPLE_TASK
    }
    val options = ActivityOptions.makeBasic().apply {
        launchDisplayId = windowManager.defaultDisplay.displayId
    }
    startActivity(launcher, options.toBundle())
    finishAndRemoveTask()
    return true
}

package com.reamicro.fix.hook

import android.app.Activity
import android.os.Looper
import android.os.Build
import android.view.View
import android.view.ViewTreeObserver
import com.reamicro.fix.reload.ModuleResources
import com.reamicro.fix.xposed.HookRuntime

internal enum class HostStartupDrawDecision { Wait, ScanWindow, HostPage }

internal fun hostStartupDrawDecision(
    bootstrapReady: Boolean,
    scanWindowShowing: Boolean,
): HostStartupDrawDecision = when {
    bootstrapReady -> HostStartupDrawDecision.HostPage
    scanWindowShowing -> HostStartupDrawDecision.ScanWindow
    else -> HostStartupDrawDecision.Wait
}

/** 首帧等待绑定完成；扫描窗口可提前接管，结果弹窗不再延长首页门禁。 */
internal class HostStartupDrawGate(private val activity: Activity) : AutoCloseable {
    private val main = ModuleResources.handler(Looper.getMainLooper())
    private val decor = activity.window.decorView
    private val content = activity.findViewById<View>(android.R.id.content)
    private val originalVisibility = content.visibility
    private val observer = decor.viewTreeObserver
    var isClosed = false
        private set
    private var bootstrapReady = false
    private var hiddenForScan = false
    private val splash = if (Build.VERSION.SDK_INT >= 31) activity.splashScreen else null
    private val preDraw = ViewTreeObserver.OnPreDrawListener { update() }
    private val timeout = Runnable {
        if (!isClosed) {
            HookRuntime.logError("ReaMicro startup first frame wait timed out; releasing host window")
            close()
        }
    }

    init {
        if (Build.VERSION.SDK_INT >= 31) splash?.setOnExitAnimationListener { view ->
            // 扫描窗口接管或绑定完成后，直接移除系统开屏。
            view.remove()
            splash?.clearOnExitAnimationListener()
        }
        observer.addOnPreDrawListener(preDraw)
        main.postDelayed(timeout, 30_000L)
    }

    fun onBootstrapReady() {
        if (isClosed) return
        bootstrapReady = true
        update()
        decor.invalidate()
    }

    private fun update(): Boolean {
        if (isClosed) return true
        return when (hostStartupDrawDecision(
            bootstrapReady = bootstrapReady,
            scanWindowShowing = DexKitUpdateScan.isStartupDialogShowing(activity),
        )) {
            HostStartupDrawDecision.Wait -> false
            HostStartupDrawDecision.ScanWindow -> {
                // 扫描窗口先结束系统开屏，绑定未完成时不露出原首页。
                if (!hiddenForScan) {
                    hiddenForScan = true
                    content.visibility = View.INVISIBLE
                }
                true
            }
            HostStartupDrawDecision.HostPage -> {
                close()
                true
            }
        }
    }

    override fun close() {
        if (isClosed) return
        isClosed = true
        main.removeCallbacks(timeout)
        if (observer.isAlive) observer.removeOnPreDrawListener(preDraw)
        val current = decor.viewTreeObserver
        if (current !== observer && current.isAlive) current.removeOnPreDrawListener(preDraw)
        if (hiddenForScan) content.visibility = originalVisibility
        // 系统可能已转交开屏 View、尚未分发退出回调；必须等回调移除 View 后再清监听器。
        // 新根页面完成测量和 Composition 后再绘制第一帧，不沿用旧页面的布局。
        decor.requestLayout()
        decor.invalidate()
    }

    fun destroy() = close()
}

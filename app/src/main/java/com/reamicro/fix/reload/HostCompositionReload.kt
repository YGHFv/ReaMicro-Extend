package com.reamicro.fix.reload

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import com.highcapable.kavaref.condition.type.Modifiers
import com.reamicro.fix.core.HostCompositionBindings
import com.reamicro.fix.core.declaredHostMethods
import com.reamicro.fix.xposed.HookRuntime
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Member
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** 保留 Activity 和宿主原始回调，重新创建根 Composition。 */
internal object HostCompositionReload {
    private val host get() = requireNotNull(HostCompositionBindings.current) { "宿主原地热重载绑定尚未就绪" }
    private fun root(activity: Activity): View {
        val container = activity.findViewById<ViewGroup>(android.R.id.content)
        return (0 until container.childCount).map(container::getChildAt).single { it.javaClass == host.type("root") }
    }
    fun capture(activity: Activity): Array<Any> {
        val api = host
        check(api.type("activity").isInstance(activity))
        val state = api.field("state").get(root(activity))
        val content = api.method("stateGet").invoke(state)
        check(content?.javaClass == api.type("wrapper")) { "宿主根内容已变化" }
        val callback = requireNotNull(api.field("callback").get(content))
        check(callback.javaClass == api.type("callback") &&
            api.field("callbackActivity").get(callback) === activity) {
            "宿主根回调不是已验证的入口"
        }
        val key = api.field("key").getInt(content)
        val tracked = api.field("tracked").getBoolean(content)
        // Method/Field/Constructor are bootstrap objects referring only to host classes. Keep
        // the exact validated member, including its return type when a bridge overload exists.
        // The new generation can then restore the UI even when its DexKit initialization fails.
        val rootConstructor = api.constructor("root")
        val wrapperConstructor = api.constructor("wrapper")
        val setContent = api.method("setContent")
        val navigation = api.field("navCache")
        val callbackActivity = api.field("callbackActivity")
        return arrayOf(activity, callback, key, tracked, rootConstructor, wrapperConstructor, setContent,
            navigation, callbackActivity, arrayOfNulls<Drawable>(1))
    }

    /** 后台安装完成后释放旧页面的跳过状态，按已保存导航重新进入全部可见内容。 */
    fun refresh(activity: Activity) {
        val state = capture(activity)
        var detached = false
        try {
            detach(state) { detached = true }
            restore(state)
        } catch (error: Throwable) {
            if (detached) try {
                // dispose 后移除 View 也可能失败，仍附着的旧根页面同样需要替换。
                restore(state)
            } catch (restoreError: Throwable) {
                if (restoreError !== error) error.addSuppressed(restoreError)
            }
            throw error
        }
    }

    /** Copy a submitted hardware frame before sealing or disposing the old generation. */
    fun prepareFrame(state: Array<Any>): Boolean {
        check(Looper.myLooper() !== Looper.getMainLooper()) { "Cannot wait for a frame on main" }
        val activity = state[0] as Activity
        val done = CountDownLatch(1)
        var abandoned = false
        var copied: Bitmap? = null
        HostGeneration.onMain {
            val window = activity.window
            val decor = window.decorView
            if (activity.isDestroyed || activity.isFinishing || !decor.isAttachedToWindow ||
                decor.width <= 0 || decor.height <= 0 ||
                window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0) {
                done.countDown()
                return@onMain
            }
            val image = Bitmap.createBitmap(decor.width, decor.height, Bitmap.Config.ARGB_8888)
            // PixelCopy cannot be cancelled. Keep retirement blocked until even a late
            // callback has released its destination and the old generation's closure.
            val lease = ModuleResources.lease("reload frame copy")
            if (lease == null) {
                image.recycle()
                done.countDown()
                return@onMain
            }
            try {
                PixelCopy.request(window, image, { result ->
                    try {
                        synchronized(done) {
                            if (!abandoned && result == PixelCopy.SUCCESS) copied = image
                            else image.recycle()
                        }
                        if (result != PixelCopy.SUCCESS)
                            HookRuntime.log("ReaMicro reload PixelCopy failed result=$result; keeping current page")
                    } finally {
                        lease.close()
                        done.countDown()
                    }
                }, Handler(Looper.getMainLooper()))
            } catch (error: Exception) {
                image.recycle()
                lease.close()
                done.countDown()
                HookRuntime.log("ReaMicro reload PixelCopy unavailable: ${error.javaClass.simpleName}; keeping current page")
            }
        }
        val finished = try {
            done.await(250L, TimeUnit.MILLISECONDS)
        } catch (error: InterruptedException) {
            synchronized(done) {
                abandoned = true
                copied?.recycle()
                copied = null
            }
            throw error
        }
        val image = synchronized(done) {
            abandoned = true
            copied.also { copied = null }
        }
        if (!finished || image == null) {
            image?.recycle()
            HookRuntime.logAlways("ReaMicro reload frame unavailable; current page retained")
            return false
        }
        val holder = state[9] as Array<*>
        java.lang.reflect.Array.set(holder, 0, BitmapDrawable(activity.resources, image))
        return true
    }

    /** 已运行过的宿主根回调可能内联导航调用，解除内联后再创建新页面。 */
    fun prepareCallbacks() {
        val api = host
        val composer = requireNotNull(com.reamicro.fix.core.HostUiBindings.current).composerClass
        val methods = listOf(api.type("callback"), api.type("wrapper")).flatMap { type ->
            type.declaredHostMethods {
                modifiersNot(Modifiers.STATIC)
                parameterCount(2)
            }.filter { method ->
                method.parameterTypes.let { parameters ->
                    parameters[0] in listOf(Any::class.java, composer) &&
                        parameters[1] in listOf(Any::class.java, Integer.TYPE)
                }
            }
        }
        check(methods.isNotEmpty()) { "宿主根回调入口缺失" }
        methods.forEach(com.reamicro.fix.xposed.HookRuntime::deoptimize)
    }

    fun detach(state: Array<Any>, beforeMutation: () -> Unit) {
        val activity = state[0] as Activity
        val container = activity.findViewById<ViewGroup>(android.R.id.content)
        val root = root(activity)
        // 先释放 remember/effect/导航闭包，再移除旧 View，整个任务及 Activity 留在前台。
        freezeFrame(activity, state)
        beforeMutation()
        com.reamicro.fix.hook.ReaMicroSettingsHook.prepareNavigationReload(activity)
        host.method("dispose").invoke(root)
        host.field("navCache").set(null, null)
        container.removeView(root)
    }

    fun restore(state: Array<*>) {
        val activity = state[0] as Activity
        check(!activity.isDestroyed && !activity.isFinishing) { "宿主页面已退出" }
        val members = restoreMembers(state)
        val loader = activity.javaClass.classLoader
        check(listOf<Member>(members.root, members.wrapper, members.content, members.navigation, members.callbackActivity).all {
            it.declaringClass.classLoader === loader
        } && state[1]?.javaClass?.classLoader === loader) { "热重载恢复状态不属于宿主" }
        check(members.callbackActivity.get(state[1]) === activity) { "宿主根回调不是已验证的入口" }
        check(Modifier.isStatic(members.navigation.modifiers)) { "宿主导航状态不是静态字段" }
        val root = members.root.newInstance(activity) as View
        com.reamicro.fix.hook.HostThemeColors.holdReloadFrame(activity) { releaseFrame(activity, state) }
        // 新 wrapper 不携带旧 Composition 的 RecomposeScope，原始回调完全属于宿主。
        val content = members.wrapper.newInstance(state[2], state[3], state[1])
        members.content.invoke(root, content)
        val container = activity.findViewById<ViewGroup>(android.R.id.content)
        // A failed detach may leave the disposed root attached. Replace it as part of rollback.
        val previous = (0 until container.childCount).map(container::getChildAt)
            .filter { it.javaClass == members.root.declaringClass }
        check(previous.size <= 1) { "宿主存在多个根页面" }
        members.navigation.set(null, null)
        previous.forEach(container::removeView)
        container.addView(root,
            ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }

    fun restoreIfMissing(state: Array<*>) {
        val activity = state[0] as Activity
        val type = restoreMembers(state).root.declaringClass
        val container = activity.findViewById<ViewGroup>(android.R.id.content)
        if ((0 until container.childCount).none { container.getChildAt(it).javaClass == type }) restore(state)
    }

    // Only the completed framework bitmap crosses generations. A synchronous startup
    // refresh keeps the previous submitted buffer via the pre-draw gate without a copy.
    private fun freezeFrame(activity: Activity, state: Array<*>) {
        val holder = state.getOrNull(9) as? Array<*> ?: return
        val drawable = holder[0] as? BitmapDrawable ?: return
        val decor = activity.window.decorView
        check(decor.isAttachedToWindow && drawable.bitmap.width == decor.width &&
            drawable.bitmap.height == decor.height) {
            "宿主窗口尺寸已变化，保留当前页面"
        }
        drawable.setBounds(0, 0, decor.width, decor.height)
        decor.overlay.add(drawable)
    }

    private fun releaseFrame(activity: Activity, state: Array<*>) {
        val holder = state.getOrNull(9) as? Array<*> ?: return
        val drawable = holder[0] as? Drawable ?: return
        activity.window.decorView.overlay.remove(drawable)
        java.lang.reflect.Array.set(holder, 0, null)
        // RenderThread may still be using this bitmap in the previous display list.
        // Let the framework release it after that frame instead of recycling here.
    }

    fun discardFrame(state: Array<*>) = releaseFrame(state[0] as Activity, state)

    private class RestoreMembers(
        val root: Constructor<*>,
        val wrapper: Constructor<*>,
        val content: Method,
        val navigation: Field,
        val callbackActivity: Field,
    )

    private fun restoreMembers(state: Array<*>): RestoreMembers {
        require(state.size >= 9) { "Incomplete neutral composition state" }
        return RestoreMembers(
            state[4] as Constructor<*>, state[5] as Constructor<*>,
            state[6] as Method, state[7] as Field, state[8] as Field,
        )
    }
}

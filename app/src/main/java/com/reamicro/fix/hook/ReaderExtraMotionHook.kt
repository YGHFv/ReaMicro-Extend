package com.reamicro.fix.hook

import android.view.View
import com.reamicro.fix.core.HostReaderFeatures
import com.reamicro.fix.core.HookInstallReport
import com.reamicro.fix.core.declaredHostMethods
import com.reamicro.fix.xposed.HookCallback
import com.reamicro.fix.xposed.HookCallback.Call
import com.reamicro.fix.xposed.HookRuntime
import java.lang.ref.WeakReference
import java.lang.reflect.Executable

/** Motion hooks are gated by actual reader state/view identity, including shared Compose classes. */
internal class ReaderExtraMotionHook(
    private val symbols: HostReaderFeatures.Symbols,
    private val speed: (Int) -> Float,
) {
    private val curlFrame = ThreadLocal<CurlFrame?>()

    private class CurlState(owner: Any, child: Any) {
        val owner = WeakReference(owner)
        val child = WeakReference(child)
        var factor = 1f
        var active = false
        var hide: WeakReference<Any>? = null
        var restore: WeakReference<Any>? = null
    }
    private class CurlFrame(val previous: CurlFrame?, var kind: Int) { var state: CurlState? = null }

    fun install(): Boolean {
        if (symbols.optional("extraCurlDispatch") == null) return false
        val result = runCatching {
            HookRuntime.installBatch { installCurl(this) }
        }.onSuccess {
            HookRuntime.log("ReaMicro reader curl speed installed")
        }.onFailure {
            HookRuntime.logError("ReaMicro reader curl speed installation failed", it)
        }
        HookInstallReport.record("ReaderExtraMotionHook", "curl", result.isSuccess, result.exceptionOrNull())
        return result.isSuccess
    }

    private fun installCurl(hooks: HookRuntime.HookBatch) {
        val animationSetter = symbols["extraCurlDuration"]
        val dispatch = symbols["extraCurlDispatch"]
        val cleanup = symbols["extraCurlCleanup"]
        val first = symbols["extraCurlFirst"]
        val finish = symbols["extraCurlFinish"]
        val maintenance = symbols["extraCurlMaintenance"]
        val detach = symbols["extraCurlDetach"]
        val childField = symbols.field("extraCurlChild")
        val callbackOwner = listOf("First", "Finish", "Maintenance").associate { role ->
            symbols["extraCurl$role"].declaringClass to symbols.field("extraCurl${role}Owner")
        }
        check(callbackOwner.size == 3) { "Ambiguous curl callbacks" }

        val states = mutableListOf<CurlState>()
        fun stateFor(owner: Any, kind: Int): CurlState? = synchronized(states) {
            for (index in states.lastIndex downTo 0) {
                val state = states[index]
                val view = state.owner.get()
                if (view === owner) return@synchronized state
                if (view == null) states.removeAt(index)
            }
            // A controller may predate module reload. Bind its child on the first touch.
            if (kind != DISPATCH) return@synchronized null
            CurlState(owner, requireNotNull(childField.get(owner))).also { states.add(it) }
        }
        fun callbackBelongs(callback: Any, owner: Any): Boolean =
            callbackOwner[callback.javaClass]?.get(callback) === owner
        fun frameHook(kind: Int) = object : HookCallback() {
            override fun before(param: Call) {
                val frame = CurlFrame(curlFrame.get(), kind)
                curlFrame.set(frame)
                val receiver = param.thisObject ?: return
                val owner = when (kind) {
                    DISPATCH, CLEANUP -> receiver
                    else -> callbackOwner[receiver.javaClass]?.get(receiver) ?: return
                }
                frame.state = stateFor(owner, kind)
                if (kind == MAINTENANCE && frame.state?.restore?.get() === receiver) frame.kind = RESTORE
            }
            override fun after(param: Call) { curlFrame.set(curlFrame.get()?.previous) }
        }
        hooks.method(dispatch, frameHook(DISPATCH))
        hooks.method(cleanup, frameHook(CLEANUP))
        hooks.method(first, frameHook(SYNTHETIC))
        hooks.method(finish, frameHook(SYNTHETIC))
        hooks.method(maintenance, frameHook(MAINTENANCE))
        hooks.method(animationSetter, object : HookCallback() {
            override fun before(param: Call) {
                val frame = curlFrame.get() ?: return
                val current = frame.state ?: return
                val child = param.thisObject ?: return
                if (current.child.get() !== child) return
                val value = param.args[0] as? Int ?: return
                if (value == 0) {
                    if (frame.kind == RESTORE) current.active = false
                    return // Zero means follow the finger; never coerce it to one millisecond.
                }
                if (frame.kind == DISPATCH && value == 120) {
                    val nextFactor = ReaderPageSpeed.normalize(speed(4))
                    // The host cancels this old callback only at the next ACTION_UP. At a slow
                    // speed it could otherwise restore zero halfway through a new click.
                    if (current.active && (current.factor != 1f || nextFactor != 1f)) {
                        val restore = current.restore?.get() as? Runnable
                        val owner = current.owner.get() as? View
                        if (restore != null && owner != null) owner.removeCallbacks(restore)
                    }
                    current.factor = nextFactor
                    current.active = true
                }
                if (!current.active || (frame.kind != DISPATCH && frame.kind != SYNTHETIC)) return
                if (value == 120 || value == 200) param.args[0] = ReaderExtraMotionPolicy.duration(value, current.factor)
            }
        })
        val post = View::class.java.declaredHostMethods {
            name("postDelayed")
            parameters(Runnable::class.java, java.lang.Long.TYPE)
            returnType(java.lang.Boolean.TYPE)
        }.single()
        val adjustDelay = object : HookCallback() {
            override fun before(param: Call) {
                val frame = curlFrame.get() ?: return
                val current = frame.state ?: return
                val owner = param.thisObject ?: return
                if (!current.active || current.owner.get() !== owner) return
                val callback = param.args[0] ?: return
                if (!callbackBelongs(callback, owner)) return
                val delay = param.args[1] as? Long ?: return
                val maintenanceCallback = callback.javaClass == maintenance.declaringClass
                val applies = when (frame.kind) {
                    DISPATCH -> callback.javaClass == first.declaringClass && delay == 16L
                    SYNTHETIC -> when {
                        callback.javaClass == finish.declaringClass && (delay == 32L || delay == 128L) -> true
                        maintenanceCallback && delay == 260L -> {
                            current.restore = WeakReference(callback)
                            true
                        }
                        else -> false
                    }
                    CLEANUP -> if (maintenanceCallback) {
                        current.hide = WeakReference(callback)
                        true
                    } else false
                    MAINTENANCE -> (current.hide?.get() === callback) && delay == 64L
                    else -> false
                }
                // Keep polling at the host's frame cadence; long press and bitmap readiness never match.
                if (applies && current.factor != 1f && delay in 1..Int.MAX_VALUE.toLong()) {
                    param.args[1] = ReaderExtraMotionPolicy.duration(delay.toInt(), current.factor).toLong()
                }
            }
        }
        // View.postDelayed is shared by every screen. Skip the argument copy outside curl frames.
        HookRuntime.withThreadFilter({ curlFrame.get()?.state?.active == true }) {
            hooks.method(post, adjustDelay)
        }
        hooks.method(detach, object : HookCallback() {
            override fun after(param: Call) {
                val owner = param.thisObject ?: return
                synchronized(states) {
                    states.removeAll { state ->
                        val detached = state.owner.get() === owner
                        if (detached) state.active = false
                        detached
                    }
                }
            }
        })
        listOf(dispatch, cleanup, first, finish, maintenance, symbols["extraCurlTouch"]).forEach(::deoptimize)
    }

    private fun deoptimize(method: Executable) {
        runCatching {
            if (!HookRuntime.deoptimize(method)) HookRuntime.log("ReaMicro extra motion deoptimization declined: $method")
        }.onFailure {
            HookRuntime.logError("ReaMicro extra motion deoptimization failed: $method", it)
        }
    }

    private companion object {
        const val DISPATCH = 1
        const val SYNTHETIC = 2
        const val CLEANUP = 3
        const val MAINTENANCE = 4
        const val RESTORE = 5
    }
}

/** Pure boundary policy shared by the hook and JVM tests. */
internal object ReaderExtraMotionPolicy {
    fun duration(value: Int, factor: Float): Int = if (value == 0) 0 else ReaderPageSpeed.duration(value, factor)
}

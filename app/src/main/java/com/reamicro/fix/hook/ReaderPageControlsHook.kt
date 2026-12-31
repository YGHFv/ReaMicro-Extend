package com.reamicro.fix.hook

import android.app.Activity
import android.content.Context
import com.reamicro.fix.core.AppTopBarArguments
import com.reamicro.fix.core.HostReaderFeatures
import com.reamicro.fix.core.HostReaderExtrasBindings
import com.reamicro.fix.core.HostUiBindings
import com.reamicro.fix.core.HookInstallReport
import com.reamicro.fix.xposed.HookCallback
import com.reamicro.fix.xposed.HookRuntime
import com.reamicro.fix.xposed.HookRuntime.HookBatch
import com.reamicro.fix.reader.ReaderAutoPageValues
import com.reamicro.fix.reader.ReaderAnimationOverrides
import java.util.Locale

/** Insert at the same sibling position after the mode Row, outside the preview's conditional group. */
internal class ReaderPageControlsHook(
    private val symbols: HostReaderFeatures.Symbols,
    private val activity: () -> Activity?,
    private val auto: ReaderAutoPageHook,
    private val animationEnabled: () -> Boolean = { true },
) {
    private class Frame(val previous: Frame?) : ReaderSettingsInsertion() { var composer: Any? = null }
    private val currentFrame = ThreadLocal<Frame?>()
    private val readerPagers = ReaderAnimationOverrides()
    private val readerFlings = ReaderAnimationOverrides()
    private val tweens = HashMap<Int, Any>()
    private val speedStates = HashMap<Int, Any>()
    private val availableModes = mutableSetOf<Int>()
    private var refresh: Any? = null
    private val ruler = HostReaderRulerUi(symbols)
    private fun prefs() = requireNotNull(activity()).getSharedPreferences("reamicro_reader_page_speed", Context.MODE_PRIVATE)
    private fun speed(mode: Int) = if (!animationEnabled() || !ReaderPageSpeed.adjustable(mode)) ReaderPageSpeed.DEFAULT else ReaderPageSpeed.normalize(runCatching {
        prefs().getFloat(ReaderPageSpeed.key(mode), 1f)
    }.getOrDefault(1f))
    private val stateContract get() = requireNotNull(HostReaderExtrasBindings.autoPage)
    private fun state(value: Any) = requireNotNull(symbols["state"].invoke(null, value))
    private fun value(state: Any): Any? = stateContract.method("stateGet").invoke(state)
    private fun set(state: Any, value: Any) = stateContract.method("stateSet").invoke(state, value)
    private fun changed() { refresh?.let { set(it, (value(it) as Number).toInt() + 1) } }

    fun install(): Boolean {
        if (!installPart("controls") {
            check(symbols["state"].returnType == stateContract.type("mutableState"))
            installControls()
        }) return false
        auto.nativeStateChanged = ::changed
        val hasPager = symbols.optional("swipeAnimate") != null
        val sharedOverlay = !hasPager && symbols.optional("swipeEffects") != null
        if (symbols.optional("overlayResume") != null && installPart("overlay speed") { installOverlaySpeed(sharedOverlay) }) {
            availableModes += 1
            if (sharedOverlay) availableModes += 0
        }
        HookRuntime.withFeatureGate(animationEnabled) {
            if (ReaderExtraMotionHook(symbols, ::speed).install()) availableModes += 4
        }
        if (hasPager && installPart("swipe speed") { installSwipeSpeed() }) {
            availableModes += 0
        }
        installPart("deoptimization") { HookRuntime.deoptimize(symbols["content"]) }
        HookRuntime.log("ReaMicro reader page controls installed: native controls; speed modes=$availableModes")
        return true
    }

    private fun HookBatch.hook(key: String, callback: HookCallback) {
        method(symbols[key], callback)
    }

    private fun installPart(label: String, action: HookBatch.() -> Unit): Boolean {
        return try {
            HookRuntime.installBatch(action)
            HookInstallReport.record("ReaderPageControlsHook", label, true)
            true
        } catch (error: Throwable) {
            HookRuntime.logError("ReaMicro reader $label installation failed", error)
            HookInstallReport.record("ReaderPageControlsHook", label, false, error)
            false
        }
    }

    private fun HookBatch.installControls() {
        ruler.install(::method)
        val top = AppTopBarArguments.forCount(symbols["settingsTopBar"].parameterCount)
        hook("settingsTopBar", object : HookCallback() {
            override fun before(param: Call) {
                if (param.args[0] == "更多设置") param.args[top.back]?.let(auto::nativeCaptureClose)
            }
        })
        hook("content", object : HookCallback() {
            override fun before(param: Call) { currentFrame.set(Frame(currentFrame.get())) }
            override fun after(param: Call) { currentFrame.set(currentFrame.get()?.previous) }
        })
        // The host calls endGroup throughout Compose, including while our controls render.
        HookRuntime.withThreadFilter({ currentFrame.get()?.rendering == false }) {
            hook("title", object : HookCallback() {
                override fun after(param: Call) {
                    if (param.args[0] != "翻页方式") return
                    val frame = currentFrame.get() ?: return
                    frame.composer = param.args[2]
                    frame.beginModes()
                }
            })
            hook("button", object : HookCallback() {
                override fun before(param: Call) {
                    currentFrame.get()?.enterButton(ReaderPageSpeed.names.indexOf(param.args[0]), param.args[1] == true)
                }
                override fun after(param: Call) { currentFrame.get()?.exitButton() }
            })
            hook("endGroup", object : HookCallback() {
                override fun after(param: Call) {
                    val frame = currentFrame.get() ?: return
                    if (param.throwable == null && param.thisObject === frame.composer &&
                        frame.endGroup(param.args[0] == true)) insert(frame)
                }
            })
        }
    }

    private fun HookBatch.hookDuring(container: String, target: String, callback: HookCallback) {
        val depth = ThreadLocal.withInitial { 0 }
        hook(container, object : HookCallback() {
            override fun before(param: Call) { depth.set((depth.get() ?: 0) + 1) }
            override fun after(param: Call) { depth.set((depth.get() ?: 0) - 1) }
        })
        HookRuntime.withThreadFilter({ (depth.get() ?: 0) > 0 }) { hook(target, callback) }
    }

    private fun HookBatch.installOverlaySpeed(shared: Boolean) {
        var mode: Int? = if (shared) null else 1
        if (shared) {
            // Keep observing the active style while animation adjustment is switched off.
            val selector = symbols["swipeEffects"]
            val style = selector.parameterCount - 3
            method(selector, object : HookCallback() {
                override fun before(param: Call) { mode = ReaderPageSpeed.overlayMode(param.args[style]) }
            })
            HookRuntime.deoptimize(selector)
        }
        HookRuntime.withFeatureGate(animationEnabled) {
            hookDuring("overlayResume", "tween", object : HookCallback() {
                override fun before(param: Call) {
                    val selected = mode ?: return
                    if (activity() == null) return
                    param.args[0] = ReaderPageSpeed.duration(140, speed(selected))
                }
            })
        }
        HookRuntime.deoptimize(symbols["overlayResume"])
    }

    private fun insert(frame: Frame) {
        if (frame.rendering || frame.mode !in ReaderPageSpeed.names.indices || activity() == null) return
        frame.rendering = true
        auto.nativePageMode(frame.mode)
        try { render(requireNotNull(frame.composer), frame.mode) }
        finally { frame.rendering = false }
    }

    private fun swipeTween(): Any {
        val duration = ReaderPageSpeed.duration(180, speed(0))
        return tweens.getOrPut(duration) { requireNotNull(symbols["swipeTween"].invoke(null, duration, 0, null, 6)) }
    }

    private fun HookBatch.installSwipeSpeed() {
        val ownerField = symbols.field("swipeFlingOwner")
        val specField = symbols.field("swipeFlingSpec")
        hook("swipeEffects", object : HookCallback() {
            override fun before(param: Call) { param.args[param.args.size - 3]?.let(readerPagers::add) }
        })
        hookDuring("swipeLayout", "swipeFlingFactory", object : HookCallback() {
            override fun after(param: Call) {
                val fling = param.result ?: return
                param.args[0]?.let(readerPagers::add)
                readerFlings.add(fling)
            }
        })
        HookRuntime.withFeatureGate(animationEnabled) {
            hook("swipeAnimate", object : HookCallback() {
                override fun before(param: Call) {
                    if (activity() != null && param.thisObject in readerPagers) param.args[1] = swipeTween()
                }
            })
            // The coroutine reads this field both before and after suspension. Keep the
            // remembered host object native between invocations, including on failure.
            hook("swipeFling", object : HookCallback() {
                override fun before(param: Call) {
                    val fling = ownerField.get(param.thisObject) ?: return
                    if (fling !in readerFlings || activity() == null) return
                    val original = specField.get(fling) ?: return
                    val replacement = swipeTween()
                    if (original === replacement) return
                    param.setObjectExtra("ReaMicro.NativeFlingSpec", original)
                    specField.set(fling, replacement)
                }
                override fun after(param: Call) {
                    val original = param.getObjectExtra("ReaMicro.NativeFlingSpec") ?: return
                    specField.set(ownerField.get(param.thisObject), original)
                }
            })
        }
        HookRuntime.deoptimize(symbols["swipeLayout"])
        HookRuntime.deoptimize(symbols["swipeFling"])
    }

    private fun render(composer: Any, mode: Int) {
        group(composer, 0x524d5053) {
            if (refresh == null) refresh = state(0)
            value(requireNotNull(refresh))
            val speedVisible = animationEnabled() && ReaderPageSpeed.adjustable(mode) && mode in availableModes
            group(composer, 0x524d5350 + mode) {
                if (speedVisible) {
                    val multiplier = speed(mode)
                    val speedState = speedStates.getOrPut(mode) { state(multiplier) }
                    // Account restore changes preferences independently of remembered Compose state.
                    if ((value(speedState) as Number).toFloat() != multiplier) set(speedState, multiplier)
                    val identity = AccountHostRuntime.storageSnapshot(activity())
                    gap(12, composer)
                    title("翻页速度", composer)
                    slider("翻页速度", multiplier, 0.5f, 2f, 14, "慢", "快",
                        String.format(Locale.US, "速度 %.1f", multiplier), composer) {
                        editControls(identity) {
                            val next = ReaderPageSpeed.normalize(it)
                            prefs().edit().putFloat(ReaderPageSpeed.key(mode), next).apply()
                            set(speedState, next)
                        }
                    }
                }
            }
            group(composer, 0x524d4155 + mode) { renderAutoPage(composer, mode, speedVisible) }
        }
    }

    private inline fun group(composer: Any, key: Int, block: () -> Unit) {
        symbols["startGroup"].invoke(composer, key)
        try { block() } finally { symbols["endGroup"].invoke(composer, false) }
    }

    private fun renderAutoPage(composer: Any, mode: Int, afterSpeed: Boolean) {
        val visible = auto.nativeAutoPageVisible() && mode != 3
        group(composer, if (visible) 0x524d4156 else 0x524d4148) {
            if (!visible) return@group
            val identity = AccountHostRuntime.storageSnapshot(activity())
            val enabled = auto.nativeEnabled()
            auto.nativeRunning()
            val toggle = requireNotNull(HostUiBindings.current).callback(symbols["toggle"].parameterTypes[2]) {
                editControls(identity) {
                    auto.nativeSetEnabled(it?.firstOrNull() as? Boolean ?: false)
                    changed()
                }
            }
            // The native mode row already has 12dp below it; its following title adds 12dp.
            // The ruler supplies all 24dp below itself, so do not add a second gap here.
            if (!afterSpeed) gap(12, composer)
            val ui = requireNotNull(HostUiBindings.current)
            check(ui.constructor("lambda").declaringClass == symbols["settingsGroup"].parameterTypes[1])
            val content = ui.lambda(0x524d4143, ui.callback(symbols["settingsGroupFunction"].declaringClass) { args ->
                val currentComposer = args?.getOrNull(1) ?: return@callback
                symbols.renderToggle("自动阅读", enabled, toggle, currentComposer)
            })
            // The host's always-on row uses this native settings group, including its 16dp bottom gap.
            val modifier = ui.call("padding", symbols.modifier, 0f, 0f, 0f, symbols["udp"].invoke(null, 16))
            symbols["settingsGroup"].invoke(null, modifier, content, composer, 0, 0)
            group(composer, if (enabled) 0x524d4152 else 0x524d4150) {
                if (!enabled) return@group
                val interval = auto.nativeIntervalSeconds()
                val minutes = auto.nativeTimerMinutes()
                val timerText = ReaderAutoPageValues.durationLabel(minutes)
                gap(12, composer)
                title("翻页间隔", composer)
                slider("翻页间隔", interval, ReaderAutoPageHook.MIN_INTERVAL_SECONDS,
                    ReaderAutoPageHook.MAX_INTERVAL_SECONDS, 0, "5 秒", "60 秒",
                    "${ReaderAutoPageValues.interval(interval)} 秒", composer) {
                    editControls(identity) { auto.nativeSetInterval(it); changed() }
                }
                title("阅读时长", composer)
                slider("阅读时长", minutes.toFloat(), 0f, ReaderAutoPageValues.MAX_TIMER_MINUTES.toFloat(),
                    0, "不限", "3 小时", timerText, composer) {
                    editControls(identity) { auto.nativeSetTimerMinutes(it); changed() }
                }
            }
        }
    }

    private fun editControls(identity: AccountHostRuntime.Identity?, action: () -> Unit) {
        identity ?: return
        if (!auto.nativeModuleEnabled()) return
        if (!AccountHostRuntime.isCurrentStorage(identity, activity())) return
        runCatching { AccountHostRuntime.withCurrentStorage(identity, activity(), action) }.onFailure {
            if (AccountHostRuntime.isCurrentStorage(identity, activity()))
                HookRuntime.logError("ReaMicro reader control update failed", it)
        }
    }

    private fun title(text: String, composer: Any) = symbols["title"].invoke(null, text, null, composer, 0)
    private fun gap(height: Int, composer: Any) {
        val ui = requireNotNull(HostUiBindings.current)
        val modifier = ui.call("height", symbols.modifier, symbols["udp"].invoke(null, height))
        ui.call("box", modifier, composer, 0)
    }

    private fun slider(name: String, current: Float, min: Float, max: Float, steps: Int, minText: String,
        maxText: String, label: String, composer: Any, onChange: (Float) -> Unit) {
        val tick: (Float) -> String = when (name) {
            "翻页速度" -> { value -> String.format(Locale.US, "%.1f", value) }
            else -> ReaderAutoPageValues::tick
        }
        ruler.render(name, current, min, max, steps, minText, maxText, label, composer, tick, onChange)
    }
}

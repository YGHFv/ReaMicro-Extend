package com.reamicro.fix.hook

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.graphics.Typeface
import android.view.ViewGroup
import android.widget.FrameLayout
import com.reamicro.fix.core.HostDialogBindings
import com.reamicro.fix.core.HostReaderMenuBindings
import com.reamicro.fix.core.HostReaderExtrasBindings
import com.reamicro.fix.core.HostUiBindings
import com.reamicro.fix.reload.ModuleResources
import com.reamicro.fix.xposed.HookCallback
import com.reamicro.fix.xposed.HookRuntime
import java.util.Collections
import java.util.WeakHashMap

/** Reads the reader's mode, independently of the application's current ColorScheme. */
internal object HostReaderTheme {
    private val previews = Collections.synchronizedMap(WeakHashMap<Any, () -> Boolean>())
    private val previewThemeDepth = ThreadLocal<Int>()
    @Volatile private var installed = false

    fun currentDark(context: Context): Boolean? = runCatching {
        val native = HostReaderMenuBindings.current ?: return null
        val owner = activity(context)
        val session = if (owner == null) AccountHostRuntime.session() else AccountHostRuntime.session(owner)
        session ?: return null
        val mode = native.readerDarkMode(session) ?: return null
        darkMode(mode, context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES)
    }.getOrNull()

    internal fun darkMode(mode: Int, systemDark: Boolean): Boolean = when (mode) {
        1 -> true
        2 -> false
        else -> systemDark
    }

    private fun activity(context: Context): Activity? {
        var current = context
        repeat(16) {
            if (current is Activity) return current as Activity
            val next = (current as? ContextWrapper)?.baseContext ?: return null
            if (next === current) return null
            current = next
        }
        return null
    }

    @Synchronized fun installPreview() {
        if (installed) return
        val native = requireNotNull(HostReaderMenuBindings.current)
        val ui = requireNotNull(HostUiBindings.current)
        val maintenance = native.previewMaintenanceTypes()
        val noWrite = ui.callback(ui.type("function2")) {}
        val handles = arrayListOf<io.github.libxposed.api.XposedInterface.HookHandle>()
        try {
            HookRuntime.withManagementHooks {
                handles += HookRuntime.hookMethod(native.method("readerDark"), object : HookCallback() {
                    override fun after(param: Call) {
                        if (param.throwable != null) return
                        val composer = param.args.firstOrNull() ?: return
                        // Read within the native restart scope so both theme and image selection recompose.
                        previewDark(composer)?.let(param::setResult)
                    }
                })
                for ((writer, composerSlot) in native.previewThemeWriters()) {
                    handles += HookRuntime.hookMethod(writer, object : HookCallback() {
                        override fun before(param: Call) {
                            if (previewDark(param.args.getOrNull(composerSlot)) == null) return
                            param.setObjectExtra("reamicro.reader.preview.theme", true)
                            previewThemeDepth.set((previewThemeDepth.get() ?: 0) + 1)
                        }
                        override fun after(param: Call) {
                            if (param.getObjectExtra("reamicro.reader.preview.theme") != true) return
                            val depth = (previewThemeDepth.get() ?: 1) - 1
                            if (depth == 0) previewThemeDepth.remove() else previewThemeDepth.set(depth)
                        }
                    })
                    check(HookRuntime.deoptimize(writer))
                }
                handles += HookRuntime.hookMethod(ui.method("themeDarkUpdate"), object : HookCallback() {
                    override fun before(param: Call) {
                        if ((previewThemeDepth.get() ?: 0) > 0 && param.thisObject === ui.value("themeDarkState")) {
                            param.result = true
                        }
                    }
                })
                native.previewThemeCallers().forEach { check(HookRuntime.deoptimize(it)) }
                for ((effect, callbackSlot, composerSlot) in native.previewEffects()) {
                    handles += HookRuntime.hookMethod(effect, object : HookCallback() {
                        override fun before(param: Call) {
                            if (previewDark(param.args.getOrNull(composerSlot)) == null) return
                            val callback = param.args.getOrNull(callbackSlot) ?: return
                            // Keep the effect's Compose slots, but never launch preference repair.
                            if (maintenance.any { it.isInstance(callback) }) param.args[callbackSlot] = noWrite
                        }
                    })
                }
                native.readerDarkCallers().forEach { check(HookRuntime.deoptimize(it)) }
                check(HookRuntime.deoptimize(native.method("readerBackgroundState")))
            }
            installed = true
            ModuleResources.cleanup { previews.clear(); installed = false }
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() }.onFailure(error::addSuppressed) }
            throw error
        }
    }

    internal fun previewDark(composer: Any?): Boolean? = previews[composer]?.invoke()
    fun bind(composer: Any, dark: () -> Boolean) { previews[composer] = dark }
    fun unbind(composer: Any) { previews.remove(composer) }
}

/** An isolated host-loader composition; editable preview text stays in the module's View layer. */
internal class HostReaderPreviewBackground(
    activity: Activity,
    dark: Boolean,
    onTheme: (Boolean, HostThemeColors.Snapshot, Typeface?) -> Unit,
) : FrameLayout(activity), AutoCloseable {
    private val ui = requireNotNull(HostUiBindings.current)
    private val native = requireNotNull(HostReaderMenuBindings.current)
    private val dialog = requireNotNull(HostDialogBindings.current)
    private val font = HostReaderExtrasBindings.fontPreview
    private val fontWeight = font?.constructor("weight")?.newInstance(400)
    private val darkState = requireNotNull(ui.call("state", dark))
    private val readDark = run {
        val symbols = ui
        val state = darkState
        return@run { symbols.stateValue(state) as Boolean }
    }
    private val sizeState = requireNotNull(ui.call("state", packedSize(1, 1)))
    private val composers = Collections.newSetFromMap(WeakHashMap<Any, Boolean>())
    private var closed = false
    private var reportedTheme: Triple<Boolean, HostThemeColors.Snapshot, Typeface?>? = null
    private var pendingTheme: Triple<Boolean, HostThemeColors.Snapshot, Typeface?>? = null
    private val deliverTheme = Runnable {
        if (!closed) pendingTheme?.let { (side, theme, typeface) -> onTheme(side, theme, typeface) }
    }
    private val mount: ViewGroup

    init {
        HostReaderTheme.installPreview()
        mount = dialog.constructor("root").newInstance(activity) as ViewGroup
        val source = requireNotNull(activity.findViewById<ViewGroup>(android.R.id.content)?.getChildAt(0)) {
            "Host composition root unavailable"
        }
        dialog.preparePreviewRoot(source, mount)
        val background = ui.lambda(0x524D5242, ui.callback(ui.type("function2")) body@{ args ->
            if (closed) return@body
            val composer = args?.firstOrNull()?.takeIf(ui.composerClass::isInstance) ?: return@body
            bind(composer)
            val scheme = requireNotNull(ui.call("colorScheme", composer))
            HostThemeColors.readerSnapshot(scheme)?.let { theme ->
                val snapshot = Triple(ui.stateValue(darkState) as Boolean, theme, readerTypeface(composer))
                if (snapshot != reportedTheme) {
                    reportedTheme = snapshot
                    pendingTheme = snapshot
                    setBackgroundColor(theme.pageArgb)
                    removeCallbacks(deliverTheme)
                    post(deliverTheme)
                }
            }
            val state = native.method("readerBackgroundState").invoke(null,
                (ui.stateValue(sizeState) as Number).toLong(), null, composer, 2)
            native.method("readerBackground").invoke(null, state, true, composer, 0, 0)
        })
        val typography = font?.let { symbols ->
            ui.lambda(0x524D5246, ui.callback(ui.type("function2")) typography@{ args ->
                if (closed) return@typography
                val composer = args?.firstOrNull()?.takeIf(ui.composerClass::isInstance) ?: return@typography
                bind(composer)
                symbols.method("wrapper").invoke(null, background, composer, 0)
            })
        }
        val reader = ui.lambda(0x524D5254, ui.callback(ui.type("function2")) reader@{ args ->
            if (closed) return@reader
            val composer = args?.firstOrNull()?.takeIf(ui.composerClass::isInstance) ?: return@reader
            bind(composer)
            native.method("readerTheme").invoke(null, typography ?: background, composer, 0)
        })
        val application = ui.lambda(0x524D5241, ui.callback(ui.type("function2")) application@{ args ->
            if (closed) return@application
            val composer = args?.firstOrNull()?.takeIf(ui.composerClass::isInstance) ?: return@application
            bind(composer)
            dialog.renderThemed(reader, composer)
        })
        try {
            dialog.method("setContent").invoke(mount, application)
            addView(mount, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        } catch (error: Throwable) {
            close()
            throw error
        }
    }

    private fun readerTypeface(composer: Any): Typeface? {
        val symbols = font ?: return null
        val typography = symbols.method("consume").invoke(composer, symbols.field("localTypography").get(null))
        val family = symbols.field("typographyFamily").get(typography)
        val resolver = symbols.method("consume").invoke(composer, symbols.field("localResolver").get(null))
        val state = symbols.method("resolve").invoke(resolver, family, fontWeight, 0, 0)
        return symbols.method("stateGet").invoke(state) as? Typeface
    }

    private fun bind(composer: Any) {
        composers += composer
        HostReaderTheme.bind(composer, readDark)
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        close()
    }

    fun update(dark: Boolean) {
        if (closed || ui.stateValue(darkState) == dark) return
        ui.setState(darkState, dark)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (!closed) ui.setState(sizeState, packedSize(w, h))
    }

    override fun close() {
        if (closed) return
        closed = true
        removeCallbacks(deliverTheme)
        composers.forEach(HostReaderTheme::unbind)
        composers.clear()
        dialog.method("dispose").invoke(mount)
        removeView(mount)
    }

    private fun packedSize(w: Int, h: Int): Long =
        (w.coerceAtLeast(1).toFloat().toRawBits().toLong() shl 32) or
            (h.coerceAtLeast(1).toFloat().toRawBits().toLong() and 0xffffffffL)
}

package com.reamicro.fix.hook


import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Looper
import android.view.ViewTreeObserver
import com.reamicro.fix.reload.ModuleResources
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import com.reamicro.fix.xposed.HookCallback
import com.reamicro.fix.xposed.HookRuntime
import top.yukonga.miuix.kmp.theme.Colors
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap

internal object HostThemeColors {
    private val roleNames = listOf(
        "Primary", "OnPrimary", "PrimaryContainer", "OnPrimaryContainer", "InversePrimary",
        "Secondary", "OnSecondary", "SecondaryContainer", "OnSecondaryContainer", "Tertiary",
        "OnTertiary", "TertiaryContainer", "OnTertiaryContainer", "Background", "OnBackground",
        "Surface", "OnSurface", "SurfaceVariant", "OnSurfaceVariant", "SurfaceTint",
        "InverseSurface", "InverseOnSurface", "Error", "OnError", "ErrorContainer",
        "OnErrorContainer", "Outline", "OutlineVariant", "Scrim", "SurfaceBright",
        "SurfaceDim", "SurfaceContainer", "SurfaceContainerHigh", "SurfaceContainerHighest", "SurfaceContainerLow",
        "SurfaceContainerLowest", "PrimaryFixed", "PrimaryFixedDim", "OnPrimaryFixed", "OnPrimaryFixedVariant",
        "SecondaryFixed", "SecondaryFixedDim", "OnSecondaryFixed", "OnSecondaryFixedVariant", "TertiaryFixed",
        "TertiaryFixedDim", "OnTertiaryFixed", "OnTertiaryFixedVariant",
    )
    private var captured by mutableStateOf<Snapshot?>(null)
    private var applicationCaptured by mutableStateOf<Snapshot?>(null)
    @Volatile private var reader: Reader? = null
    @Volatile private var installed = false
    private val resolving = ThreadLocal.withInitial { false }
    private val applicationFrames = ThreadLocal.withInitial { java.util.ArrayDeque<Boolean>() }
    private val applicationProviders = Collections.synchronizedMap(WeakHashMap<Any, Boolean>())
    private val applicationReadDepth = ThreadLocal<Int>()
    @Volatile private var warned = false
    private var applicationRevision = 0L

    data class Snapshot(
        val roles: Map<String, Int>, val pageArgb: Int, val contentArgb: Int,
        val brightArgb: Int, val borderArgb: Int, val borderVariantArgb: Int,
        val captionArgb: Int, val dark: Boolean, val source: String,
    ) {
        fun role(name: String) = Color(roles.getValue(name))
        fun controlsScheme(): Colors = Colors(
            primary = role("Primary"),
            onPrimary = role("OnPrimary"),
            primaryVariant = role("PrimaryContainer"),
            onPrimaryVariant = role("OnPrimaryContainer"),
            error = role("Error"),
            onError = role("OnError"),
            errorContainer = role("ErrorContainer"),
            onErrorContainer = role("OnErrorContainer"),
            disabledPrimary = role("Primary").copy(alpha = .38f),
            disabledOnPrimary = role("OnPrimary").copy(alpha = .38f),
            disabledPrimaryButton = role("SurfaceContainerHighest"),
            disabledOnPrimaryButton = role("OnBackground").copy(alpha = .38f),
            disabledPrimarySlider = role("Primary").copy(alpha = .38f),
            primaryContainer = role("PrimaryContainer"),
            onPrimaryContainer = role("OnPrimaryContainer"),
            secondary = role("Secondary"),
            onSecondary = role("OnSecondary"),
            secondaryVariant = role("SecondaryContainer"),
            onSecondaryVariant = role("OnSecondaryContainer"),
            disabledSecondary = role("SurfaceContainerHighest"),
            disabledOnSecondary = role("OnSurfaceVariant").copy(alpha = .38f),
            disabledSecondaryVariant = role("SurfaceContainerHighest"),
            disabledOnSecondaryVariant = role("OnSurfaceVariant").copy(alpha = .38f),
            secondaryContainer = role("SecondaryContainer"),
            onSecondaryContainer = role("OnSecondaryContainer"),
            secondaryContainerVariant = role("SurfaceContainerHigh"),
            onSecondaryContainerVariant = role("OnSurfaceVariant"),
            tertiaryContainer = role("TertiaryContainer"),
            onTertiaryContainer = role("OnTertiaryContainer"),
            tertiaryContainerVariant = role("SurfaceContainerHigh"),
            background = role("Background"),
            onBackground = role("OnBackground"),
            onBackgroundVariant = Color(captionArgb),
            surface = role("Surface"),
            onSurface = role("OnSurface"),
            surfaceVariant = role("SurfaceVariant"),
            onSurfaceSecondary = role("OnSurfaceVariant"),
            onSurfaceVariantSummary = role("OnSurfaceVariant"),
            onSurfaceVariantActions = role("OnSurfaceVariant"),
            disabledOnSurface = role("OnSurface").copy(alpha = .38f),
            surfaceContainer = role("SurfaceContainer"),
            onSurfaceContainer = role("OnSurface"),
            onSurfaceContainerVariant = role("OnSurfaceVariant"),
            surfaceContainerHigh = role("SurfaceContainerHigh"),
            onSurfaceContainerHigh = role("OnSurface"),
            surfaceContainerHighest = role("SurfaceContainerHighest"),
            onSurfaceContainerHighest = role("OnSurface"),
            outline = role("Outline"),
            dividerLine = role("OutlineVariant"),
            // 宿主 Scrim 是实色，底部面板沿用原有 32% 遮罩透明度。
            windowDimming = role("Scrim").copy(alpha = .32f),
            sliderKeyPoint = role("SecondaryContainer"),
            sliderKeyPointForeground = role("OnSecondaryContainer"),
            sliderBackground = role("SecondaryContainer"),
        )
    }

    @Synchronized fun install(loader: ClassLoader, onApplicationThemeReady: () -> Unit) {
        if (installed) return
        val handles = arrayListOf<io.github.libxposed.api.XposedInterface.HookHandle>()
        try {
            val r = Reader(loader)
            reader = r
            val dialog = requireNotNull(com.reamicro.fix.core.HostDialogBindings.current)
            for ((writer, composerSlot) in dialog.themeWriters()) {
                handles += HookRuntime.hookMethod(writer, object : HookCallback() {
                    override fun before(param: Call) {
                        if (enterApplicationRead(param.args.getOrNull(composerSlot))) {
                            param.setObjectExtra("reamicro.scan.theme.read", true)
                        }
                    }
                    override fun after(param: Call) {
                        if (param.getObjectExtra("reamicro.scan.theme.read") == true) exitApplicationRead()
                    }
                })
                check(HookRuntime.deoptimize(writer))
            }
            handles += HookRuntime.hookMethod(r.ui.method("themeDarkUpdate"), object : HookCallback() {
                override fun before(param: Call) {
                    if ((applicationReadDepth.get() ?: 0) > 0 &&
                        blocksApplicationDarkWrite(param.thisObject, r.ui.value("themeDarkState"))) {
                        param.result = true
                    }
                }
            })
            dialog.themeWriterCallers().forEach { check(HookRuntime.deoptimize(it)) }
            // Capture the outer application MaterialTheme before its content runs. Reader
            // themes nested inside it must not replace the application's dialog palette.
            handles += HookRuntime.hookMethod(dialog.method("applicationTheme"), object : HookCallback() {
                override fun before(param: Call) { checkNotNull(applicationFrames.get()).addLast(false) }
                override fun after(param: Call) {
                    val frames = applicationFrames.get() ?: return
                    if (frames.isNotEmpty()) frames.removeLast()
                }
            })
            handles += HookRuntime.hookMethod(dialog.method("theme"), object : HookCallback() {
                override fun before(param: Call) {
                    val frames = applicationFrames.get() ?: return
                    if (frames.peekLast() != false) return
                    frames.removeLast()
                    frames.addLast(true)
                    val first = applicationCaptured == null
                    if (acceptApplicationScheme(param.args) && first) onApplicationThemeReady()
                }
            })
            check(HookRuntime.deoptimize(dialog.method("applicationTheme")))
            dialog.themeCallers().forEach { check(HookRuntime.deoptimize(it)) }
            for (name in listOf("backgroundAuto", "backgroundDim", "backgroundBright")) {
                handles += HookRuntime.hookMethod(r.ui.method(name), object : HookCallback() {
                    override fun after(param: Call) {
                        if (param.throwable != null) return
                        acceptNativeScheme(param.args.firstOrNull() ?: return)
                    }
                })
            }
            installed = true
            com.reamicro.fix.reload.ModuleResources.cleanup {
                reader = null; captured = null; applicationCaptured = null
                installed = false; warned = false; resolving.remove(); applicationFrames.remove()
                applicationProviders.clear(); applicationReadDepth.remove()
            }
        } catch (error: Throwable) {
            handles.asReversed().forEach { runCatching { it.unhook() }.onFailure(error::addSuppressed) }
            reader = null
            throw error
        }
    }

    internal fun bindApplicationProvider(composer: Any) { applicationProviders[composer] = true }
    internal fun unbindApplicationProvider(composer: Any) { applicationProviders.remove(composer) }
    internal fun enterApplicationRead(composer: Any?): Boolean {
        if (composer == null || applicationProviders[composer] != true) return false
        applicationReadDepth.set((applicationReadDepth.get() ?: 0) + 1)
        return true
    }
    internal fun exitApplicationRead() {
        val depth = (applicationReadDepth.get() ?: 1) - 1
        if (depth == 0) applicationReadDepth.remove() else applicationReadDepth.set(depth)
    }
    internal fun blocksApplicationDarkWrite(receiver: Any?, state: Any): Boolean =
        (applicationReadDepth.get() ?: 0) > 0 && receiver === state
    internal fun acceptNativeScheme(scheme: Any): Snapshot? {
        val r = reader ?: return null
        if (resolving.get() == true || !r.schemeType.isInstance(scheme)) return null
        resolving.set(true)
        return try {
            val next = r.read(scheme, "host/current-theme")
            if (next != captured) captured = next
            next
        } catch (error: Throwable) {
            warn(error)
            null
        } finally { resolving.set(false) }
    }

    fun readerSnapshot(scheme: Any): Snapshot? {
        val r = reader ?: return null
        if (!r.schemeType.isInstance(scheme) || resolving.get() == true) return null
        resolving.set(true)
        return try { r.read(scheme, "host/reader-theme") }
        catch (error: Exception) { warn(error); null }
        finally { resolving.set(false) }
    }

    /** Capture the already-resolved scheme passed to the host's application MaterialTheme. */
    private fun acceptApplicationScheme(arguments: Array<Any?>): Boolean {
        val r = reader ?: return false
        val scheme = arguments.firstOrNull() ?: return false
        if (!r.schemeType.isInstance(scheme) || resolving.get() == true) return false
        resolving.set(true)
        return try {
            val next = r.read(scheme, "host/application-theme")
            if (applicationCaptured != next) {
                applicationCaptured = next
            }
            // A rebuilt root also commits successfully when its palette has not changed.
            applicationRevision++
            true
        } catch (error: Throwable) { warn(error); false }
        finally { resolving.set(false) }
    }

    fun applicationSnapshot(): Snapshot? = applicationCaptured

    /** Keep the last submitted frame while the rebuilt host theme collects its saved palette. */
    fun holdReloadFrame(activity: Activity, onReady: () -> Unit) {
        val expected = applicationCaptured ?: run { onReady(); return }
        val revision = applicationRevision
        val decor = activity.window.decorView
        val observer = decor.viewTreeObserver
        val handler = ModuleResources.handler(Looper.getMainLooper())
        var closed = false
        lateinit var listener: ViewTreeObserver.OnPreDrawListener
        lateinit var timeout: Runnable
        lateinit var release: () -> Unit
        release = fun() {
            if (closed) return
            closed = true
            ModuleResources.removeCleanup(release)
            if (observer.isAlive) observer.removeOnPreDrawListener(listener)
            if (decor.viewTreeObserver !== observer && decor.viewTreeObserver.isAlive)
                decor.viewTreeObserver.removeOnPreDrawListener(listener)
            handler.removeCallbacks(timeout)
            onReady()
            decor.invalidate()
        }
        listener = ViewTreeObserver.OnPreDrawListener {
            val current = applicationCaptured
            if (applicationRevision > revision && current?.roles == expected.roles &&
                current.pageArgb == expected.pageArgb) release()
            closed
        }
        timeout = Runnable { release() }
        observer.addOnPreDrawListener(listener)
        handler.postDelayed(timeout, 800L)
        ModuleResources.cleanup(release)
    }

    /** Bootstrap primitives only: a reload must not retain the retired module loader. */
    fun exportReloadState(): Array<IntArray> = arrayOf(pack(captured), pack(applicationCaptured))

    fun restoreReloadState(state: Any?) {
        val values = state as? Array<*> ?: return
        captured = unpack(values.getOrNull(0))
        applicationCaptured = unpack(values.getOrNull(1))
    }

    private fun pack(value: Snapshot?): IntArray = value?.let {
        (roleNames.map(it.roles::getValue) + listOf(it.pageArgb, it.contentArgb, it.brightArgb,
            it.borderArgb, it.borderVariantArgb, it.captionArgb, if (it.dark) 1 else 0)).toIntArray()
    } ?: intArrayOf()

    private fun unpack(value: Any?): Snapshot? {
        val colors = value as? IntArray ?: return null
        if (colors.size != roleNames.size + 7) return null
        val i = roleNames.size
        return Snapshot(roleNames.mapIndexed { index, name -> name to colors[index] }.toMap(),
            colors[i], colors[i + 1], colors[i + 2], colors[i + 3], colors[i + 4], colors[i + 5],
            colors[i + 6] == 1, "host/reload")
    }

    fun snapshot(context: Context, darkHint: Boolean): Snapshot =
        snapshotOrNull(context, darkHint) ?: unavailable(darkHint)

    fun snapshotOrNull(context: Context, darkHint: Boolean): Snapshot? =
        captured ?: applicationCaptured ?: defaultSnapshot(context, darkHint)

    private fun defaultSnapshot(context: Context, darkHint: Boolean): Snapshot? {
        return try {
            val r = reader ?: synchronized(this) {
                reader ?: Reader(hostLoader(context)).also { reader = it }
            }
            resolving.set(true)
            try { r.defaultSnapshot(darkHint) } finally { resolving.set(false) }
        } catch (e: Throwable) {
            warn(e)
            null
        }
    }

    private fun hostLoader(context: Context): ClassLoader {
        var current = context
        repeat(12) {
            if (current is Activity) return current.classLoader
            val next = (current as? ContextWrapper)?.baseContext ?: return current.classLoader
            if (next === current) return current.classLoader
            current = next
        }
        return current.classLoader
    }

    private fun warn(error: Throwable) {
        if (warned) return
        warned = true
        HookRuntime.log("ReaMicro native colour query unavailable: ${error.message}")
    }

    private class Reader(loader: ClassLoader) {
        val ui = requireNotNull(com.reamicro.fix.core.HostUiBindings.current)
        init { require(ui.loader === loader) }
        val schemeType: Class<*> = ui.method("colorScheme").returnType
        private val roleAccessors = roleNames.associateWith { role ->
            ui.field("color.${role.replaceFirstChar(Char::lowercaseChar)}")
        }
        private var lightDefault: Snapshot? = null
        private var darkDefault: Snapshot? = null
        private val immutableRoles = roleAccessors.values.all { Modifier.isFinal(it.modifiers) }
        private class Current(scheme: Any, val packed: Map<String, Long>, val snapshot: Snapshot) {
            val scheme = WeakReference(scheme)
        }
        @Volatile private var previousCurrent: Current? = null

        private fun argb(packed: Long): Int = ui.call("colorToArgb", packed) as Int

        fun defaultSnapshot(dark: Boolean): Snapshot {
            if (dark) darkDefault?.let { return it } else lightDefault?.let { return it }
            val native = (0..1).map { ui.value("defaultScheme$it") }.single { candidate ->
                !isLightSurface(argb(ui.field("color.surface").getLong(candidate))) == dark
            }
            return read(native, if (dark) "host/default-dark" else "host/default-light").also {
                if (dark) darkDefault = it else lightDefault = it
            }
        }

        fun read(scheme: Any, source: String): Snapshot {
            // The host calls several background getters with the same immutable ColorScheme.
            val previous = if (source == "host/current-theme") previousCurrent else null
            if (immutableRoles && previous != null && previous.scheme.get() === scheme) return previous.snapshot
            val packed = roleAccessors.mapValues { (_, accessor) -> accessor.getLong(scheme) }
            if (previous != null && packed == previous.packed) {
                if (immutableRoles) previousCurrent = Current(scheme, previous.packed, previous.snapshot)
                return previous.snapshot
            }
            fun helper(name: String) = argb(ui.call(name, scheme) as Long)
            val surfaceArgb = argb(packed.getValue("Surface"))
            val value = Snapshot(
                roles = packed.mapValues { argb(it.value) },
                pageArgb = helper("backgroundAuto"),
                contentArgb = helper("backgroundDim"),
                brightArgb = helper("backgroundBright"),
                borderArgb = argb(packed.getValue("SurfaceContainerHigh")),
                borderVariantArgb = helper("borderVariant"),
                captionArgb = helper("onBackgroundVariant"),
                dark = !isLightSurface(surfaceArgb),
                source = source,
            )
            if (source == "host/current-theme") previousCurrent = Current(scheme, packed, value)
            return value
        }

        private fun isLightSurface(argb: Int): Boolean {
            fun linear(channel: Int): Double {
                val value = channel / 255.0
                return if (value <= 0.04045) value / 12.92
                else Math.pow((value + 0.055) / 1.055, 2.4)
            }
            val luminance = linear((argb ushr 16) and 0xff) * 0.2126 +
                linear((argb ushr 8) and 0xff) * 0.7152 +
                linear(argb and 0xff) * 0.0722
            return luminance > 0.179
        }
    }

    private fun unavailable(dark: Boolean): Snapshot {
        val bg = if (dark) 0xff000000.toInt() else 0xffffffff.toInt()
        val fg = if (dark) 0xffffffff.toInt() else 0xff000000.toInt()
        val roles = roleNames.associateWith { role ->
            when (role) {
                "Primary", "Secondary", "Tertiary", "Error" -> fg
                "OnPrimary", "OnSecondary", "OnTertiary", "OnError" -> bg
                else -> if (role.startsWith("On")) fg else bg
            }
        }
        val caption = (fg and 0x00ffffff) or 0x99000000.toInt()
        return Snapshot(roles, bg, bg, bg, caption, caption, caption, dark, "unavailable/neutral")
    }
}

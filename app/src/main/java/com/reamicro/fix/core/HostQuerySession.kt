package com.reamicro.fix.core

import android.os.Build
import com.reamicro.fix.BuildConfig
import com.reamicro.fix.xposed.HookRuntime
import java.io.File
import java.io.RandomAccessFile
import java.util.Collections
import org.luckypray.dexkit.DexKitBridge

/** Queries run during installation/rescan; callbacks use already bound members. */
internal object HostQuerySession {
    private const val SCHEMA = "feature-queries-8"
    private val lock = Any()
    private val local = ThreadLocal<Session?>()
    private var active: Session? = null
    private class Inputs(val loader: ClassLoader, val apks: List<String>, val activity: String) {
        val apk = apks.first()
        val identity = HostDexIdentity.Installed(apks.map(::File))
    }
    @Volatile private var inputs: Inputs? = null
    val mainActivityName: String get() = inputs?.activity ?: HostPackages.DEFAULT_ACTIVITY
    val mainActivityDescriptor: String get() = "L" + mainActivityName.replace('.', '/') + ";"

    /** Called with the package lifecycle's ApplicationInfo before opening any query session. */
    fun configure(loader: ClassLoader, apk: String, splitApks: List<String>, activity: String) = synchronized(lock) {
        val paths = (listOf(apk) + splitApks).map { File(it).absolutePath }.distinct()
        require(apk.isNotBlank() && paths.all { File(it).isFile }) { "Host APK class path unavailable" }
        active?.let { session ->
            require(session.loader === loader && session.apks == paths && mainActivityName == activity) {
                "Cannot replace an active host query class path"
            }
        }
        if (inputs?.let { it.loader === loader && it.apks == paths && it.activity == activity } != true) {
            inputs = Inputs(loader, paths, activity)
        }
    }
    internal fun dexIndex(apk: String): HostDexIndex =
        checkNotNull(local.get()?.takeIf { it.apk == apk }) { "No active query session for this host APK" }.dexIndex()
    val registeredKeys: Set<String> get() = HostQueryRegistry.keys

    /** 安装和重扫时共用本轮查询的缓存，结束后只保留已验证的成员。 */
    internal fun bindingMembers(): HostMembers = local.get()?.members ?: hostMembers()

    /** Values are read-only snapshots, safe to share after the session closes. */
    class Result<out T>(val values: Map<String, String>, val cached: Boolean, val binding: T)

    class Session internal constructor(
        val loader: ClassLoader,
        internal val apk: String,
        internal val dataDir: String,
        private val cache: HostQueryCache?,
        internal val apks: List<String> = listOf(apk),
    ) : AutoCloseable {
        internal val startedAt = System.nanoTime()
        private data class Resolved(val values: Map<String, String>, val cached: Boolean)
        private var bridge: DexKitBridge? = null
        private var bridgeFailure: IllegalStateException? = null
        private val descriptorMembers = lazy(LazyThreadSafetyMode.NONE) { HostMembers() }
        internal val members: HostMembers
            get() {
                check(!closed) { "Query session has been released" }
                return descriptorMembers.value
            }
        private var index: HostDexIndex? = null
        private var closed = false
        private val failed = linkedMapOf<String, Throwable>()
        private val resolved = HashMap<String, Resolved>()
        private var freshQueries = false
        internal fun failures(): Map<String, Throwable> = failed.toMap()
        internal fun hasFreshQueries(): Boolean = freshQueries
        internal fun recordFailure(key: String, error: Throwable) {
            require(key in registeredKeys) { "Unregistered query key: $key" }
            if (failed[key] === error) return
            failed[key] = error
            resolved.remove(key)
            cache?.remove(key)
        }
        internal fun <T> collect(
            keys: Iterable<String>,
            resolve: (String) -> T,
        ): Map<String, T> = buildMap {
            keys.forEach { key ->
                try {
                    put(key, resolve(key))
                } catch (error: Throwable) {
                    recordFailure(key, error)
                    HookRuntime.logError("ReaMicro $key unavailable", error)
                }
            }
        }
        internal fun dexIndex(): HostDexIndex {
            check(!closed) { "Query session has been released" }
            return index ?: HostDexIndex(apks).also { index = it }
        }
        /** Validation resolves the members once. Only descriptors enter the shared cache. */
        fun <T> query(key: String, force: Boolean = false,
            validate: (Map<String, String>) -> T,
            find: (DexKitBridge) -> Map<String, String>,
        ): Result<T> {
            check(!closed) { "Query session has been released" }
            require(key in registeredKeys) { "Unregistered query key: $key" }
            if (!force) {
                failed[key]?.let { throw it }
                val saved = resolved[key] ?: cache?.get(key)?.let { Resolved(it, true) }
                if (saved != null) {
                    try {
                        if (saved.cached && key.startsWith("symbols.")) {
                            val missing = HostScanCoverage.missingCachedRole(key, saved.values)
                            check(missing == null) { "Missing cached symbol: $missing" }
                        }
                        val binding = validate(saved.values)
                        resolved[key] = saved
                        return Result(saved.values, saved.cached, binding)
                    } catch (error: Throwable) {
                        resolved.remove(key)
                        cache?.remove(key)
                        HookRuntime.logError("ReaMicro query cache rejected: $key", error)
                    }
                }
            }
            try {
                val native = requireBridge()
                freshQueries = true
                val values = Collections.unmodifiableMap(LinkedHashMap(find(native)))
                val binding = validate(values)
                failed.remove(key)
                resolved[key] = Resolved(values, false)
                runCatching { cache?.put(key, values) }.onFailure {
                    HookRuntime.logError("ReaMicro query cache store failed: $key", it)
                }
                return Result(values, false, binding)
            } catch (error: Throwable) {
                recordFailure(key, error)
                throw error
            }
        }
        private fun requireBridge(): DexKitBridge {
            bridgeFailure?.let { throw it }
            return bridge ?: try {
                HostDexKit.requireBridge(apks, dataDir).also { bridge = it }
            } catch (error: IllegalStateException) {
                bridgeFailure = error
                throw error
            }
        }

        /** Bootstrap builds its initial and complete profiles from the same validated symbols. */
        internal fun symbols(
            key: String,
            force: Boolean,
            find: (DexKitBridge) -> Map<String, String>,
        ): Map<String, String> {
            check(!closed) { "Query session has been released" }
            require(key.startsWith("symbols."))
            if (!force) resolved[key]?.let { return it.values }
            return query(key, force, validate = { values ->
                values.forEach { (role, descriptor) -> members.bind(role, descriptor, loader) }
            }, find = find).values
        }
        /** Dependent queries must use the validated result from this pass, including a forced rescan. */
        fun dependency(key: String): Map<String, String> =
            checkNotNull(resolved[key]?.values) { "Missing validated query dependency: $key" }

        fun hasCached(key: String): Boolean {
            check(!closed) { "Query session has been released" }
            return key !in failed && (key in resolved || cache?.contains(key) == true)
        }
        override fun close() {
            if (closed) return
            closed = true
            try { bridge?.close() } finally {
                bridge = null
                bridgeFailure = null
                if (descriptorMembers.isInitialized()) descriptorMembers.value.retire()
                index = null
                resolved.clear()
                failed.clear()
                // A bootstrap or forced rescan owns one session. Persist every completed,
                // validated group once, including when a later group fails.
                runCatching { cache?.flush() }.onFailure {
                    HookRuntime.logError("ReaMicro query cache write failed", it)
                }
            }
        }
    }

    fun <T> use(loader: ClassLoader, apk: String, dataDir: String, block: (Session) -> T): T = synchronized(lock) {
        active?.let {
            require(it.loader === loader && it.apk == apk && it.dataDir == dataDir) { "Nested query session belongs to another host" }
            return@synchronized block(it)
        }
        val configured = inputs?.takeIf { it.loader === loader && it.apk == File(apk).absolutePath }
        val apks = configured?.apks ?: listOf(apk)
        val directory = File(dataDir, "files/reamicro_dexkit").apply { mkdirs() }
        // One lock and cache per host app, shared safely by its processes.
        val fileLock = runCatching { RandomAccessFile(File(directory, "queries.lock"), "rw") }.onFailure {
            HookRuntime.logError("ReaMicro cache lock unavailable; using uncached queries", it)
        }.getOrNull()
        val held = runCatching { fileLock?.channel?.tryLock() }.onFailure {
            HookRuntime.logError("ReaMicro cache lock failed; using uncached queries", it)
        }.getOrNull()
        if (held == null && fileLock != null) {
            HookRuntime.logAlways("ReaMicro query cache busy; querying without waiting for another process")
        }
        try {
            val cache = if (held == null) null else {
                // An uncached process opens the DEX through DexKit directly; hashing it
                // beforehand serves no purpose when no cache lock is available.
                val generation = "$SCHEMA:${BuildConfig.BUILD_TIME}:${Build.FINGERPRINT}:${Build.VERSION.SDK_INT}:$mainActivityName"
                val key = runCatching {
                    configured?.identity?.key(generation) ?: HostDexIdentity.key(apks.map(::File), generation)
                }.onFailure {
                    HookRuntime.logError("ReaMicro query cache identity unavailable; using uncached queries", it)
                }.getOrNull()
                key?.let {
                    val file = File(directory, "queries.bin")
                    runCatching { HostQueryCache(file, it) }.getOrElse { error ->
                        HookRuntime.logError("ReaMicro query cache unreadable; rebuilding", error)
                        if (!file.exists() || file.delete()) runCatching { HostQueryCache(file, it) }.getOrNull()
                        else null
                    }
                }
            }
            cache?.retain(registeredKeys)
            Session(loader, apk, dataDir, cache, apks).use { session ->
                active = session
                local.set(session)
                try { block(session) } finally { local.remove(); active = null }
            }
        } finally {
            runCatching { held?.release() }.onFailure { HookRuntime.logError("ReaMicro cache unlock failed", it) }
            runCatching { fileLock?.close() }.onFailure { HookRuntime.logError("ReaMicro cache lock close failed", it) }
        }
    }

}

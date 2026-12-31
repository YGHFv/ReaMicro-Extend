package com.reamicro.fix.core

import com.reamicro.fix.xposed.HookRuntime
import java.util.Collections

/** Compatibility report facade over code queries and a single current-host cache. */
object HostAutoScanner {
    @Volatile private var last: Report? = null
    @Volatile private var loader: ClassLoader? = null
    private data class Snapshot(
        val symbols: Map<String, String>,
        val features: Map<String, Map<String, String>>,
    )

    // Bindings also publish validated logical names such as ThemeKt and selectedText.
    // Compare rescans against the query results alone.
    private class Installation(val scan: Snapshot, val bindings: Map<String, String>)

    @Volatile private var latest: Snapshot? = null
    @Volatile private var installed: Installation? = null

    data class Report(val total: Int, val succeeded: Int, val failures: List<String>, val cached: Boolean,
        val durationMs: Long, val unchanged: Boolean, val profile: HostProfile.Parsed?,
        val complete: Boolean = true,
        val featureTotal: Int = 0,
        val featureSucceeded: Int = 0,
        val runtimeFailures: List<String> = failures,
        val catalogUnresolved: List<String> = emptyList()) {
        val functionalityComplete: Boolean get() = profile != null && featureTotal > 0 &&
            featureSucceeded == featureTotal && runtimeFailures.isEmpty()
        fun summary(): String = "DexKit 功能查询 $featureSucceeded/$featureTotal，符号目录 $succeeded/$total，" +
            "功能错误 ${runtimeFailures.size} 项，目录未解析 ${catalogUnresolved.size} 项" +
            if (cached) "（缓存）" else "（${durationMs}ms）"
    }

    /** Resolve the base members first. Only report feature coverage after the bindings run. */
    internal fun bootstrap(classLoader: ClassLoader, apk: String, dataDir: String): HostProfile.Parsed? {
        loader = classLoader
        last = null
        latest = null
        installed = null
        return runCatching {
            HostQuerySession.use(classLoader, apk, dataDir) { session ->
                val base = baseSymbols(session, force = false)
                val profile = toProfile(base)
                latest = Snapshot(Collections.unmodifiableMap(base), emptyMap())
                profile
            }
        }.onFailure { HookRuntime.logError("ReaMicro base symbol query failed", it) }.getOrNull()
    }

    private fun baseSymbols(session: HostQuerySession.Session, force: Boolean): MutableMap<String, String> {
        val types = session.symbols("symbols.types", force, HostSemanticQueries::queryTypes)
        val values = types.toMutableMap()
        for (group in HostSemanticQueries.groups) {
            runCatching {
                session.symbols("symbols.$group", force) { bridge ->
                    HostSemanticQueries.queryGroup(bridge, types, group)
                }
            }.onSuccess(values::putAll).onFailure {
                HookRuntime.logError("ReaMicro semantic query group failed: $group", it)
            }
        }
        runCatching {
            session.symbols("symbols.records", force) { HostRecordQueries.query(session.apk, values) }
        }.onSuccess { records ->
            // Accessors inferred from field usage only fill gaps in the method queries.
            records.forEach { (key, descriptor) -> values.putIfAbsent(key, descriptor) }
        }.onFailure { HookRuntime.logError("ReaMicro record property query failed", it) }
        return values
    }

    internal fun missingFeatures(): Set<String> = HostQueryRegistry.featureKeys - latest?.features.orEmpty().keys

    /** Rescans can replace the candidate snapshot, never the callbacks already installed. */
    internal fun markInstalled() {
        installed = latest?.let { Installation(it, HostSymbols.exactDescriptors) }
        last = last?.copy(unchanged = installed != null)
    }

    fun snapshot(): Report? = last
    internal fun installedDescriptor(key: String): String? {
        val current = installed ?: return null
        return current.scan.symbols[key] ?: current.bindings[key]
    }
    internal fun queriedDescriptors(): Map<String, String>? = latest?.symbols
    fun cachedProfile(apk: String, dataDir: String): Report? = scanInternal(apk, dataDir, false, true)
    fun restoreCachedReport(apk: String, dataDir: String): Report? = last ?: cachedProfile(apk, dataDir)
    fun scan(apk: String, dataDir: String, force: Boolean = false): Report? = scanInternal(apk, dataDir, force, false)

    private fun scanInternal(apk: String, dataDir: String, force: Boolean, cacheOnly: Boolean): Report? {
        val started = System.nanoTime()
        return try {
            val activeLoader = requireNotNull(loader) { "Host query classloader is not configured" }
            HostQuerySession.use(activeLoader, apk, dataDir) { session ->
                if (cacheOnly && HostQueryRegistry.keys.any { it.startsWith("symbols.") && !session.hasCached(it) }) {
                    return@use null
                }
                val values = baseSymbols(session, force)
                val queryErrors = linkedSetOf<String>()
                val features = HostBindingBootstrap.snapshots().toMutableMap()
                if (force) rescanFeatures(session, values, features)
                val failuresByKey = session.failures()
                failuresByKey.forEach { (key, error) ->
                    features.remove(key)
                    queryErrors += "$key: ${error.javaClass.simpleName}: ${error.message}"
                }
                val allCached = !force && !session.hasFreshQueries() && failuresByKey.isEmpty()
                HostSemanticFeatureExports.query(features).forEach { (key, descriptor) ->
                    val previous = values.putIfAbsent(key, descriptor)
                    if (previous != null && previous != descriptor) queryErrors += "$key: feature query conflicts with base descriptor"
                }
                val expected = HostScanCoverage.catalogKeys +
                    HostSemanticCatalog.optionalMethods.map { "method:${it.id}" }.filter { it in values }
                val catalogUnresolved = (expected - values.keys).sorted()
                val requiredFeatures = HostQueryRegistry.featureKeys
                val runtimeFailures = HostScanCoverage.failures(requiredFeatures, features.keys, values.keys, queryErrors.toList())
                val failures = runtimeFailures + catalogUnresolved
                val candidate = Snapshot(Collections.unmodifiableMap(values), features)
                val installedScan = installed?.scan
                val unchanged = candidate == installedScan
                val report = Report(
                    total = expected.size,
                    succeeded = expected.size - catalogUnresolved.size,
                    failures = failures,
                    cached = allCached,
                    durationMs = (System.nanoTime() - session.startedAt) / 1_000_000,
                    unchanged = unchanged,
                    profile = toProfile(values),
                    complete = failures.isEmpty(),
                    featureTotal = requiredFeatures.size,
                    featureSucceeded = features.keys.count { it in requiredFeatures },
                    runtimeFailures = runtimeFailures,
                    catalogUnresolved = catalogUnresolved,
                )
                latest = if (unchanged) installedScan else candidate
                last = report
                HookRuntime.logAlways("ReaMicro ${report.summary()}")
                report
            }
        } catch (error: Throwable) {
            if (installed == null) latest = null
            HookRuntime.logError("ReaMicro semantic query failed", error)
            Report(1, 0, listOf("${error.javaClass.simpleName}: ${error.message}"), false,
                (System.nanoTime() - started) / 1_000_000, false, null, false).also { last = it }
        }
    }

    /** Keep dependency order. A failed lookup must not fall back to an earlier snapshot. */
    private fun rescanFeatures(
        session: HostQuerySession.Session,
        base: Map<String, String>,
        features: MutableMap<String, Map<String, String>>,
    ) {
        fun refreshGroup(keys: Collection<String>, resolve: () -> Map<String, Map<String, String>>) {
            keys.forEach { features.remove(it) }
            try {
                features.putAll(resolve())
            } catch (error: Throwable) {
                keys.forEach { session.recordFailure(it, error) }
                HookRuntime.logError("ReaMicro rescan failed: ${keys.joinToString()}", error)
            }
        }
        fun refresh(key: String, resolve: () -> Map<String, String>) {
            refreshGroup(listOf(key)) { mapOf(key to resolve()) }
        }
        fun ui() = features.getValue(HostUiBindings.KEY)

        refresh("reader.controls") {
            session.query("reader.controls", force = true,
                validate = { HostReaderFeatures.restore(it, session.loader) },
                find = HostReaderFeatures::query).values
        }
        if (HostSettingsFeatures.initializationAttempted) refresh("settings.entry") {
            session.query("settings.entry", force = true,
                validate = { HostSettingsFeatures.restore(it, session.loader) },
                find = { HostSettingsFeatures.query(it, session.apk) }).values
        }
        if (HostUiBindings.initializationAttempted) refresh(HostUiBindings.KEY) {
            session.query(HostUiBindings.KEY, force = true,
                validate = { HostUiBindings.restore(it, session.loader) },
                find = { bridge -> HostNativeUiQueries.query(bridge, session.apk,
                    features.getValue("reader.controls"), features.getValue("settings.entry")) }).values
        }
        if (HostRuntimeBindings.initializationAttempted) refreshGroup(HostRuntimeBindings.QUERY_KEYS) {
            HostRuntimeBindings.rescan(session)
        }
        if (HostIntegrationBindings.initializationAttempted) refreshGroup(HostIntegrationBindings.QUERY_KEYS) {
            HostIntegrationBindings.rescan(session)
        }
        if (HostBookBindings.initializationAttempted) refresh(HostBookBindings.KEY) {
            HostBookBindings.rescan(session, base)
        }
        if (HostSyncBindings.initializationAttempted) refresh(HostSyncBindings.QUERY_KEY) {
            HostSyncBindings.rescan(session, base)
        }
        if (HostBookCoverBindings.initializationAttempted) refresh(HostBookCoverBindings.KEY) {
            HostBookCoverBindings.rescan(session, base)
        }
        if (HostReaderGuardBindings.initializationAttempted) refreshGroup(HostReaderGuardBindings.QUERY_KEYS) {
            HostReaderGuardBindings.rescan(session, base)
        }
        if (HostReaderMenuBindings.initializationAttempted) refresh(HostReaderMenuBindings.KEY) {
            HostReaderMenuBindings.rescan(session, base, ui())
        }
        if (HostTypographyBindings.initializationAttempted) refresh(HostTypographyBindings.KEY) {
            HostTypographyBindings.rescan(session, base, ui())
        }
        if (HostStorageBindings.initializationAttempted) refreshGroup(HostStorageBindings.QUERY_KEYS) {
            HostStorageBindings.rescan(session, base)
        }
        if (HostSelectionBindings.initializationAttempted) refresh(HostSelectionBindings.KEY) {
            HostSelectionBindings.rescan(session, base, ui())
        }
        if (HostHighlightDomBindings.initializationAttempted) refresh(HostHighlightDomBindings.KEY) {
            HostHighlightDomBindings.rescan(session, base)
        }
        if (HostHighlightTextBindings.initializationAttempted) refresh(HostHighlightTextBindings.KEY) {
            HostHighlightTextBindings.rescan(session, base)
        }
        if (HostReaderRenderBindings.initializationAttempted) refresh(HostReaderRenderBindings.KEY) {
            HostReaderRenderBindings.rescan(session, base)
        }
        if (HostReaderRecordBindings.initializationAttempted) refresh(HostReaderRecordBindings.KEY) {
            HostReaderRecordBindings.rescan(session, base)
        }
        if (HostReaderPositionBindings.initializationAttempted) refresh(HostReaderPositionBindings.KEY) {
            HostReaderPositionBindings.rescan(session, base)
        }
        if (HostReaderExtrasBindings.initializationAttempted) refreshGroup(HostReaderExtrasBindings.QUERY_KEYS) {
            HostReaderExtrasBindings.rescan(session, base)
        }
        if (HostAccountBindings.initializationAttempted) refreshGroup(HostAccountBindings.QUERY_KEYS) {
            HostAccountBindings.rescan(session, base)
        }
        if (HostCrashBindings.initializationAttempted) refresh(HostCrashBindings.KEY) {
            HostCrashBindings.rescan(session)
        }
        if (HostCompositionBindings.initializationAttempted) refresh(HostCompositionBindings.KEY) {
            HostCompositionBindings.rescan(session, ui())
        }
        if (HostDialogBindings.initializationAttempted) refresh(HostDialogBindings.KEY) {
            HostDialogBindings.rescan(session, ui(), features.getValue(HostCompositionBindings.KEY))
        }
        if (HostBrowserBindings.initializationAttempted) refresh(HostBrowserBindings.KEY) {
            HostBrowserBindings.rescan(session, ui())
        }
        if (HostProfileBindings.initializationAttempted) refresh(HostProfileBindings.KEY) {
            HostProfileBindings.rescan(session, base, ui())
        }
        if (HostBookUiBindings.initializationAttempted) refreshGroup(HostBookUiBindings.QUERY_KEYS) {
            HostBookUiBindings.rescan(session, base)
        }
        if (HostGraphicsBindings.initializationAttempted) refresh(HostGraphicsBindings.KEY) {
            HostGraphicsBindings.rescan(session, base)
        }
        if (HostDiscoverBindings.initializationAttempted) refresh(HostDiscoverBindings.KEY) {
            HostDiscoverBindings.rescan(session, base, ui(), features.getValue(HostGraphicsBindings.KEY))
        }
        if (HostReaderScrollBindings.initializationAttempted) refresh(HostReaderScrollBindings.KEY) {
            HostReaderScrollBindings.rescan(session, base)
        }
        if (HostReaderPagerBindings.initializationAttempted) refresh(HostReaderPagerBindings.KEY) {
            HostReaderPagerBindings.rescan(session, base)
        }
        if (HostEpubServicesBindings.initializationAttempted) refreshGroup(HostEpubServicesBindings.QUERY_KEYS) {
            HostEpubServicesBindings.rescan(session, base)
        }
        if (HostHomeSearchBindings.initializationAttempted) refresh(HostHomeSearchBindings.KEY) {
            HostHomeSearchBindings.rescan(session, base, ui())
        }
        if (HostWorkBindings.initializationAttempted) refresh(HostWorkBindings.KEY) {
            HostWorkBindings.rescan(session, base)
        }
        if (HostEpubSourceBindings.initializationAttempted) refresh(HostEpubSourceBindings.KEY) {
            HostEpubSourceBindings.rescan(session, base, features.getValue(HostHighlightDomBindings.KEY))
        }
        if (HostEpubRuntimeBindings.initializationAttempted) refresh(HostEpubRuntimeBindings.KEY) {
            HostEpubRuntimeBindings.rescan(session, base)
        }
        if (HostHighlightUiBindings.initializationAttempted) refresh(HostHighlightUiBindings.KEY) {
            HostHighlightUiBindings.rescan(session, base)
        }
        if (HostReaderWindowBindings.initializationAttempted) refresh(HostReaderWindowBindings.KEY) {
            HostReaderWindowBindings.rescan(session, base)
        }
        if (HostReaderLifecycleBindings.initializationAttempted) refresh(HostReaderLifecycleBindings.KEY) {
            HostReaderLifecycleBindings.rescan(session, base)
        }
        if (HostParagraphCommentBindings.initializationAttempted) refresh(HostParagraphCommentBindings.KEY) {
            HostParagraphCommentBindings.rescan(session, base)
        }
        if (HostAssociationBindings.initializationAttempted) refresh(HostAssociationBindings.KEY) {
            HostAssociationBindings.rescan(session, base)
        }
        if (HostManualEditBindings.initializationAttempted) refreshGroup(HostManualEditBindings.QUERY_KEYS) {
            HostManualEditBindings.rescan(session, ui(),
                features.getValue(HostAssociationBindings.KEY),
                features.getValue("runtime.navigation"))
        }
        if (HostGlobalFontBindings.initializationAttempted) refresh(HostGlobalFontBindings.KEY) {
            HostGlobalFontBindings.rescan(session, base, ui(),
                features.getValue("reader.fontCompletion"),
                features.getValue(HostReaderMenuBindings.KEY))
        }
        if (HostHomeBindings.initializationAttempted) refreshGroup(HostHomeBindings.QUERY_KEYS) {
            HostHomeBindings.rescan(session, base, ui())
        }
    }

    private fun toProfile(values: Map<String, String>): HostProfile.Parsed {
        val classes = linkedMapOf<String, String>()
        val aliases = linkedMapOf<String, String>()
        val methods = linkedMapOf<String, String>()
        val owners = linkedMapOf<String, String>()
        val fields = linkedMapOf<String, String>()
        val primary = HashSet<String>()
        values.forEach { (key, descriptor) ->
            val logical = key.substringAfter(':')
            when {
                key.startsWith("class:") -> {
                    val name = descriptor.removePrefix("L").removeSuffix(";").replace('/', '.')
                    if (!logical.startsWith("ReaMicro") && primary.add(name)) classes[logical] = name else aliases[logical] = name
                }
                key.startsWith("method:") -> HostMemberDescriptor(descriptor, '(').let {
                    methods[logical] = it.name
                    owners[logical] = it.className
                }
                key.startsWith("field:") -> fields[logical] = HostMemberDescriptor(descriptor, ':').name
            }
        }
        return HostProfile.Parsed(classes, methods, fields, aliases, owners)
    }
}

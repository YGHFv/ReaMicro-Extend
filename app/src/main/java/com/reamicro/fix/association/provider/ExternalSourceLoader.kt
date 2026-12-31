package com.reamicro.fix.association.provider

import android.content.Context
import android.os.Build
import android.system.Os
import com.reamicro.fix.xposed.HookRuntime
import dalvik.system.DexClassLoader
import java.io.File
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import org.json.JSONObject

object ExternalSourceLoader {
    private const val SOURCE_DIR = "reamicro_sources"
    private const val BUNDLED_SYNC_STATE_DIR = ".bundled_sync_state"
    private const val BUNDLED_SOURCE_ASSET_DIR = "reamicro_sources"
    private const val MODULE_PACKAGE_NAME = "com.reamicro.fix"
    private const val MANIFEST_ENTRY = "manifest.json"
    private const val API_VERSION = 1
    private val sourceExtensions = setOf("rmsource", "apk", "jar", "dex")

    private data class SourceFile(
        val file: File,
        val device: Long,
        val inode: Long,
        val size: Long,
        val modified: Long,
        val changed: Long,
        val dexManifest: String?,
    )

    private class Sources(val files: List<SourceFile>, parent: ClassLoader) {
        val entries by lazy { files.mapNotNull { loadProvider(it, parent) } }
    }

    private var cached: Sources? = null
    @Volatile private var moduleApkPath: String? = null

    fun configure(moduleApkPath: String?) {
        if (!moduleApkPath.isNullOrBlank()) {
            this.moduleApkPath = moduleApkPath
        }
    }

    fun load(context: Context?): List<BookAssociationSearchProvider> =
        loadEntries(context).filterIsInstance<BookAssociationSearchProvider>()
            .distinctBy { it.source.id }

    fun loadFeatures(context: Context?): List<ExternalFeatureProvider> =
        loadEntries(context).filterIsInstance<ExternalFeatureProvider>()
            .distinctBy { it.id }

    @Synchronized fun invalidate() {
        cached = null
    }

    private fun loadEntries(context: Context?): List<Any> {
        context ?: return emptyList()
        val sourceDir = File(context.filesDir, SOURCE_DIR)
        syncBundledSources(context, sourceDir)
        val parent = ExternalSourceLoader::class.java.classLoader ?: context.classLoader
        val sources = currentSources(sourceDir, parent)
        return sources.entries
    }

    @Synchronized private fun currentSources(sourceDir: File, parent: ClassLoader): Sources {
        val files = sourceDir.listFiles()
            ?.filter { it.isFile && it.extension.lowercase() in sourceExtensions }
            ?.sortedBy { it.name }
            ?.mapNotNull { file ->
                runCatching { sourceFile(file) }.getOrElse {
                    log("skip ${file.name}: ${it.message}")
                    null
                }
            }
            .orEmpty()
        return cached?.takeIf { it.files == files } ?: Sources(files, parent).also { cached = it }
    }

    private fun sourceFile(file: File): SourceFile {
        check(!file.canWrite() || file.setReadOnly()) { "cannot make source read-only" }
        val stat = Os.stat(file.absolutePath)
        val changed = if (Build.VERSION.SDK_INT >= 27) {
            stat.st_ctim.tv_sec * 1_000_000_000L + stat.st_ctim.tv_nsec
        } else {
            stat.st_ctime
        }
        val manifest = if (file.extension.equals("dex", ignoreCase = true)) {
            File(file.parentFile, file.nameWithoutExtension + ".json").readText()
        } else null
        return SourceFile(file, stat.st_dev, stat.st_ino, stat.st_size, file.lastModified(), changed, manifest)
    }

    private fun syncBundledSources(context: Context, sourceDir: File) {
        if (syncBundledSourcesFromModuleApk(sourceDir)) return

        val moduleContext = runCatching {
            context.createPackageContext(MODULE_PACKAGE_NAME, Context.CONTEXT_IGNORE_SECURITY)
        }.getOrElse {
            log("bundled source sync skipped: module context unavailable: ${it.message}")
            return
        }
        val names = runCatching {
            moduleContext.assets.list(BUNDLED_SOURCE_ASSET_DIR)?.toList().orEmpty()
        }.getOrElse {
            log("bundled source list failed: ${it.message}")
            emptyList()
        }.filter { it.substringAfterLast('.', "").lowercase() in sourceExtensions }
        if (names.isEmpty()) return

        val appUpdatedAt = runCatching {
            context.packageManager.getPackageInfo(MODULE_PACKAGE_NAME, 0).lastUpdateTime
        }.getOrDefault(0L)
        if (!sourceDir.isDirectory && !sourceDir.mkdirs()) {
            log("bundled source sync skipped: cannot create ${sourceDir.absolutePath}")
            return
        }

        names.forEach { name ->
            runCatching {
                val bytes = moduleContext.assets.open("$BUNDLED_SOURCE_ASSET_DIR/$name").use { it.readBytes() }
                val crc = CRC32().apply { update(bytes) }.value
                writeBundledSourceIfNeeded(sourceDir, name, appUpdatedAt, bytes.size.toLong(), crc) { bytes }
            }.onFailure {
                log("bundled source $name sync failed: ${it.message}")
            }
        }
    }

    private fun syncBundledSourcesFromModuleApk(sourceDir: File): Boolean {
        val apkFile = File(moduleApkPath ?: return false)
        if (!apkFile.isFile) {
            log("bundled source APK unavailable: ${apkFile.absolutePath}")
            return false
        }
        val appUpdatedAt = apkFile.lastModified()
        return runCatching {
            ZipFile(apkFile).use { zip ->
                val entries = zip.entries().asSequence()
                    .filter { entry -> entry.isBundledSourceAsset() }
                    .sortedBy { it.name }
                    .toList()
                if (entries.isEmpty()) return true
                if (!sourceDir.isDirectory && !sourceDir.mkdirs()) {
                    log("bundled source sync skipped: cannot create ${sourceDir.absolutePath}")
                    return true
                }
                entries.forEach { entry ->
                    val name = entry.name.substringAfterLast('/')
                    writeBundledSourceIfNeeded(sourceDir, name, appUpdatedAt, entry.size, entry.crc) {
                        zip.getInputStream(entry).use { it.readBytes() }
                    }
                }
            }
            true
        }.getOrElse {
            log("bundled source APK sync failed: ${it.message}")
            false
        }
    }

    private fun ZipEntry.isBundledSourceAsset(): Boolean {
        if (isDirectory) return false
        val prefix = "assets/$BUNDLED_SOURCE_ASSET_DIR/"
        if (!name.startsWith(prefix)) return false
        val fileName = name.substringAfterLast('/')
        if (fileName.isBlank() || fileName.contains("..")) return false
        return fileName.substringAfterLast('.', "").lowercase() in sourceExtensions
    }

    @Synchronized private fun writeBundledSourceIfNeeded(
        sourceDir: File,
        name: String,
        bundledUpdatedAt: Long,
        size: Long,
        crc: Long,
        readBytes: () -> ByteArray,
    ) {
        val target = File(sourceDir, name)
        val bundledVersion = "$bundledUpdatedAt:$size:$crc"
        val stateFile = File(File(sourceDir, BUNDLED_SYNC_STATE_DIR), "${safeStateName(name)}.version")
        val previousBundledVersion = stateFile.takeIf { it.isFile }
            ?.let { file -> runCatching { file.readText() }.getOrNull() }
        if (target.isFile && previousBundledVersion == bundledVersion) return
        val temp = File.createTempFile(".bundled-", ".tmp", sourceDir)
        try {
            temp.outputStream().use { output ->
                check(temp.setReadOnly()) { "cannot make bundled source read-only" }
                output.write(readBytes())
                output.fd.sync()
            }
            if (bundledUpdatedAt > 0L) temp.setLastModified(bundledUpdatedAt)
            check(temp.renameTo(target)) { "cannot replace bundled source" }
        } finally {
            temp.delete()
        }
        stateFile.parentFile?.mkdirs()
        runCatching { stateFile.writeText(bundledVersion) }
            .onFailure { log("bundled source $name state write failed: ${it.message}") }
        log("bundled source synced $name")
    }

    private fun safeStateName(name: String): String =
        name.replace(Regex("[^A-Za-z0-9_.-]+"), "_")

    private fun loadProvider(source: SourceFile, parentClassLoader: ClassLoader): Any? = runCatching {
        val file = source.file
        val manifest = source.dexManifest?.let { JSONObject(it) } ?: readArchiveManifest(file)
        val apiVersion = manifest.optInt("apiVersion", -1)
        if (apiVersion != API_VERSION) {
            log("skip ${file.name}: unsupported apiVersion=$apiVersion")
            return@runCatching null
        }
        val entryClass = manifest.optString("entryClass").trim()
        if (entryClass.isBlank()) {
            log("skip ${file.name}: missing entryClass")
            return@runCatching null
        }
        val loader = DexClassLoader(file.absolutePath, null, null, parentClassLoader)
        val instance = loader.loadClass(entryClass)
            .getDeclaredConstructor()
            .apply { isAccessible = true }
            .newInstance()
        val searchProvider = instance as? BookAssociationSearchProvider
        val featureProvider = instance as? ExternalFeatureProvider
        if (searchProvider == null && featureProvider == null) {
            error("$entryClass does not implement a supported source interface")
        }
        if (searchProvider != null && (searchProvider.source.id.isBlank() || searchProvider.source.displayName.isBlank())) {
            error("$entryClass has blank source metadata")
        }
        val declaredId = manifest.optString("id").trim()
        if (searchProvider != null && declaredId.isNotBlank() && declaredId != searchProvider.source.id) {
            error("source id mismatch: manifest=$declaredId entry=${searchProvider.source.id}")
        }
        if (featureProvider != null && declaredId.isNotBlank() && declaredId != featureProvider.id) {
            error("feature id mismatch: manifest=$declaredId entry=${featureProvider.id}")
        }
        val entryId = searchProvider?.source?.id ?: featureProvider?.id ?: entryClass
        val capabilities = buildList {
            if (searchProvider != null) add("search")
            if (featureProvider != null) addAll(featureProvider.capabilities)
        }.joinToString("+")
        log("loaded $entryId ($capabilities) from ${file.name}")
        instance
    }.getOrElse { error ->
        log("failed to load ${source.file.name}: ${error.message}")
        null
    }

    private fun readArchiveManifest(file: File): JSONObject {
        ZipFile(file).use { zip ->
            check(zip.getEntry("classes.dex") != null) { "missing classes.dex" }
            val entry = zip.getEntry(MANIFEST_ENTRY) ?: error("missing $MANIFEST_ENTRY")
            return JSONObject(zip.getInputStream(entry).bufferedReader().use { it.readText() })
        }
    }

    private fun log(message: String) {
        runCatching { HookRuntime.log("ReaMicro LSP external source $message") }
    }
}

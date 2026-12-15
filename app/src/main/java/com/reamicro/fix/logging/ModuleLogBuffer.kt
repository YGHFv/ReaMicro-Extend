package com.reamicro.fix.logging

import android.content.Context
import android.util.Log
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.SimpleDateFormat
import java.util.Date
import java.util.IdentityHashMap
import java.util.Locale

data class ModuleLogEntry(
    val at: Long,
    val level: String,
    val tag: String,
    val message: String,
)

private const val MAX_MEMORY_ENTRIES = 500

object ModuleLogBuffer {
    private const val FILE_NAME = "module-log.txt"

    private val lock = Any()
    private val entries = ArrayDeque<ModuleLogEntry>()
    private val io = com.reamicro.fix.reload.ModuleResources.pool(1) { runnable ->
        Thread(runnable, "ReaMicroLogWriter").apply { isDaemon = true }
    }

    @Volatile private var logFile: ModuleLogFile? = null

    fun attach(context: Context) {
        if (logFile != null) return
        synchronized(lock) {
            if (logFile == null) {
                logFile = runCatching { ModuleLogFile(File(context.applicationContext.filesDir, FILE_NAME)) }.getOrNull()
            }
        }
    }

    fun record(level: String, tag: String, message: String) {
        val entry = ModuleLogEntry(System.currentTimeMillis(), level, tag, message)
        synchronized(lock) {
            entries.addLast(entry)
            while (entries.size > MAX_MEMORY_ENTRIES) entries.removeFirst()
            enqueue { append(entry) }
        }
    }

    fun snapshot(): List<ModuleLogEntry> = synchronized(lock) { entries.toList() }.asReversed()

    fun size(): Int = synchronized(lock) { entries.size }

    fun delete(targets: Collection<ModuleLogEntry>): Int = synchronized(lock) {
        if (targets.isEmpty()) return 0
        val removed = java.util.Collections.newSetFromMap(IdentityHashMap<ModuleLogEntry, Boolean>())
        for (target in targets) {
            val entry = entries.firstOrNull { it === target && it !in removed }
                ?: entries.firstOrNull { it == target && it !in removed }
                ?: continue
            removed.add(entry)
        }
        if (removed.isEmpty()) return 0
        entries.removeAll { it in removed }
        enqueue { delete(removed) }
        removed.size
    }

    fun clear() = synchronized(lock) {
        entries.clear()
        enqueue { clear() }
    }

    fun filePath(): String? = logFile?.file?.takeIf { it.exists() }?.absolutePath

    // Queue while holding the same lock that orders the in-memory changes.
    private fun enqueue(write: ModuleLogFile.() -> Unit) {
        val target = logFile ?: return
        runCatching {
            io.execute {
                runCatching { target.write() }.onFailure { Log.w(LOG_TAG, "module log write failed", it) }
            }
        }.onFailure { Log.w(LOG_TAG, "module log enqueue failed", it) }
    }

    private const val LOG_TAG = "ReaMicroLog"
}

/** Confined to the log writer. Only successfully appended records belong to this session. */
internal class ModuleLogFile(val file: File) {
    private val timeFormat = SimpleDateFormat("MM-dd HH:mm:ss.SSS", Locale.getDefault())
    private val written = ArrayDeque<ModuleLogEntry>()

    private fun format(entry: ModuleLogEntry): String =
        "${timeFormat.format(Date(entry.at))} ${entry.level}/${entry.tag}: ${entry.message}\n"

    fun append(entry: ModuleLogEntry) {
        if (file.length() > 256 * 1024L) {
            val kept = file.readLines().takeLast(MAX_MEMORY_ENTRIES)
            replace(kept.joinToString("\n", postfix = "\n"))
        }
        file.appendText(format(entry))
        written.addLast(entry)
        if (written.size > MAX_MEMORY_ENTRIES) written.removeFirst()
    }

    fun delete(removed: Set<ModuleLogEntry>) {
        if (!file.isFile || written.none { it in removed }) return
        val text = file.readText()
        val kept = StringBuilder(text)
        var end = text.length
        // Stop at the history/rotation boundary, even if an earlier line looks identical.
        for (entry in written.asReversed()) {
            val record = format(entry)
            val start = end - record.length
            if (start < 0 || !text.regionMatches(start, record, 0, record.length)) break
            if (entry in removed) kept.delete(start, end)
            end = start
        }
        if (kept.length != text.length) replace(kept.toString())
        written.removeAll { it in removed }
    }

    fun clear() {
        Files.deleteIfExists(file.toPath())
        written.clear()
    }

    private fun replace(text: String) {
        if (text.isEmpty()) {
            Files.deleteIfExists(file.toPath())
            return
        }
        val temp = File.createTempFile("module-log-", ".tmp", file.parentFile)
        try {
            temp.writeText(text)
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temp.delete()
        }
    }
}

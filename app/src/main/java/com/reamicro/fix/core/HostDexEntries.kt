package com.reamicro.fix.core

import java.io.DataInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import org.luckypray.dexkit.DexKitBridge

private val hostDexEntryName = Regex("classes(?:[0-9]+)?\\.dex")

internal fun ZipFile.hostDexEntries(requireDex: Boolean = true): List<ZipEntry> {
    val candidates = entries().asSequence().filter {
        it.name.startsWith("classes") && !it.isDirectory && hostDexEntryName.matches(it.name)
    }.toList()
    val byName = candidates.associateBy { it.name }
    require(byName.size == candidates.size) { "Host APK contains duplicate DEX entries" }
    require(!requireDex || byName.isNotEmpty()) { "Host APK contains no DEX" }
    return (1..byName.size).map { index ->
        val name = if (index == 1) "classes.dex" else "classes$index.dex"
        requireNotNull(byName[name]) { "Host APK DEX sequence is not contiguous: $name" }
    }
}

internal fun ZipFile.readHostDex(entry: ZipEntry): ByteArray {
    require(entry.size in 1L..Int.MAX_VALUE.toLong()) { "Invalid DEX size for ${entry.name}" }
    val bytes = ByteArray(entry.size.toInt())
    DataInputStream(getInputStream(entry)).use { input ->
        input.readFully(bytes)
        check(input.read() == -1) { "Unexpected trailing data in ${entry.name}" }
    }
    return bytes
}

internal fun openHostDexBridge(apks: List<String>): DexKitBridge {
    require(apks.isNotEmpty()) { "Host APK path unavailable" }
    val bridge = ZipFile(apks.first()).use { zip ->
        val entries = zip.hostDexEntries()
        val splitDex = apks.drop(1).flatMap { path ->
            ZipFile(path).use { split -> split.hostDexEntries(requireDex = false).map(split::readHostDex) }
        }
        if (splitDex.isEmpty()) DexKitBridge.create(apks.first())
        else DexKitBridge.create((entries.map(zip::readHostDex) + splitDex).toTypedArray())
    }
    try {
        check(bridge.isValid && bridge.getDexNum() > 0) { "Host APK contains no readable DEX" }
        bridge.setThreadNum(Runtime.getRuntime().availableProcessors().coerceIn(1, 2))
        return bridge
    } catch (error: Throwable) {
        bridge.close()
        throw error
    }
}

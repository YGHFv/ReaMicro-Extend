package com.reamicro.fix.core

import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.channels.Channels
import java.nio.charset.CodingErrorAction
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.StandardCopyOption
import java.util.zip.CRC32

/** One bounded current-host snapshot. The owner serializes access across processes and logs I/O failures. */
internal class HostQueryCache(file: File, private val identity: String) {
    private data class Entry(val values: Map<String, String>, val encodedBytes: Int)
    private val file = file.absoluteFile
    private val entries = linkedMapOf<String, Entry>()
    private var dirty = false
    private var encodedBytes = 0

    init {
        encodedBytes = 24 + checkedSize(identity, "identity", allowEmpty = false)
        read()?.let { bytes ->
            val (savedIdentity, savedEntries) = decode(bytes)
            if (savedIdentity == identity) {
                entries.putAll(savedEntries)
                encodedBytes += savedEntries.values.sumOf { it.encodedBytes }
            } else dirty = true
        }
    }

    @Synchronized fun contains(key: String): Boolean = key in entries

    // Entries own their maps and are replaced as a whole, including after a rescan.
    @Synchronized fun get(key: String): Map<String, String>? =
        entries[key]?.values?.let { java.util.Collections.unmodifiableMap(it) }

    /** Validation precedes mutation, including the size of the complete resulting snapshot. */
    @Synchronized fun put(key: String, values: Map<String, String>) {
        var entryBytes = 8L + checkedSize(key, "feature key", allowEmpty = false)
        if (values.size > MAX_VALUES_PER_ENTRY) throw IOException("Too many query values: ${values.size}")
        val snapshot = linkedMapOf<String, String>()
        values.forEach { (name, value) ->
            entryBytes += 8L + checkedSize(name, "value key", allowEmpty = false) +
                checkedSize(value, "value", allowEmpty = true)
            if (entryBytes > MAX_FILE_BYTES) throw IOException("Query cache exceeds $MAX_FILE_BYTES bytes")
            snapshot[name] = value
        }
        val previous = entries[key]
        val entry = Entry(snapshot, entryBytes.toInt())
        if (previous == entry) return
        if (previous == null && entries.size == MAX_ENTRIES) throw IOException("Too many query-cache entries")
        val resultingBytes = encodedBytes.toLong() - (previous?.encodedBytes ?: 0) + entryBytes
        if (resultingBytes > MAX_FILE_BYTES) throw IOException("Query cache exceeds $MAX_FILE_BYTES bytes")
        // Account only for the changed group. Encoding every preceding group here
        // made a complete cold bootstrap quadratic even when writes were batched.
        entries[key] = entry
        encodedBytes = resultingBytes.toInt()
        dirty = true
    }

    @Synchronized fun remove(key: String) {
        entries.remove(key)?.let {
            encodedBytes -= it.encodedBytes
            dirty = true
        }
    }

    @Synchronized fun retain(keys: Set<String>) {
        val iterator = entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.key !in keys) {
                encodedBytes -= entry.value.encodedBytes
                iterator.remove()
                dirty = true
            }
        }
    }

    /** A failed write preserves both the old target and dirty in-memory state for a later retry. */
    @Synchronized fun flush() {
        if (!dirty) return
        val bytes = encode()
        val parent = requireNotNull(file.parentFile)
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            throw IOException("Cannot create query-cache directory: $parent")
        }
        val pending = File.createTempFile(".host-query-", ".tmp", parent)
        try {
            FileOutputStream(pending).use { output ->
                output.write(bytes)
                output.fd.sync()
            }
            // Same-directory atomic rename: never expose a partly written cache or delete the old one first.
            Files.move(pending.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            dirty = false
        } finally {
            pending.delete()
        }
    }

    private fun read(): ByteArray? {
        val path = file.toPath()
        val channel = try { Files.newByteChannel(path) } catch (_: NoSuchFileException) { return null }
        return channel.use {
            val size = channel.size()
            if (size < 24) throw IOException("Truncated query cache")
            if (size > MAX_FILE_BYTES) throw IOException("Query cache exceeds $MAX_FILE_BYTES bytes")
            val bytes = ByteArray(size.toInt())
            val input = DataInputStream(Channels.newInputStream(channel))
            input.readFully(bytes)
            if (input.read() != -1) throw IOException("Query cache grew while reading")
            bytes
        }
    }

    private fun encode(): ByteArray {
        // Only put() and decode() supply entries. Both validate the text and count its UTF-8 bytes.
        val data = ByteBuffer.allocate(encodedBytes)
        fun string(text: String) {
            val bytes = text.toByteArray(Charsets.UTF_8)
            data.putInt(bytes.size)
            data.put(bytes)
        }
        data.putInt(MAGIC)
        data.putInt(SCHEMA)
        string(identity)
        data.putInt(entries.size)
        entries.toSortedMap().forEach { (key, entry) ->
            string(key)
            data.putInt(entry.values.size)
            entry.values.toSortedMap().forEach { (name, value) ->
                string(name)
                string(value)
            }
        }
        check(data.remaining() == 8) { "Query-cache size mismatch" }
        val checksum = CRC32().apply { update(data.array(), 0, data.position()) }
        data.putLong(checksum.value)
        return data.array()
    }

    private fun decode(bytes: ByteArray): Pair<String, LinkedHashMap<String, Entry>> {
        val payloadSize = bytes.size - 8
        val data = ByteBuffer.wrap(bytes)
        val checksum = data.getLong(payloadSize)
        if (CRC32().apply { update(bytes, 0, payloadSize) }.value != checksum) throw IOException("Query-cache checksum mismatch")
        data.limit(payloadSize)
        val decoder = Charsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
        fun readInt(): Int {
            if (data.remaining() < 4) throw EOFException("Truncated query cache")
            return data.int
        }
        fun readString(allowEmpty: Boolean): String {
            val length = readInt()
            if (length !in 0..MAX_STRING_BYTES || (!allowEmpty && length == 0) || length > data.remaining()) {
                throw IOException("Invalid query-cache string length: $length")
            }
            val start = data.position()
            val end = start + length
            data.position(end)
            // Most entries are ASCII descriptors. Only non-ASCII text needs strict UTF-8 decoding.
            for (index in start until end) {
                if (bytes[index] < 0) return decoder.decode(ByteBuffer.wrap(bytes, start, length)).toString()
            }
            return String(bytes, start, length, Charsets.US_ASCII)
        }
        if (readInt() != MAGIC) throw IOException("Unknown query-cache format")
        if (readInt() != SCHEMA) throw IOException("Unsupported query-cache schema")
        val savedIdentity = readString(allowEmpty = false)
        val count = readInt()
        if (count !in 0..MAX_ENTRIES) throw IOException("Invalid query-cache entry count: $count")
        val result = linkedMapOf<String, Entry>()
        repeat(count) {
            val start = data.position()
            val key = readString(allowEmpty = false)
            if (result.containsKey(key)) throw IOException("Duplicate query-cache feature key")
            val valueCount = readInt()
            if (valueCount !in 0..MAX_VALUES_PER_ENTRY) throw IOException("Invalid query value count: $valueCount")
            val values = linkedMapOf<String, String>()
            repeat(valueCount) {
                val name = readString(allowEmpty = false)
                val value = readString(allowEmpty = true)
                if (values.put(name, value) != null) throw IOException("Duplicate query-cache value key")
            }
            result[key] = Entry(values, data.position() - start)
        }
        if (data.hasRemaining()) throw IOException("Trailing query-cache bytes")
        return savedIdentity to result
    }

    private fun checkedSize(value: String, label: String, allowEmpty: Boolean): Int {
        if ((!allowEmpty && value.isEmpty()) || value.length > MAX_STRING_BYTES) throw IOException("Invalid $label length")
        if (value.all { it.code < 128 }) return value.length
        val encoded = Charsets.UTF_8.newEncoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).encode(CharBuffer.wrap(value))
        if (encoded.remaining() > MAX_STRING_BYTES) throw IOException("$label exceeds $MAX_STRING_BYTES bytes")
        return encoded.remaining()
    }

    internal companion object {
        const val MAX_ENTRIES = 256
        const val MAX_VALUES_PER_ENTRY = 4096
        const val MAX_FILE_BYTES = 2 * 1024 * 1024
        const val MAX_STRING_BYTES = 64 * 1024
        private const val MAGIC = 0x524D5143 // RMQC
        private const val SCHEMA = 2
    }
}

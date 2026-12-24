package com.ishar.mangahero.data

import android.content.ContentResolver
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.util.zip.Inflater

/**
 * Random-access CBZ reader over any seekable channel — including a Storage Access
 * Framework document opened through its file descriptor, where no real path can be
 * opened. Only the tail (end-of-central-directory) and the central directory are read
 * up front; each entry is then read by seeking straight to its bytes, so importing or
 * reading a book never copies the whole archive. ZIP64 and multi-disk archives are
 * rejected on purpose: the caller falls back to the classic copy import for those.
 */
class SeekableCbzReader private constructor(
    private val channel: FileChannel,
    private val descriptor: ParcelFileDescriptor?
) : Closeable {

    data class Entry(
        val name: String,
        val method: Int,
        val compressedSize: Long,
        val size: Long,
        val localHeaderOffset: Long
    )

    val entries: List<Entry> = readCentralDirectory()

    fun entry(name: String): Entry? = entries.firstOrNull { it.name == name }

    /** Uncompressed bytes of one entry, or null when unsupported/oversized/corrupt. */
    fun readEntry(entry: Entry, maxBytes: Long): ByteArray? {
        if (entry.size > maxBytes) return null
        // I-5: compressedSize is untrusted header data — never size an allocation
        // from it beyond the caller's cap (plus a small deflate-overhead slack).
        if (entry.compressedSize < 0 || entry.compressedSize > maxBytes + 65_536L) return null
        return try {
            val dataStart = entryDataStart(entry) ?: return null
            val compressed = readAt(dataStart, entry.compressedSize.toInt()) ?: return null
            when (entry.method) {
                METHOD_STORED -> if (compressed.size.toLong() == entry.size) compressed else null
                METHOD_DEFLATED -> inflate(compressed, entry.size, maxBytes)
                else -> null
            }
        } catch (_: IOException) {
            null
        }
    }

    fun readEntry(name: String, maxBytes: Long): ByteArray? = entry(name)?.let { readEntry(it, maxBytes) }

    private fun entryDataStart(entry: Entry): Long? {
        val header = readAt(entry.localHeaderOffset, LOCAL_HEADER_SIZE) ?: return null
        if (u32(header, 0) != LOCAL_HEADER_SIGNATURE) return null
        return entry.localHeaderOffset + LOCAL_HEADER_SIZE + u16(header, 26) + u16(header, 28)
    }

    /** The first [maxBytes] uncompressed bytes of an entry (fewer when the entry
     *  is smaller), or null when unsupported/corrupt. For header-only reads such
     *  as image bounds; callers must tolerate a truncated stream. The compressed
     *  read is capped at what [maxBytes] of output can require, so the untrusted
     *  compressedSize never sizes a large allocation here either. */
    fun readEntryPrefix(entry: Entry, maxBytes: Long): ByteArray? {
        if (entry.compressedSize < 0) return null
        return try {
            val dataStart = entryDataStart(entry) ?: return null
            val toRead = minOf(entry.compressedSize, maxBytes + 65_536L)
            val compressed = readAt(dataStart, toRead.toInt()) ?: return null
            when (entry.method) {
                METHOD_STORED -> compressed.copyOf(minOf(compressed.size.toLong(), maxBytes).toInt())
                METHOD_DEFLATED -> inflatePrefix(compressed, maxBytes)
                else -> null
            }
        } catch (_: IOException) {
            null
        }
    }

    fun readEntryPrefix(name: String, maxBytes: Long): ByteArray? =
        entry(name)?.let { readEntryPrefix(it, maxBytes) }

    /** Inflates until [maxBytes] of output exist or the input runs out; unlike
     *  [inflate] a short result is success, not corruption. */
    private fun inflatePrefix(compressed: ByteArray, maxBytes: Long): ByteArray? {
        val inflater = Inflater(true)
        return try {
            inflater.setInput(compressed)
            val out = ByteArray(maxBytes.toInt())
            var offset = 0
            while (offset < out.size) {
                val read = inflater.inflate(out, offset, out.size - offset)
                if (read == 0) break
                offset += read
            }
            if (offset == 0) null else out.copyOf(offset)
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun inflate(compressed: ByteArray, expectedSize: Long, maxBytes: Long): ByteArray? {
        val inflater = Inflater(true)
        return try {
            inflater.setInput(compressed)
            val out = ByteArray(expectedSize.toInt())
            var offset = 0
            while (offset < out.size) {
                val read = inflater.inflate(out, offset, out.size - offset)
                if (read == 0) {
                    if (inflater.finished()) break
                    return null
                }
                offset += read
                if (offset > maxBytes) return null
            }
            if (offset.toLong() == expectedSize) out else null
        } catch (_: Exception) {
            null
        } finally {
            inflater.end()
        }
    }

    private fun readCentralDirectory(): List<Entry> {
        val size = channel.size()
        require(size >= EOCD_MIN_SIZE) { "Archive too small to be a ZIP." }
        val tailSize = minOf(size, MAX_TAIL_BYTES)
        val tail = readAt(size - tailSize, tailSize.toInt())
            ?: throw IOException("Could not read the archive tail.")
        var eocd = -1
        var i = tail.size - EOCD_MIN_SIZE
        while (i >= 0) {
            if (u32(tail, i) == EOCD_SIGNATURE) {
                val commentLength = u16(tail, i + 20)
                if (i + EOCD_MIN_SIZE + commentLength == tail.size) {
                    eocd = i
                    break
                }
            }
            i--
        }
        require(eocd >= 0) { "End of central directory not found." }
        require(u16(tail, eocd + 4) == 0 && u16(tail, eocd + 6) == 0) { "Multi-disk archives are not supported." }
        val totalEntries = u16(tail, eocd + 10)
        val directorySize = u32(tail, eocd + 12)
        val directoryOffset = u32(tail, eocd + 16)
        require(totalEntries != 0xFFFF && directorySize != 0xFFFFFFFFL && directoryOffset != 0xFFFFFFFFL) {
            "ZIP64 archives are not supported by the seekable reader."
        }
        require(directorySize <= MAX_DIRECTORY_BYTES) { "Central directory is implausibly large." }
        // Untrusted-archive guard (1.8.0): a chapter archive never legitimately holds
        // tens of thousands of entries; beyond this the file is treated as hostile/broken.
        require(totalEntries <= MAX_ENTRIES) { "Archive has implausibly many entries." }
        val directory = readAt(directoryOffset, directorySize.toInt())
            ?: throw IOException("Could not read the central directory.")
        val result = ArrayList<Entry>(totalEntries)
        var pos = 0
        while (pos + CENTRAL_ENTRY_MIN_SIZE <= directory.size) {
            if (u32(directory, pos) != CENTRAL_ENTRY_SIGNATURE) break
            val nameLength = u16(directory, pos + 28)
            val extraLength = u16(directory, pos + 30)
            val commentLength = u16(directory, pos + 32)
            val nameStart = pos + CENTRAL_ENTRY_MIN_SIZE
            if (nameStart + nameLength > directory.size) break
            val name = String(directory, nameStart, nameLength, Charsets.UTF_8)
            result += Entry(
                name = name,
                method = u16(directory, pos + 10),
                compressedSize = u32(directory, pos + 20),
                size = u32(directory, pos + 24),
                localHeaderOffset = u32(directory, pos + 42)
            )
            pos = nameStart + nameLength + extraLength + commentLength
        }
        require(result.isNotEmpty()) { "Archive has no readable entries." }
        return result
    }

    /** Reads exactly [length] bytes at [position], or null on a short read. */
    private fun readAt(position: Long, length: Int): ByteArray? {
        if (length < 0) return null
        val buffer = ByteBuffer.allocate(length)
        var offset = position
        while (buffer.hasRemaining()) {
            val read = channel.read(buffer, offset)
            if (read < 0) return null
            offset += read
        }
        return buffer.array()
    }

    override fun close() {
        runCatching { channel.close() }
        runCatching { descriptor?.close() }
    }

    companion object {
        private const val METHOD_STORED = 0
        private const val METHOD_DEFLATED = 8
        private const val LOCAL_HEADER_SIZE = 30
        private const val CENTRAL_ENTRY_MIN_SIZE = 46
        private const val EOCD_MIN_SIZE = 22
        private const val MAX_TAIL_BYTES = 65_536L + EOCD_MIN_SIZE
        private const val MAX_DIRECTORY_BYTES = 64L * 1024 * 1024
        private const val MAX_ENTRIES = 20_000
        private const val LOCAL_HEADER_SIGNATURE = 0x04034b50L
        private const val CENTRAL_ENTRY_SIGNATURE = 0x02014b50L
        private const val EOCD_SIGNATURE = 0x06054b50L

        private fun u16(bytes: ByteArray, offset: Int): Int =
            (bytes[offset].toInt() and 0xFF) or ((bytes[offset + 1].toInt() and 0xFF) shl 8)

        private fun u32(bytes: ByteArray, offset: Int): Long =
            (bytes[offset].toLong() and 0xFF) or
                ((bytes[offset + 1].toLong() and 0xFF) shl 8) or
                ((bytes[offset + 2].toLong() and 0xFF) shl 16) or
                ((bytes[offset + 3].toLong() and 0xFF) shl 24)


        /** Opens a SAF document through its descriptor; the channel must prove seekable. */
        fun openUri(resolver: ContentResolver, uri: Uri): SeekableCbzReader {
            val descriptor = resolver.openFileDescriptor(uri, "r")
                ?: throw IOException("Android returned no descriptor for the document.")
            try {
                val channel = FileInputStream(descriptor.fileDescriptor).channel
                // Probe: a seekable channel reports its size and accepts positioning.
                val size = channel.size()
                if (size <= 0) throw IOException("Document channel has no size.")
                channel.position(0)
                return SeekableCbzReader(channel, descriptor)
            } catch (error: Exception) {
                runCatching { descriptor.close() }
                throw error
            }
        }
    }
}

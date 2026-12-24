package com.ishar.mangahero.data

import android.util.AtomicFile
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import java.io.BufferedWriter
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.StringReader
import java.io.Writer
import java.nio.charset.StandardCharsets
import java.security.DigestOutputStream
import java.security.MessageDigest

/** The persisted, rebuildable view used to render the Library without reparsing per-book indexes. */
internal class LibrarySummarySnapshot private constructor(
    private val index: LibrarySummarySnapshotIndex,
    private val removedBookIndices: Set<Int>,
    private val removedSeriesIndices: Set<Int>,
    private val bookOverrides: Map<Int, MangaBook>,
    private val seriesOverrides: Map<Int, MangaSeries>
) {
    constructor(books: List<MangaBook>, series: List<MangaSeries>) : this(
        LibrarySummarySnapshotIndex(books, series), emptySet(), emptySet(), emptyMap(), emptyMap()
    )

    val books: List<MangaBook> = SnapshotIndexedList(index.books, removedBookIndices, bookOverrides)
    val series: List<MangaSeries> = SnapshotIndexedList(index.series, removedSeriesIndices, seriesOverrides)

    /** Adds only indexed target entries without traversing the base Library; exclusion metadata is copied. */
    internal fun withoutTitle(identity: String, requestedPaths: Set<String>): LibrarySummarySnapshot? {
        if (requestedPaths.isEmpty()) return null
        val seriesIndex = index.seriesIndices[identity] ?: return null
        if (seriesIndex in removedSeriesIndices) return null
        val target = seriesOverrides[seriesIndex] ?: index.series[seriesIndex]
        val targetPaths = target.allChapters.mapTo(linkedSetOf()) { summaryFileKey(it.file) }
        if (targetPaths != requestedPaths || targetPaths.isEmpty()) return null
        val bookIndices = requestedPaths.mapNotNull(index.bookIndices::get).toSet()
        if (bookIndices.size != requestedPaths.size || bookIndices.any { it in removedBookIndices }) return null
        return LibrarySummarySnapshot(
            index,
            removedBookIndices + bookIndices,
            removedSeriesIndices + seriesIndex,
            bookOverrides,
            seriesOverrides
        )
    }

    /** Updates just one cached book and its owning title after a page position is saved. */
    internal fun withBookProgress(file: File, pageIndex: Int): LibrarySummarySnapshot? {
        val key = summaryFileKey(file)
        val bookIndex = index.bookIndices[key] ?: return null
        if (bookIndex in removedBookIndices) return null
        val seriesIndex = index.bookToSeriesIndices[bookIndex] ?: return null
        if (seriesIndex in removedSeriesIndices) return null
        val updatedBook = (bookOverrides[bookIndex] ?: index.books[bookIndex]).copy(lastPageIndex = pageIndex.coerceAtLeast(0))
        val owner = seriesOverrides[seriesIndex] ?: index.series[seriesIndex]
        val updatedSeries = owner.copy(
            chapters = owner.chapters.map { chapter ->
                if (summaryFileKey(chapter.file) == key) updatedBook else chapter
            },
            allChapters = owner.allChapters.map { chapter ->
                if (summaryFileKey(chapter.file) == key) updatedBook else chapter
            }
        )
        return LibrarySummarySnapshot(
            index,
            removedBookIndices,
            removedSeriesIndices,
            bookOverrides + (bookIndex to updatedBook),
            seriesOverrides + (seriesIndex to updatedSeries)
        )
    }

    override fun equals(other: Any?): Boolean = other is LibrarySummarySnapshot && books == other.books && series == other.series

    override fun hashCode(): Int = 31 * books.hashCode() + series.hashCode()

    override fun toString(): String = "LibrarySummarySnapshot(books=${books.size}, series=${series.size})"
}

private class LibrarySummarySnapshotIndex(
    val books: List<MangaBook>,
    val series: List<MangaSeries>
) {
    val bookIndices = HashMap<String, Int>(books.size).apply {
        books.forEachIndexed { index, book -> put(summaryFileKey(book.file), index) }
    }
    val seriesIndices = HashMap<String, Int>(series.size).apply {
        series.forEachIndexed { index, title -> put(title.identity, index) }
    }
    val bookToSeriesIndices = HashMap<Int, Int>(books.size).apply {
        series.forEachIndexed { seriesIndex, title ->
            title.allChapters.forEach { book -> bookIndices[summaryFileKey(book.file)]?.let { put(it, seriesIndex) } }
        }
    }
}

private class SnapshotIndexedList<T>(
    private val source: List<T>,
    excluded: Set<Int>,
    private val overrides: Map<Int, T>
) : AbstractList<T>() {
    private val excludedIndices = excluded.toIntArray().also(IntArray::sort)
    private val excludedSet = excluded.toHashSet()

    override val size: Int get() = source.size - excludedIndices.size

    override fun get(index: Int): T {
        if (index !in 0 until size) throw IndexOutOfBoundsException("index=$index, size=$size")
        var low = index
        var high = index + excludedIndices.size
        val visibleCount = index + 1
        while (low < high) {
            val sourceIndex = (low + high) ushr 1
            val excludedThroughIndex = excludedAtOrBefore(sourceIndex)
            val visibleThroughIndex = sourceIndex + 1 - excludedThroughIndex
            if (visibleThroughIndex < visibleCount) low = sourceIndex + 1 else high = sourceIndex
        }
        return overrides[low] ?: source[low]
    }

    private fun excludedAtOrBefore(sourceIndex: Int): Int {
        var low = 0
        var high = excludedIndices.size
        while (low < high) {
            val middle = (low + high) ushr 1
            if (excludedIndices[middle] <= sourceIndex) low = middle + 1 else high = middle
        }
        return low
    }

    override fun iterator(): Iterator<T> = object : Iterator<T> {
        private var sourceIndex = 0
        private fun skipExcluded() {
            while (sourceIndex < source.size && sourceIndex in excludedSet) sourceIndex++
        }
        override fun hasNext(): Boolean {
            skipExcluded()
            return sourceIndex < source.size
        }
        override fun next(): T {
            if (!hasNext()) throw NoSuchElementException()
            val index = sourceIndex++
            return overrides[index] ?: source[index]
        }
    }
}

private fun summaryFileKey(file: File): String = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath)

internal data class LibrarySummaryCacheEntry(
    val fingerprint: String,
    val snapshot: LibrarySummarySnapshot
)

/**
 * A compact disk snapshot of books plus precomputed title groups. It is disposable derived data:
 * callers validate its source fingerprint and rebuild it from the per-book metadata index on any
 * mismatch or parse/checksum failure. The CBZs and user preferences are never modified here.
 */
internal class LibrarySummaryCache(
    private val file: File,
    private val pageEntriesResolver: ((File) -> List<String>)? = null
) {
    private val atomicFile = AtomicFile(file)

    fun read(expectedFingerprint: String): LibrarySummarySnapshot? =
        readLatestEntry()?.takeIf { it.fingerprint == expectedFingerprint }?.snapshot

    /** Reads the last checksummed snapshot without checking per-file metadata first. */
    fun readLatest(): LibrarySummarySnapshot? = readLatestEntry()?.snapshot

    /** Includes the persisted source fingerprint so callers can reuse a verified in-memory snapshot. */
    fun readLatestEntry(): LibrarySummaryCacheEntry? = runCatching {
        val backup = File(file.path + ".bak")
        if (!file.exists() && !backup.exists()) return null
        val readCandidate = if (backup.exists()) backup else file
        if (readCandidate.length() > MAX_LIBRARY_SUMMARY_CACHE_BYTES) return null

        // 1.7.3: stream the envelope and payload instead of building org.json trees.
        // The old path read the whole file into one String and constructed a JSONObject
        // for the envelope plus a second full tree for the payload (~3,000 books);
        // that tree building dominated the remaining cold-start time. The payload
        // String is still materialized because the stored checksum is computed over it.
        var version = -1
        var fingerprint: String? = null
        var checksum: String? = null
        var payloadText: String? = null
        atomicFile.openRead().use { stream ->
            val reader = JsonReader(InputStreamReader(stream, StandardCharsets.UTF_8))
            reader.beginObject()
            while (reader.hasNext()) {
                when (reader.nextName()) {
                    "version" -> version = reader.nextInt()
                    "fingerprint" -> fingerprint = reader.nextString()
                    "checksum" -> checksum = reader.nextString()
                    "payload" -> payloadText = reader.nextString()
                    else -> reader.skipValue()
                }
            }
            reader.endObject()
        }
        if (version != CACHE_VERSION) return null
        val validFingerprint = fingerprint?.takeIf(String::isNotBlank) ?: return null
        val validPayload = payloadText?.takeIf(String::isNotEmpty) ?: return null
        if (sha256(validPayload) != checksum) return null
        decode(validPayload)?.let { LibrarySummaryCacheEntry(validFingerprint, it) }
    }.getOrNull()

    /**
     * Writes the compact versioned envelope as a stream. A counting/checksum preflight avoids
     * constructing a full JSONObject tree, duplicate payload/envelope strings, or writing a cache
     * that exceeds the read budget. Oversized snapshots are disposable; source indexes remain.
     */
    fun write(fingerprint: String, snapshot: LibrarySummarySnapshot): Boolean {
        val preflight = preflightCacheWrite(fingerprint, snapshot)
        if (preflight.encodedBytes > MAX_LIBRARY_SUMMARY_CACHE_BYTES) return false
        var output: FileOutputStream? = null
        try {
            file.parentFile?.let { check(it.isDirectory || it.mkdirs()) }
            output = atomicFile.startWrite()
            val writer = BufferedWriter(OutputStreamWriter(BudgetedOutputStream(output, MAX_LIBRARY_SUMMARY_CACHE_BYTES), StandardCharsets.UTF_8))
            writer.write("{\"version\":$CACHE_VERSION,\"fingerprint\":")
            writeQuotedJsonString(writer, fingerprint)
            writer.write(",\"checksum\":")
            writeQuotedJsonString(writer, preflight.checksum)
            writer.write(",\"payload\":\"")

            val payloadWriter = JsonWriter(JsonStringContentWriter(writer))
            writePayload(payloadWriter, snapshot)
            payloadWriter.flush()
            writer.write("\"}")
            writer.flush()
            output.fd.sync()
            atomicFile.finishWrite(output)
            output = null
            return true
        } catch (_: CacheTooLargeException) {
            output?.let(atomicFile::failWrite)
            output = null
            return false
        } catch (error: Exception) {
            output?.let(atomicFile::failWrite)
            throw error
        }
    }

    fun delete() = atomicFile.delete()

    fun hasSnapshotFile(): Boolean = file.isFile || File(file.path + ".bak").isFile

    /** Large or corrupt derived summaries are rebuilt from indexes, not rewritten on every edit. */
    fun hasPersistableSnapshot(): Boolean = listOf(file, File(file.path + ".bak")).any {
        it.isFile && it.length() <= MAX_LIBRARY_SUMMARY_CACHE_BYTES
    }

    private data class CacheWritePreflight(val checksum: String, val encodedBytes: Long)

    private fun preflightCacheWrite(fingerprint: String, snapshot: LibrarySummarySnapshot): CacheWritePreflight {
        val digest = MessageDigest.getInstance("SHA-256")
        val sink = object : OutputStream() {
            override fun write(value: Int) = Unit
            override fun write(bytes: ByteArray, offset: Int, length: Int) = Unit
        }
        val size = CountingUtf8Writer()
        size.write("{\"version\":$CACHE_VERSION,\"fingerprint\":")
        writeQuotedJsonString(size, fingerprint)
        size.write(",\"checksum\":")
        writeQuotedJsonString(size, "0".repeat(64))
        size.write(",\"payload\":\"")
        val digestWriter = OutputStreamWriter(DigestOutputStream(sink, digest), StandardCharsets.UTF_8)
        val writer = JsonWriter(PayloadTeeWriter(digestWriter, JsonStringContentWriter(size)))
        writePayload(writer, snapshot)
        writer.flush()
        size.write("\"}")
        size.flush()
        val checksum = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
        return CacheWritePreflight(checksum, size.byteCount)
    }

    private fun writePayload(writer: JsonWriter, snapshot: LibrarySummarySnapshot) {
        val bookIndices = HashMap<String, Int>(snapshot.books.size)
        snapshot.books.forEachIndexed { index, book -> bookIndices[book.file.absolutePath] = index }

        writer.beginObject()
        writer.name("books").beginArray()
        snapshot.books.forEach { book ->
            writer.beginObject()
            writer.name("path").value(book.file.absolutePath)
            writer.name("title").value(book.title)
            writer.name("chapter").value(book.chapter)
            val pages = book.pageEntries
            if (pages is LazyPageEntries) {
                // Page names stay in the per-book metadata index; the summary stores only the count.
                writer.name("pageCount").value(pages.size.toLong())
            } else {
                writer.name("pages").beginArray()
                pages.forEach(writer::value)
                writer.endArray()
            }
            writer.name("lastPage").value(book.lastPageIndex.toLong())
            writer.name("category").value(book.suggestedCategory.name)
            writer.name("provider").value(book.sourceProvider)
            writer.name("folder").value(book.sourceMangaFolder)
            writer.name("folderUri").value(book.sourceFolderUri)
            writer.name("chapterName").value(book.chapterName)
            writer.name("chapterNumber").value(book.chapterNumber)
            writer.name("displayTitle").value(book.displayTitleOverride)
            writer.endObject()
        }
        writer.endArray()

        writer.name("series").beginArray()
        snapshot.series.forEach { series ->
            writer.beginObject()
            writer.name("title").value(series.title)
            writer.name("chapters").beginArray()
            series.chapters.forEach { book -> bookIndices[book.file.absolutePath]?.let { writer.value(it.toLong()) } }
            writer.endArray()
            writer.name("allChapters").beginArray()
            series.allChapters.forEach { book -> bookIndices[book.file.absolutePath]?.let { writer.value(it.toLong()) } }
            writer.endArray()
            writer.name("provider").value(series.providerName)
            writer.name("folder").value(series.mangaFolderName)
            writer.name("folderUri").value(series.sourceFolderUri)
            writer.name("providers").beginArray()
            series.providerNames.forEach(writer::value)
            writer.endArray()
            writer.endObject()
        }
        writer.endArray()
        writer.endObject()
    }

    private data class SeriesData(
        val title: String,
        val chapterIndices: List<Int>,
        val allChapterIndices: List<Int>,
        val providerName: String?,
        val mangaFolderName: String?,
        val sourceFolderUri: String?,
        val providerNames: List<String>
    )

    /** Streaming counterpart of the old org.json decode; same validation, same null-on-any-defect contract. */
    private fun decode(payloadText: String): LibrarySummarySnapshot? {
        val reader = JsonReader(StringReader(payloadText))
        var books: List<MangaBook>? = null
        var seriesData: List<SeriesData>? = null
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "books" -> books = readBooks(reader) ?: return null
                "series" -> seriesData = readSeriesData(reader) ?: return null
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        val validBooks = books ?: return null
        val validSeriesData = seriesData ?: return null
        val series = ArrayList<MangaSeries>(validSeriesData.size)
        for (data in validSeriesData) {
            val chapters = data.chapterIndices.map { validBooks.getOrNull(it) ?: return null }
            val allChapters = data.allChapterIndices.map { validBooks.getOrNull(it) ?: return null }
            series += MangaSeries(
                title = data.title,
                chapters = chapters,
                providerName = data.providerName,
                mangaFolderName = data.mangaFolderName,
                sourceFolderUri = data.sourceFolderUri,
                providerNames = data.providerNames,
                allChapters = allChapters
            )
        }
        return LibrarySummarySnapshot(validBooks, series)
    }

    private fun readBooks(reader: JsonReader): List<MangaBook>? {
        val books = ArrayList<MangaBook>()
        reader.beginArray()
        while (reader.hasNext()) {
            if (books.size >= MAX_CACHED_BOOKS) return null
            books += readBook(reader) ?: return null
        }
        reader.endArray()
        return books
    }

    private fun readBook(reader: JsonReader): MangaBook? {
        var path: String? = null
        var title: String? = null
        var chapter: String? = null
        var pages: List<String>? = null
        var pageCount = -1
        var lastPage = 0
        var category: MangaCategory? = null
        var provider: String? = null
        var folder: String? = null
        var folderUri: String? = null
        var chapterName: String? = null
        var chapterNumber: String? = null
        var displayTitle: String? = null
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "path" -> path = reader.nextString()
                "title" -> title = reader.nextString()
                "chapter" -> chapter = reader.nextString()
                "pages" -> if (reader.peek() == JsonToken.NULL) {
                    reader.skipValue()
                } else {
                    val inline = ArrayList<String>()
                    reader.beginArray()
                    while (reader.hasNext()) {
                        inline += reader.nextString().takeIf(String::isNotBlank) ?: return null
                    }
                    reader.endArray()
                    if (inline.size !in 1..MAX_CACHED_PAGES_PER_BOOK) return null
                    pages = inline
                }
                "pageCount" -> pageCount = reader.nextLong().toInt()
                "lastPage" -> lastPage = reader.nextLong().toInt()
                "category" -> category = runCatching {
                    MangaCategory.valueOf(reader.nextString())
                }.getOrNull() ?: return null
                "provider" -> provider = reader.nextNullableString()
                "folder" -> folder = reader.nextNullableString()
                "folderUri" -> folderUri = reader.nextNullableString()
                "chapterName" -> chapterName = reader.nextNullableString()
                "chapterNumber" -> chapterNumber = reader.nextNullableString()
                "displayTitle" -> displayTitle = reader.nextNullableString()
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        val validPath = path?.takeIf(String::isNotBlank) ?: return null
        val validTitle = title?.takeIf(String::isNotBlank) ?: return null
        val validChapter = chapter?.takeIf(String::isNotBlank) ?: return null
        val validCategory = category ?: return null
        val resolvedPages: List<String> = if (pages != null) pages else {
            if (pageCount !in 1..MAX_CACHED_PAGES_PER_BOOK) return null
            val resolver = pageEntriesResolver ?: return null
            val bookFile = File(validPath)
            LazyPageEntries(pageCount, bookFile.absolutePath) { resolver(bookFile) }
        }
        return MangaBook(
            file = File(validPath),
            title = validTitle,
            chapter = validChapter,
            pageEntries = resolvedPages,
            lastPageIndex = lastPage.coerceIn(0, resolvedPages.lastIndex),
            suggestedCategory = validCategory,
            sourceProvider = provider,
            sourceMangaFolder = folder,
            sourceFolderUri = folderUri,
            chapterName = chapterName,
            chapterNumber = chapterNumber,
            displayTitleOverride = displayTitle
        )
    }

    private fun readSeriesData(reader: JsonReader): List<SeriesData>? {
        val result = ArrayList<SeriesData>()
        reader.beginArray()
        while (reader.hasNext()) {
            if (result.size >= MAX_CACHED_BOOKS) return null
            result += readSeries(reader) ?: return null
        }
        reader.endArray()
        return result
    }

    private fun readSeries(reader: JsonReader): SeriesData? {
        var title: String? = null
        var chapterIndices: List<Int>? = null
        var allChapterIndices: List<Int>? = null
        var provider: String? = null
        var folder: String? = null
        var folderUri: String? = null
        var providers: List<String>? = null
        reader.beginObject()
        while (reader.hasNext()) {
            when (reader.nextName()) {
                "title" -> title = reader.nextString()
                "chapters" -> chapterIndices = readIndexArray(reader) ?: return null
                "allChapters" -> allChapterIndices = readIndexArray(reader) ?: return null
                "provider" -> provider = reader.nextNullableString()
                "folder" -> folder = reader.nextNullableString()
                "folderUri" -> folderUri = reader.nextNullableString()
                "providers" -> {
                    val list = ArrayList<String>()
                    reader.beginArray()
                    while (reader.hasNext()) {
                        list += reader.nextString().takeIf(String::isNotBlank) ?: return null
                    }
                    reader.endArray()
                    providers = list
                }
                else -> reader.skipValue()
            }
        }
        reader.endObject()
        val validTitle = title?.takeIf(String::isNotBlank) ?: return null
        val validChapters = chapterIndices ?: return null
        val validAllChapters = allChapterIndices ?: return null
        if (validChapters.isEmpty() || validAllChapters.isEmpty()) return null
        val validProviders = providers ?: return null
        return SeriesData(validTitle, validChapters, validAllChapters, provider, folder, folderUri, validProviders)
    }

    private fun readIndexArray(reader: JsonReader): List<Int>? {
        val result = ArrayList<Int>()
        reader.beginArray()
        while (reader.hasNext()) {
            if (result.size >= MAX_CACHED_BOOKS) return null
            result += reader.nextLong().toInt()
        }
        reader.endArray()
        return result
    }

    private fun JsonReader.nextNullableString(): String? =
        if (peek() == JsonToken.NULL) {
            nextNull()
            null
        } else nextString().takeIf(String::isNotEmpty)

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte) }

    private fun writeQuotedJsonString(writer: Writer, value: String) {
        writer.write('"'.code)
        value.forEach { writeEscapedJsonCharacter(writer, it) }
        writer.write('"'.code)
    }

    private class JsonStringContentWriter(private val destination: Writer) : Writer() {
        override fun write(chars: CharArray, offset: Int, length: Int) {
            for (index in offset until offset + length) writeEscapedJsonCharacter(destination, chars[index])
        }

        override fun flush() = destination.flush()
        override fun close() = flush()
    }

    private class PayloadTeeWriter(private val digestWriter: Writer, private val sizeWriter: Writer) : Writer() {
        override fun write(chars: CharArray, offset: Int, length: Int) {
            digestWriter.write(chars, offset, length)
            sizeWriter.write(chars, offset, length)
        }

        override fun flush() {
            digestWriter.flush()
            sizeWriter.flush()
        }

        override fun close() = flush()
    }

    private class CountingUtf8Writer : Writer() {
        var byteCount = 0L
            private set
        private var pendingHighSurrogate: Char? = null

        override fun write(chars: CharArray, offset: Int, length: Int) {
            for (index in offset until offset + length) countCharacter(chars[index])
        }

        override fun write(value: String, offset: Int, length: Int) {
            for (index in offset until offset + length) countCharacter(value[index])
        }

        override fun write(value: Int) = countCharacter(value.toChar())

        override fun flush() {
            pendingHighSurrogate?.let {
                byteCount += 3L
                pendingHighSurrogate = null
            }
        }

        override fun close() = flush()

        private fun countCharacter(character: Char) {
            val pending = pendingHighSurrogate
            if (pending != null) {
                if (character.isLowSurrogate()) {
                    byteCount += 4L
                    pendingHighSurrogate = null
                    return
                }
                byteCount += 3L
                pendingHighSurrogate = null
            }
            when {
                character.isHighSurrogate() -> pendingHighSurrogate = character
                character.isLowSurrogate() -> byteCount += 3L
                character.code <= 0x7f -> byteCount++
                character.code <= 0x7ff -> byteCount += 2L
                else -> byteCount += 3L
            }
        }
    }

    private class BudgetedOutputStream(
        private val destination: OutputStream,
        private val limit: Long
    ) : OutputStream() {
        private var count = 0L

        override fun write(value: Int) {
            if (count >= limit) throw CacheTooLargeException()
            destination.write(value)
            count++
        }

        override fun write(bytes: ByteArray, offset: Int, length: Int) {
            if (count + length > limit) throw CacheTooLargeException()
            destination.write(bytes, offset, length)
            count += length
        }

        override fun flush() = destination.flush()
        override fun close() = flush()
    }

    private class CacheTooLargeException : IOException()

    private companion object {
        const val CACHE_VERSION = 2
        const val MAX_CACHED_BOOKS = 100_000
        const val MAX_CACHED_PAGES_PER_BOOK = 100_000
        const val MAX_LIBRARY_SUMMARY_CACHE_BYTES = 8L * 1024 * 1024
    }
}

private fun writeEscapedJsonCharacter(writer: Writer, character: Char) {
    when (character) {
        '"' -> writer.write("\\\"")
        '\\' -> writer.write("\\\\")
        '\b' -> writer.write("\\b")
        '\u000c' -> writer.write("\\f")
        '\n' -> writer.write("\\n")
        '\r' -> writer.write("\\r")
        '\t' -> writer.write("\\t")
        else -> if (character.code < 0x20) {
            val hex = "0123456789abcdef"
            writer.write("\\u00")
            writer.write(hex[character.code ushr 4].code)
            writer.write(hex[character.code and 0x0f].code)
        } else {
            writer.write(character.code)
        }
    }
}

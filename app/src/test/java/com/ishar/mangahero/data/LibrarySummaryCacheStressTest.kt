package com.ishar.mangahero.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.nio.charset.StandardCharsets
import java.security.DigestOutputStream
import java.security.MessageDigest
import java.util.Properties
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LibrarySummaryCacheStressTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val cacheFile get() = File(context.filesDir, "manga-library-summary-stress.json")
    private val libraryDirectory get() = File(context.filesDir, "manga-library")
    private val indexDirectory get() = File(context.filesDir, "manga-library-index-v1")
    private val repositoryCacheFile get() = File(context.filesDir, "manga-library-summary-v2.json")
    private val removalJournalDirectory get() = File(context.filesDir, "manga-library-summary-remove-journal-v1")

    @Before fun setUp() {
        cacheFile.delete()
        File(cacheFile.path + ".bak").delete()
        libraryDirectory.deleteRecursively()
        indexDirectory.deleteRecursively()
        repositoryCacheFile.delete()
        File(repositoryCacheFile.path + ".bak").delete()
        removalJournalDirectory.deleteRecursively()
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test fun oversizedValidSnapshotIsRejectedBeforeMaterializingItsBooks() {
        val bookCount = 12_000
        val pagesPerBook = 32
        writeValidSnapshot(cacheFile, bookCount, pagesPerBook)
        val size = cacheFile.length()
        System.gc()
        Thread.sleep(100)
        val runtime = Runtime.getRuntime()
        val usedBefore = runtime.totalMemory() - runtime.freeMemory()

        val snapshot = LibrarySummaryCache(cacheFile).readLatest()

        val usedAfter = runtime.totalMemory() - runtime.freeMemory()
        assertNull(snapshot)
        assertEquals(size, cacheFile.length())
        println(
            "Oversized summary rejection: bytes=$size books=$bookCount pages=${bookCount * pagesPerBook} " +
                "max_heap=${runtime.maxMemory()} used_before=$usedBefore used_after=$usedAfter"
        )
    }

    @Test fun oversizedSnapshotWriteDoesNotCommitAPartialDerivedCache() {
        val pages = (0 until 32).map { "page-$it.png" }
        val books = (0 until 12_000).map { index ->
            MangaBook(File(context.filesDir, "synthetic-write-$index.cbz"), "Series $index", "Chapter 1", pages, 0)
        }
        val series = books.map { book -> MangaSeries(book.title, listOf(book), allChapters = listOf(book)) }
        val snapshot = LibrarySummarySnapshot(books, series)
        val runtime = Runtime.getRuntime()
        System.gc()
        Thread.sleep(100)
        val usedBefore = runtime.totalMemory() - runtime.freeMemory()

        LibrarySummaryCache(cacheFile).write("large-write", snapshot)

        val usedAfter = runtime.totalMemory() - runtime.freeMemory()
        assertFalse(cacheFile.exists())
        assertFalse(File(cacheFile.path + ".bak").exists())
        println(
            "Oversized summary write: books=${books.size} pages=${books.size * pages.size} " +
                "max_heap=${runtime.maxMemory()} used_before=$usedBefore used_after=$usedAfter"
        )
    }

    @Test fun oversizedCorruptSnapshotIsRejectedAndKeptForDiagnosis() {
        val expectedSize = 9L * 1024 * 1024
        val buffer = ByteArray(64 * 1024) { 0x41 }
        FileOutputStream(cacheFile).use { output ->
            var remaining = expectedSize
            while (remaining > 0) {
                val count = minOf(buffer.size.toLong(), remaining).toInt()
                output.write(buffer, 0, count)
                remaining -= count
            }
        }

        assertNull(LibrarySummaryCache(cacheFile).readLatest())
        assertEquals(expectedSize, cacheFile.length())
    }

    @Test fun largeLibraryRemoveAndProcessRestartReportsEveryStartupPhase() {
        val bookCount = 10_000
        val pagesPerBook = 32
        val baseTime = 1_700_000_000_000L
        val pages = (0 until pagesPerBook).map { "page-$it.png" }
        libraryDirectory.mkdirs()
        indexDirectory.mkdirs()
        repeat(bookCount) { index ->
            val title = "Synthetic Series ${index.toString().padStart(5, '0')}"
            val file = File(libraryDirectory, "Synthetic-$index.cbz").apply {
                writeBytes(byteArrayOf(1))
                setLastModified(baseTime + index)
            }
            val properties = Properties().apply {
                setProperty("version", "1")
                setProperty("path", file.canonicalPath)
                setProperty("size", file.length().toString())
                setProperty("modified", file.lastModified().toString())
                setProperty("page-count", pagesPerBook.toString())
                pages.forEachIndexed { page, name -> setProperty("page.$page", name) }
                setProperty("title", title)
                setProperty("chapter", "Chapter 1")
                setProperty("category", MangaCategory.Manga.name)
                setProperty("chapter-number", "1")
                setProperty("category-metadata-version", "1")
            }
            val indexName = MessageDigest.getInstance("SHA-256")
                .digest(file.canonicalPath.toByteArray(StandardCharsets.UTF_8))
                .joinToString("") { byte -> "%02x".format(byte) } + ".properties"
            FileOutputStream(File(indexDirectory, indexName)).use {
                properties.store(it, null)
            }
        }
        val otherFile = File(libraryDirectory, "Synthetic-1.cbz")
        val progressBook = MangaBook(otherFile, "Synthetic Series 00001", "Chapter 1", pages, 0, chapterNumber = "1")
        var source = File(context.cacheDir, "synthetic-external-source.cbz").apply { writeBytes(byteArrayOf(9, 8, 7, 6)) }
        val sourceBefore = source.readBytes()
        var repository: MangaRepository? = MangaRepository(context)
        repository!!.recordChapterRead(progressBook, timestamp = 1_700_000_100_000L)
        repository!!.saveTitleProgress(progressBook, pageIndex = 4, sliceIndex = 2)
        System.gc()
        Thread.sleep(100)
        val runtime = Runtime.getRuntime()
        fun usedHeap() = runtime.totalMemory() - runtime.freeMemory()
        val heapBeforeStartup = usedHeap()

        var phaseStart = System.nanoTime()
        var liveSnapshot: LibrarySummarySnapshot? = repository!!.cachedLibrarySnapshot()
        val firstListMillis = (System.nanoTime() - phaseStart) / 1_000_000L
        val heapAfterFirstList = usedHeap()
        phaseStart = System.nanoTime()
        val reconciled = repository!!.validateCachedLibrarySummary()
        val reconciliationMillis = (System.nanoTime() - phaseStart) / 1_000_000L
        assertEquals(bookCount, reconciled.books.size)

        val removeWork = mutableListOf<LibrarySummaryWork>()
        repository!!.summaryWorkObserverForTesting = removeWork::add
        phaseStart = System.nanoTime()
        val removal = repository!!.deleteSeriesAndUpdateSummary(
            liveSnapshot!!.series.single { it.title == "Synthetic Series 00000" }
        )
        val incrementalRemoveMillis = (System.nanoTime() - phaseStart) / 1_000_000L
        repository!!.summaryWorkObserverForTesting = null
        assertEquals("Single-title fast Remove must not scan or rewrite the global summary", emptyList<LibrarySummaryWork>(), removeWork)
        assertEquals(DeleteOutcome(1, 0), removal.outcome)
        val incrementalSnapshot = removal.updatedSummary ?: error("The validated summary should be pruned incrementally.")
        assertEquals(bookCount - 1, incrementalSnapshot.books.size)
        phaseStart = System.nanoTime()
        liveSnapshot = repository!!.rebuildCachedLibrarySummary()
        val fullRebuildMillis = (System.nanoTime() - phaseStart) / 1_000_000L
        assertEquals(bookCount - 1, liveSnapshot!!.books.size)
        assertEquals(incrementalSnapshot.books, liveSnapshot!!.books)
        assertEquals(incrementalSnapshot.series, liveSnapshot!!.series)
        assertEquals(sourceBefore.toList(), source.readBytes().toList())
        val heapAfterRemove = usedHeap()

        liveSnapshot = null
        repository = null
        System.gc()
        Thread.sleep(100)
        val heapBeforeReopen = usedHeap()
        repository = MangaRepository(context)
        phaseStart = System.nanoTime()
        liveSnapshot = repository!!.cachedLibrarySnapshot()
        val reopenFirstListMillis = (System.nanoTime() - phaseStart) / 1_000_000L
        assertEquals(bookCount - 1, liveSnapshot!!.books.size)
        phaseStart = System.nanoTime()
        val reopened = repository!!.validateCachedLibrarySummary()
        val reopenReconciliationMillis = (System.nanoTime() - phaseStart) / 1_000_000L
        val retained = reopened.books.single { it.file == otherFile }
        val retainedProgress = repository!!.titleProgress(groupMangaBooks(listOf(retained)).single())!!
        assertEquals(4, retainedProgress.pageIndex)
        assertEquals(2, retainedProgress.sliceIndex)
        assertEquals(sourceBefore.toList(), source.readBytes().toList())

        println(
            "Large Library Remove/reopen: books=$bookCount pages=${bookCount * pagesPerBook} " +
                "max_heap=${runtime.maxMemory()} heap_before=$heapBeforeStartup heap_after_first=$heapAfterFirstList " +
                "heap_after_remove=$heapAfterRemove heap_before_reopen=$heapBeforeReopen " +
                "first_list_ms=$firstListMillis reconcile_ms=$reconciliationMillis " +
                "remove_with_indexed_delta_ms=$incrementalRemoveMillis remove_work_events=${removeWork.size} " +
                "full_rebuild_ms=$fullRebuildMillis " +
                "reopen_first_list_ms=$reopenFirstListMillis " +
                "reopen_reconcile_ms=$reopenReconciliationMillis"
        )
    }

    private fun writeValidSnapshot(file: File, bookCount: Int, pagesPerBook: Int) {
        val payloadFile = File(file.parentFile, "${file.name}.payload")
        val digest = MessageDigest.getInstance("SHA-256")
        payloadFile.parentFile?.mkdirs()
        DigestOutputStream(FileOutputStream(payloadFile), digest).use { digestOutput ->
            BufferedWriter(OutputStreamWriter(digestOutput, StandardCharsets.UTF_8)).use { writer ->
                writer.write("{\"books\":[")
                repeat(bookCount) { bookIndex ->
                    if (bookIndex > 0) writer.write(','.code)
                    writer.write("{\"path\":\"/synthetic/library/book-$bookIndex.cbz\",\"title\":\"Series $bookIndex\",\"chapter\":\"Chapter 1\",\"pages\":[")
                    repeat(pagesPerBook) { pageIndex ->
                        if (pageIndex > 0) writer.write(','.code)
                        writer.write("\"page-$pageIndex.png\"")
                    }
                    writer.write("],\"lastPage\":0,\"category\":\"Manga\",\"provider\":null,\"folder\":null,\"folderUri\":null,\"chapterName\":null,\"chapterNumber\":\"1\",\"displayTitle\":null}")
                }
                writer.write("],\"series\":[")
                repeat(bookCount) { bookIndex ->
                    if (bookIndex > 0) writer.write(','.code)
                    writer.write("{\"title\":\"Series $bookIndex\",\"chapters\":[$bookIndex],\"allChapters\":[$bookIndex],\"provider\":null,\"folder\":null,\"folderUri\":null,\"providers\":[]}")
                }
                writer.write("]}")
            }
        }
        val checksum = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
        file.parentFile?.mkdirs()
        BufferedWriter(OutputStreamWriter(FileOutputStream(file), StandardCharsets.UTF_8)).use { writer ->
            writer.write("{\"version\":1,\"fingerprint\":\"stress\",\"checksum\":\"$checksum\",\"payload\":\"")
            BufferedReader(InputStreamReader(FileInputStream(payloadFile), StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    val char = reader.read()
                    if (char < 0) break
                    when (char.toChar()) {
                        '\\' -> writer.write("\\\\")
                        '"' -> writer.write("\\\"")
                        '\n' -> writer.write("\\n")
                        '\r' -> writer.write("\\r")
                        '\t' -> writer.write("\\t")
                        else -> writer.write(char)
                    }
                }
            }
            writer.write("\"}")
        }
        payloadFile.delete()
    }
}

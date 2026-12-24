package com.ishar.mangahero.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.util.Properties
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryCacheTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var repository: MangaRepository

    @Before fun setUp() {
        File(context.filesDir, "manga-library").deleteRecursively()
        File(context.filesDir, "manga-library-index-v1").deleteRecursively()
        File(context.filesDir, "manga-library-summary-v1.json").delete()
        File(context.filesDir, "manga-library-summary-v1.json.bak").delete()
        File(context.filesDir, "manga-library-summary-v2.json").delete()
        File(context.filesDir, "manga-library-summary-v2.json.bak").delete()
        File(context.filesDir, "manga-library-summary-remove-journal-v1").deleteRecursively()
        File(context.cacheDir, "manga-cover-thumbnails-v1").deleteRecursively()
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
        repository = MangaRepository(context)
    }

    @Test fun unchangedCbzUsesPersistedMetadataAndCurrentManualProgress() {
        val source = sourceFile("Original Chapter 1.cbz", archive("Original", 8))
        val imported = repository.importUri(Uri.fromFile(source), source.name).single()
        val initial = repository.listBooks().single()
        val indexDirectory = File(context.filesDir, "manga-library-index-v1")
        assertEquals(1, indexDirectory.listFiles().orEmpty().count { it.extension == "properties" })

        val originalBytes = imported.readBytes()
        val originalModified = imported.lastModified()
        val preferences = context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE)
        preferences.edit()
            .putString("manual-title:${imported.name}", "User Title")
            .putString("manual-chapter:${imported.name}", "Special Chapter")
            .putInt("progress:${imported.name}", 4)
            .putInt("progress-format:${imported.name}", 3)
            .commit()

        imported.writeBytes(ByteArray(originalBytes.size) { (it % 251).toByte() })
        assertTrue(imported.setLastModified(originalModified))
        assertEquals(originalBytes.size.toLong(), imported.length())
        assertEquals(originalModified, imported.lastModified())

        val cached = repository.listBooks().single()
        assertEquals(initial.pageEntries, cached.pageEntries)
        assertEquals("User Title", cached.title)
        assertEquals("Special Chapter", cached.chapter)
        assertEquals(4, cached.lastPageIndex)
    }

    @Test fun cachedLibrarySnapshotCanRenderBeforeFingerprintReconciliation() {
        val source = sourceFile("Cached Chapter 1.cbz", archive("Cached", 2))
        val imported = repository.importUri(Uri.fromFile(source), source.name).single()
        assertEquals("Cached", repository.listBooks().single().title)
        repository.validateCachedLibrarySummary()
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit()
            .putString("manual-title:${imported.name}", "Reconciled")
            .commit()

        val firstList = repository.cachedLibrarySnapshot()
        assertEquals("Cached", firstList.series.single().title)

        val reconciled = repository.validateCachedLibrarySummary()
        assertEquals("Reconciled", reconciled.series.single().title)
        assertEquals("Reconciled", MangaRepository(context).cachedLibrarySnapshot().series.single().title)
    }

    @Test fun unchangedCacheReconciliationReusesTheAlreadyDisplayedSnapshot() {
        val source = sourceFile("Snapshot Reuse Chapter 1.cbz", archive("Snapshot Reuse", 3))
        repository.importUri(Uri.fromFile(source), source.name)
        repository.validateCachedLibrarySummary()

        val firstList = repository.cachedLibrarySnapshot()
        val reconciled = repository.validateCachedLibrarySummary()

        assertSame(firstList, reconciled)
        assertSame(firstList.books, reconciled.books)
        assertSame(firstList.series, reconciled.series)
    }

    @Test fun indexedSnapshotRandomAccessKeepsOrderAfterRepeatedTitleRemovals() {
        val books = (0 until 24).map { index ->
            MangaBook(
                File(context.cacheDir, "Indexed Title $index.cbz"),
                "Indexed Title $index",
                "Chapter 1",
                listOf("page.png"),
                0
            )
        }
        val original = LibrarySummarySnapshot(books, groupMangaBooks(books))
        val removedIndices = setOf(1, 2, 5, 9, 14, 21)
        var delta = original
        removedIndices.forEach { index ->
            val target = original.series.single { it.title == books[index].title }
            delta = requireNotNull(delta.withoutTitle(target.identity, setOf(books[index].file.canonicalPath)))
        }

        val expected = books.filterIndexed { index, _ -> index !in removedIndices }.map { it.file }
        val removedFiles = removedIndices.mapTo(mutableSetOf()) { books[it].file }
        val expectedSeries = original.series
            .filterNot { it.allChapters.single().file in removedFiles }
            .map { it.allChapters.single().file }
        assertEquals(expected, (0 until delta.books.size).map { delta.books[it].file })
        assertEquals(expectedSeries, (0 until delta.series.size).map { delta.series[it].allChapters.single().file })
    }

    @Test fun wholeTitleRemovePrunesVerifiedSummaryAndMatchesFullRebuild() {
        val removedSource = sourceFile("Incremental Remove Chapter 1.cbz", archive("Incremental Remove", 3))
        val keptSource = sourceFile("Incremental Keep Chapter 1.cbz", archive("Incremental Keep", 4))
        val removedFile = repository.importUri(Uri.fromFile(removedSource), removedSource.name).single()
        val keptFile = repository.importUri(Uri.fromFile(keptSource), keptSource.name).single()
        val keptBytes = keptFile.readBytes()
        val before = repository.validateCachedLibrarySummary()
        val target = before.series.single { it.title == "Incremental Remove" }

        val result = repository.deleteSeriesAndUpdateSummary(target)

        assertEquals(DeleteOutcome(1, 0), result.outcome)
        val incremental = result.updatedSummary ?: error("A verified whole-title delete should update the cached summary.")
        assertEquals(listOf("Incremental Keep"), incremental.series.map { it.title })
        assertFalse(removedFile.exists())
        assertTrue(keptFile.isFile)
        assertArrayEquals(keptBytes, keptFile.readBytes())
        assertTrue(File(context.filesDir, "manga-library-summary-v2.json").isFile)
        assertEquals(listOf("Incremental Keep"), MangaRepository(context).cachedLibrarySnapshot().series.map { it.title })

        val fullRebuild = repository.rebuildCachedLibrarySummary()
        assertEquals(fullRebuild.books, incremental.books)
        assertEquals(fullRebuild.series, incremental.series)
    }

    @Test fun consecutiveTitleRemovalsReuseOneJournalEntryAndRecoverOnRestart() {
        listOf("Journal Remove A", "Journal Remove B", "Journal Keep").forEach { title ->
            val source = sourceFile("$title Chapter 1.cbz", archive(title, 2))
            repository.importUri(Uri.fromFile(source), source.name)
        }
        var snapshot = repository.validateCachedLibrarySummary()
        val journalDirectory = File(context.filesDir, "manga-library-summary-remove-journal-v1")

        listOf("Journal Remove A", "Journal Remove B").forEach { title ->
            val result = repository.deleteSeriesAndUpdateSummary(snapshot.series.single { it.title == title })
            assertEquals(DeleteOutcome(1, 0), result.outcome)
            snapshot = requireNotNull(result.updatedSummary)
            assertEquals(1, journalDirectory.listFiles().orEmpty().count { it.extension == "json" })
        }

        val reopened = MangaRepository(context).cachedLibrarySnapshot()
        assertEquals(listOf("Journal Keep"), reopened.series.map { it.title })
        assertFalse(journalDirectory.listFiles().orEmpty().any { it.extension == "json" })
    }

    @Test fun staleSnapshotFallsBackToFullRebuildAfterTitleRemove() {
        val removedSource = sourceFile("Stale Remove Chapter 1.cbz", archive("Stale Remove", 2))
        val keptSource = sourceFile("Stale Keep Chapter 1.cbz", archive("Stale Keep", 2))
        repository.importUri(Uri.fromFile(removedSource), removedSource.name)
        val keptFile = repository.importUri(Uri.fromFile(keptSource), keptSource.name).single()
        val stale = repository.validateCachedLibrarySummary()
        val target = stale.series.single { it.title == "Stale Remove" }
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit()
            .putString("manual-title:${keptFile.name}", "Renamed While Cached")
            .commit()

        val result = repository.deleteSeriesAndUpdateSummary(target)

        assertEquals(DeleteOutcome(1, 0), result.outcome)
        assertNull(result.updatedSummary)
        val rebuilt = repository.rebuildCachedLibrarySummary()
        assertEquals(listOf("Renamed While Cached"), rebuilt.series.map { it.title })
        assertTrue(keptFile.isFile)
    }

    @Test fun missingSummaryUsesSavedIndexForFirstListAndRebuildsOnlyDuringReconciliation() {
        val source = sourceFile("Missing Summary Chapter 1.cbz", archive("Missing Summary", 4))
        val imported = repository.importUri(Uri.fromFile(source), source.name).single()
        repository.validateCachedLibrarySummary()
        val originalBytes = imported.readBytes()
        val summaryFile = File(context.filesDir, "manga-library-summary-v2.json")
        assertTrue(summaryFile.delete())

        val firstList = repository.cachedLibrarySnapshot()
        assertEquals("Missing Summary", firstList.series.single().title)
        assertTrue(firstList.books.single().file.isFile)
        assertArrayEquals(originalBytes, imported.readBytes())
        assertFalse(summaryFile.exists())

        val reconciled = repository.validateCachedLibrarySummary()
        assertEquals("Missing Summary", reconciled.series.single().title)
        assertTrue(summaryFile.isFile)
        assertArrayEquals(originalBytes, imported.readBytes())
    }

    @Test fun startupSnapshotDoesNotScanUnindexedCbzOrRemoveIt() {
        val libraryFile = File(context.filesDir, "manga-library/Unindexed Chapter 1.cbz").apply {
            parentFile?.mkdirs()
            writeBytes(archive("Unindexed", 2))
        }

        assertTrue(repository.cachedLibrarySnapshot().books.isEmpty())
        assertTrue(libraryFile.isFile)
        assertTrue(File(context.filesDir, "manga-library-index-v1").listFiles().orEmpty().none { it.extension == "properties" })
        assertTrue(repository.validateCachedLibrarySummary().books.isEmpty())
        assertTrue(libraryFile.isFile)
        assertTrue(File(context.filesDir, "manga-library-index-v1").listFiles().orEmpty().none { it.extension == "properties" })
        assertEquals("Unindexed", repository.listBooks().single().title)
        assertEquals("Unindexed", repository.listCachedBooks().single().title)
    }

    @Test fun manualRefreshSummaryRebuildPersistsTheLatestIndexedTitle() {
        val source = sourceFile("Manual Refresh Chapter 1.cbz", archive("Before Refresh", 3))
        val imported = repository.importUri(Uri.fromFile(source), source.name).single()
        assertEquals("Before Refresh", repository.cachedLibrarySnapshot().series.single().title)

        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit()
            .putString("manual-title:${imported.name}", "After Refresh")
            .commit()

        val refreshed = repository.rebuildCachedLibrarySummary()
        val summaryFile = File(context.filesDir, "manga-library-summary-v2.json")
        assertEquals("After Refresh", refreshed.series.single().title)
        assertTrue(summaryFile.readText(Charsets.UTF_8).contains("After Refresh"))
        assertEquals("After Refresh", MangaRepository(context).cachedLibrarySnapshot().series.single().title)
    }

    @Test fun exactChapterProgressResolverUsesLatestSavedPageAndSliceInsteadOfStaleBook() {
        val source = sourceFile("Resume Chapter 1.cbz", archive("Resume", 8))
        repository.importUri(Uri.fromFile(source), source.name)
        val staleBook = repository.listBooks().single().copy(lastPageIndex = 0)
        repository.saveTitleProgress(staleBook, pageIndex = 5, sliceIndex = 2)

        val saved = repository.chapterReadingProgress(staleBook)

        assertNotNull(saved)
        assertEquals(5, saved!!.pageIndex)
        assertEquals(2, saved.sliceIndex)
    }

    @Test fun diskThumbnailSurvivesRepositoryRecreationAndAvoidsReopeningCbz() {
        val source = sourceFile("Cover Chapter 1.cbz", archive("Cover", 1, png(72, 96)))
        val imported = repository.importUri(Uri.fromFile(source), source.name).single()
        val book = repository.listBooks().single()
        val originalModified = imported.lastModified()
        val originalSize = imported.length()

        val first = repository.decodeCover(book, maxDimension = 64)
        assertNotNull(first)
        val thumbnailDirectory = File(context.cacheDir, "manga-cover-thumbnails-v1")
        assertTrue(thumbnailDirectory.listFiles().orEmpty().any { it.extension == "png" })

        imported.writeBytes(ByteArray(originalSize.toInt()) { (it % 239).toByte() })
        assertTrue(imported.setLastModified(originalModified))
        val reopenedRepository = MangaRepository(context)
        val reopenedBook = reopenedRepository.listBooks().single()
        assertEquals(book.pageEntries, reopenedBook.pageEntries)
        assertNotNull(reopenedRepository.decodeCover(reopenedBook, maxDimension = 64))
    }

    @Test fun changedCbzFingerprintInvalidatesPersistedMetadata() {
        val source = sourceFile("Changing Chapter 1.cbz", archive("Before", 1))
        val imported = repository.importUri(Uri.fromFile(source), source.name).single()
        val original = repository.listBooks().single()
        assertEquals("Before", original.title)
        assertEquals("pages/001.png", original.pageEntryOrNull(0))
        assertTrue(repository.pageEntriesCacheSizeBytesForTesting() > 0)
        val oldModified = imported.lastModified()

        imported.writeBytes(archive("After Update", 2, pageDirectory = "updated-pages"))
        assertTrue(imported.setLastModified(oldModified + 5_000L))

        val refreshed = repository.listBooks().single()
        assertEquals("After Update", refreshed.title)
        assertEquals(2, refreshed.pageCount)
        assertEquals("updated-pages/001.png", refreshed.pageEntryOrNull(0))
        assertTrue(repository.pageEntriesCacheSizeBytesForTesting() <= 16 * 1024 * 1024)
    }

    @Test fun compactVersionTwoSummaryStoresPageCountsAndResolvesNamesFromTheIndex() {
        val source = sourceFile("Compact Summary Chapter 1.cbz", archive("Compact Summary", 3))
        repository.importUri(Uri.fromFile(source), source.name)

        val persisted = repository.validateCachedLibrarySummary()
        val summaryFile = File(context.filesDir, "manga-library-summary-v2.json")
        val summaryText = summaryFile.readText(Charsets.UTF_8)
        assertEquals(3, persisted.books.single().pageCount)
        assertTrue(summaryText.contains("pageCount"))
        assertFalse(summaryText.contains("pages/001.png"))

        val reopened = MangaRepository(context).cachedLibrarySnapshot()
        assertEquals(3, reopened.books.single().pageCount)
        assertEquals("pages/001.png", reopened.books.single().pageEntryOrNull(0))
    }

    @Test fun versionOneSummaryIsIgnoredAndRebuiltFromSavedMetadata() {
        val source = sourceFile("Legacy Summary Chapter 1.cbz", archive("Legacy Summary", 2))
        val imported = repository.importUri(Uri.fromFile(source), source.name).single()
        repository.listBooks()
        File(context.filesDir, "manga-library-summary-v1.json").writeText("old disposable cache")

        val reopened = MangaRepository(context)
        assertEquals("Legacy Summary", reopened.cachedLibrarySnapshot().series.single().title)
        val rebuilt = reopened.validateCachedLibrarySummary()

        assertEquals("Legacy Summary", rebuilt.series.single().title)
        assertTrue(imported.isFile)
        assertTrue(File(context.filesDir, "manga-library-summary-v2.json").isFile)
    }

    @Test fun savedLibraryIndexIsUsedIfTheLibraryDirectoryIsTemporarilyUnavailable() {
        val source = sourceFile("Retained Chapter 1.cbz", archive("Retained Series", 1))
        repository.importUri(Uri.fromFile(source), source.name)
        assertEquals("Retained Series", repository.listBooks().single().title)

        val library = File(context.filesDir, "manga-library")
        val unavailable = File(context.filesDir, "manga-library-temporarily-unavailable")
        assertTrue(library.renameTo(unavailable))
        try {
            val retained = repository.listBooks()
            assertEquals(1, retained.size)
            assertEquals("Retained Series", retained.single().title)
        } finally {
            unavailable.renameTo(library)
        }
    }

    @Test fun groupedSummaryPersistsAcrossRepositoryRestartAndInvalidatesForProgressAndImports() {
        val firstSource = sourceFile("Summary First.cbz", archive("Summary First", 8))
        val firstImport = repository.importUri(Uri.fromFile(firstSource), firstSource.name).single()
        repository.validateCachedLibrarySummary()
        val initial = repository.cachedLibrarySnapshot()
        assertEquals(listOf("Summary First"), initial.series.map { it.title })
        assertTrue(File(context.filesDir, "manga-library-summary-v2.json").isFile)

        repository.saveProgress(initial.books.single(), pageIndex = 4)
        val reopenedRepository = MangaRepository(context)
        val firstListAfterProgress = reopenedRepository.cachedLibrarySnapshot()
        assertEquals(0, firstListAfterProgress.books.single().lastPageIndex)
        val reconciledProgress = reopenedRepository.validateCachedLibrarySummary()
        assertEquals(4, reconciledProgress.books.single().lastPageIndex)

        val secondSource = sourceFile("Summary Second.cbz", archive("Summary Second", 3))
        repository.importUri(Uri.fromFile(secondSource), secondSource.name)
        val afterImportRepository = MangaRepository(context)
        val firstListAfterImport = afterImportRepository.cachedLibrarySnapshot()
        assertEquals(setOf("Summary First"), firstListAfterImport.series.map { it.title }.toSet())
        val afterImport = afterImportRepository.validateCachedLibrarySummary()
        assertEquals(setOf("Summary First", "Summary Second"), afterImport.series.map { it.title }.toSet())
        assertEquals(4, afterImport.books.first { it.file.name == firstImport.name }.lastPageIndex)
    }

    @Test fun corruptGroupedSummaryRebuildsFromMetadataWithoutDeletingLibraryData() {
        val source = sourceFile("Recoverable Chapter 1.cbz", archive("Recoverable", 5))
        val imported = repository.importUri(Uri.fromFile(source), source.name).single()
        repository.saveProgress(repository.listBooks().single(), pageIndex = 3)
        val beforeBytes = imported.readBytes()
        repository.cachedLibrarySnapshot()

        val summaryFile = File(context.filesDir, "manga-library-summary-v2.json")
        summaryFile.writeText("{damaged snapshot", Charsets.UTF_8)

        val recovered = MangaRepository(context).cachedLibrarySnapshot()
        assertEquals("Recoverable", recovered.series.single().title)
        assertEquals(3, recovered.books.single().lastPageIndex)
        assertTrue(imported.isFile)
        assertTrue(beforeBytes.contentEquals(imported.readBytes()))
        assertTrue(summaryFile.readText(Charsets.UTF_8).contains("damaged snapshot"))

        val rebuilt = MangaRepository(context).validateCachedLibrarySummary()
        assertEquals("Recoverable", rebuilt.series.single().title)
        assertEquals(3, rebuilt.books.single().lastPageIndex)
        assertTrue(summaryFile.readText(Charsets.UTF_8).contains("Recoverable"))
    }

    @Test fun largeSyntheticLibrarySnapshotBenchmarkReportsFirstListAndBackgroundReconciliation() {
        val library = File(context.filesDir, "manga-library").apply { mkdirs() }
        val indexDirectory = File(context.filesDir, "manga-library-index-v1").apply { mkdirs() }
        val titleCount = 1_000
        val baseTime = 1_700_000_000_000L
        repeat(titleCount) { titleIndex ->
            repeat(2) { chapterIndex ->
                val chapterNumber = chapterIndex + 1
                val title = "Synthetic Series ${titleIndex.toString().padStart(4, '0')}"
                val chapter = "Chapter $chapterNumber"
                val file = File(library, "Synthetic-${titleIndex}-$chapterNumber.cbz").apply {
                    writeBytes(byteArrayOf((chapterIndex + 1).toByte()))
                    setLastModified(baseTime + titleIndex * 2L + chapterIndex)
                }
                val properties = Properties().apply {
                    setProperty("version", "1")
                    setProperty("path", file.canonicalPath)
                    setProperty("size", file.length().toString())
                    setProperty("modified", file.lastModified().toString())
                    setProperty("page-count", "1")
                    setProperty("page.0", "page-1.png")
                    setProperty("title", title)
                    setProperty("chapter", chapter)
                    setProperty("category", MangaCategory.Manga.name)
                    setProperty("chapter-number", chapterNumber.toString())
                    setProperty("category-metadata-version", "1")
                }
                FileOutputStream(File(indexDirectory, "synthetic-$titleIndex-$chapterNumber.properties")).use {
                    properties.store(it, null)
                }
            }
        }

        val benchmarkRepository = MangaRepository(context)
        val seeded = benchmarkRepository.validateCachedLibrarySummary()
        assertEquals(titleCount, seeded.series.size)
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit()
            .putString("manual-title:Synthetic-0-1.cbz", "Reconciled Synthetic Series")
            .putString("manual-title:Synthetic-0-2.cbz", "Reconciled Synthetic Series")
            .commit()

        val firstListStarted = System.nanoTime()
        val firstList = benchmarkRepository.cachedLibrarySnapshot()
        val firstListMillis = (System.nanoTime() - firstListStarted) / 1_000_000L
        assertEquals(titleCount, firstList.series.size)
        assertEquals("Synthetic Series 0000", firstList.series.first().title)

        val reconcileStarted = System.nanoTime()
        val reconciled = benchmarkRepository.validateCachedLibrarySummary()
        val reconcileMillis = (System.nanoTime() - reconcileStarted) / 1_000_000L
        val warmStarted = System.nanoTime()
        val warm = benchmarkRepository.cachedLibrarySnapshot()
        val warmMillis = (System.nanoTime() - warmStarted) / 1_000_000L

        assertEquals(titleCount, reconciled.series.size)
        assertEquals(
            "Reconciled Synthetic Series",
            reconciled.series.single { it.allChapters.any { book -> book.file.name == "Synthetic-0-1.cbz" } }.title
        )
        assertEquals(titleCount * 2, firstList.books.size)
        assertEquals(titleCount, warm.series.size)
        assertEquals(2, warm.series.first().allChapters.size)
        println("Library startup benchmark: first_list_ms=${firstListMillis}, background_reconciliation_ms=${reconcileMillis}, warm_snapshot_ms=${warmMillis}, books=${firstList.books.size}, cache=${File(context.filesDir, "manga-library-summary-v2.json").length()} bytes")
    }


    private fun sourceFile(name: String, bytes: ByteArray): File = File(context.cacheDir, name).apply {
        parentFile?.mkdirs()
        writeBytes(bytes)
    }

    private fun archive(
        title: String,
        pageCount: Int,
        pageBytes: ByteArray = byteArrayOf(1, 2, 3),
        pageDirectory: String = "pages"
    ): ByteArray =
        ByteArrayOutputStream().use { output ->
            ZipOutputStream(output).use { zip ->
                zip.putNextEntry(ZipEntry("ComicInfo.xml"))
                zip.write("<ComicInfo><Series>$title</Series><Number>1</Number></ComicInfo>".toByteArray())
                zip.closeEntry()
                repeat(pageCount) { index ->
                    zip.putNextEntry(ZipEntry("$pageDirectory/${(index + 1).toString().padStart(3, '0')}.png"))
                    zip.write(pageBytes)
                    zip.closeEntry()
                }
            }
            output.toByteArray()
        }

    private fun png(width: Int, height: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        return ByteArrayOutputStream().use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            bitmap.recycle()
            output.toByteArray()
        }
    }
}

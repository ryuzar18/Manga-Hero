package com.ishar.mangahero.data

import android.content.Context
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class TitleReadingProgressTest {
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var repository: MangaRepository

    @Before
    fun setUp() {
        File(context.filesDir, "manga-library").deleteRecursively()
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
        repository = MangaRepository(context)
    }

    @After
    fun tearDown() {
        File(context.filesDir, "manga-library").deleteRecursively()
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun titleProgressRoundTripsPageAndSliceAndSurvivesRecreation() {
        val book = book("one.cbz", "One", "Chapter 1", 4)
        repository.saveTitleProgress(book, 3, 2)
        val recreated = MangaRepository(context)

        val progress = recreated.titleProgress(series(book))
        assertEquals(book.file.name, progress?.book?.file?.name)
        assertEquals(3, progress?.pageIndex)
        assertEquals(2, progress?.sliceIndex)
    }

    @Test
    fun legacyProgressMigratesOnlyWithinTitleAndUnreadIsNull() {
        val unread = book("unread.cbz", "Unread", "Chapter 1", 4)
        assertNull(repository.titleProgress(series(unread)))

        val legacy = book("legacy.cbz", "Legacy", "Chapter 1", 4)
        repository.saveProgress(legacy, 2)
        assertEquals(2, repository.titleProgress(series(legacy))?.pageIndex)
        assertNull(repository.titleProgress(series(book("other.cbz", "Other", "Chapter 1", 4))))
    }

    @Test
    fun listBooksLeavesImportedTitleUnreadUntilItIsSaved() {
        val source = File(context.cacheDir, "unread-fixture.cbz").apply { writeBytes(tinyCbz()) }
        repository.importUri(Uri.fromFile(source), source.name)

        val books = repository.listBooks()
        assertEquals(1, books.size)
        assertNull(repository.titleProgress(groupMangaBooks(books).single()))
    }

    @Test
    fun historyAtPageZeroQualifiesAndLatestChapterHistoryWins() {
        val first = book("first.cbz", "History", "Chapter 1", 4)
        val latest = book("latest.cbz", "History", "Chapter 2", 4)
        repository.recordChapterRead(first, 10)
        repository.recordChapterRead(latest, 20)

        val progress = repository.titleProgress(series(first, latest))!!
        assertEquals(latest.file.name, progress.book.file.name)
        assertEquals(0, progress.pageIndex)
    }

    @Test
    fun unreadTitleHasZeroPercentUntilItsFirstPageIsOpened() {
        val fresh = book("fresh.cbz", "Fresh", "Chapter 1", 50)
        val title = series(fresh)

        assertEquals(0, repository.titleProgressPercentage(title))

        repository.recordChapterRead(fresh, timestamp = 1)
        repository.saveTitleProgress(fresh, pageIndex = 0, sliceIndex = 0)
        assertEquals(2, repository.titleProgressPercentage(title))
    }

    @Test
    fun titleProgressPercentageAccumulatesPagesAcrossUniqueChapters() {
        val first = book("aggregate-1.cbz", "Aggregate", "Chapter 1", 4)
        val second = book("aggregate-2.cbz", "Aggregate", "Chapter 2", 6)
        val unread = book("aggregate-3.cbz", "Aggregate", "Chapter 3", 6)
        val title = series(first, second, unread)
        repository.recordChapterRead(first, timestamp = 1)
        repository.saveTitleProgress(first, pageIndex = 1)
        repository.recordChapterRead(second, timestamp = 2)
        repository.saveTitleProgress(second, pageIndex = 2)

        assertEquals(31, repository.titleProgressPercentage(title))
        assertEquals(second.file.name, repository.titleProgress(title)?.book?.file?.name)
        assertEquals(2, repository.titleProgress(title)?.pageIndex)
    }

    @Test
    fun titleProgressPercentageDoesNotCountEquivalentPhysicalChaptersTwice() {
        val representative = book("aggregate-primary.cbz", "Duplicates", "Chapter 1", 4)
        val duplicate = book("aggregate-copy.cbz", "Duplicates", "Chapter 1", 4)
        repository.recordChapterRead(duplicate, timestamp = 1)
        repository.saveTitleProgress(duplicate, pageIndex = 1)

        assertEquals(50, repository.titleProgressPercentage(series(representative, duplicate)))
    }

    @Test
    fun exactPhysicalDuplicateResolvesThroughAllChapters() {
        val representative = book("representative.cbz", "Duplicates", "Chapter 1", 2)
        val duplicate = book("duplicate.cbz", "Duplicates", "Chapter 1", 5)
        repository.saveTitleProgress(duplicate, 4, 1)

        val progress = repository.titleProgress(series(representative, duplicate))!!
        assertEquals(duplicate.file.name, progress.book.file.name)
        assertEquals(4, progress.pageIndex)
        assertEquals(1, progress.sliceIndex)
    }

    @Test
    fun logicalReplacementWithSameChapterFallsBackAndClamps() {
        val old = book("old.cbz", "Title", "Chapter 1", 4)
        old.file.writeBytes(byteArrayOf(1))
        old.file.setLastModified(100)
        repository.saveTitleProgress(old, 99, -4)
        val replacement = book("replacement.cbz", "Title", "Chapter 1", 2)
        replacement.file.writeBytes(byteArrayOf(2))
        replacement.file.setLastModified(200)

        val progress = repository.titleProgress(series(replacement))!!
        assertEquals(replacement.file.name, progress.book.file.name)
        assertEquals(1, progress.pageIndex)
        assertEquals(0, progress.sliceIndex)
    }

    @Test
    fun deletingSeriesClearsTitleKeysSoReimportedTitleIsUnread() {
        val firstSource = File(context.cacheDir, "Reimport - Chapter 1.cbz").apply { writeBytes(tinyCbz()) }
        repository.importUri(Uri.fromFile(firstSource), firstSource.name)
        val firstBook = repository.listBooks().single()
        val firstSeries = series(firstBook)
        repository.saveTitleProgress(firstBook, 1, 0)
        assertEquals(1, repository.deleteSeriesAndUpdateSummary(firstSeries).outcome.deletedFiles)

        val secondSource = File(context.cacheDir, "Reimport - Chapter 1.cbz").apply { writeBytes(tinyCbz()) }
        repository.importUri(Uri.fromFile(secondSource), secondSource.name)
        assertNull(repository.titleProgress(groupMangaBooks(repository.listBooks()).single()))
    }

    @Test
    fun savingTitleProgressRetainsUnrelatedPreferences() {
        val preferences = context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE)
        preferences.edit().putString("unrelated-preference", "retained").commit()

        repository.saveTitleProgress(book("retained.cbz", "Retained", "Chapter 1", 2), 1, 0)

        assertEquals("retained", preferences.getString("unrelated-preference", null))
    }

    @Test
    fun resettingTitlePositionPreservesHistoryCategoryFilesAndOtherTitlePosition() {
        val targetFirst = libraryBook("Reset Chapter 1.cbz", "Reset", "Chapter 1", 4)
        val targetLatest = libraryBook("Reset Chapter 3.cbz", "Reset", "Chapter 3", 4)
        val targetSeries = series(targetFirst, targetLatest)
        val otherBook = libraryBook("Other Chapter 1.cbz", "Other", "Chapter 1", 4)
        val otherSeries = series(otherBook)
        val targetBytes = listOf(targetFirst, targetLatest).map { it.file.readBytes().toList() }
        val otherBytes = otherBook.file.readBytes().toList()

        repository.saveCategory(targetSeries, MangaCategory.Manhwa)
        repository.recordChapterRead(targetLatest, timestamp = 12_345L)
        repository.saveProgress(targetFirst, pageIndex = 3)
        repository.saveTitleProgress(targetLatest, pageIndex = 2, sliceIndex = 1)
        repository.recordChapterRead(otherBook, timestamp = 54_321L)
        repository.saveTitleProgress(otherBook, pageIndex = 1, sliceIndex = 2)

        assertTrue(repository.resetTitleProgress(targetSeries))

        assertNull(repository.titleProgress(targetSeries))
        assertEquals(0, repository.titleProgressPercentage(targetSeries))
        assertTrue(repository.hasTitleBeenOpened(targetSeries))
        assertEquals(12_345L, repository.recentChaptersForSeries(listOf(targetSeries)).single().lastReadAt)
        assertEquals(MangaCategory.Manhwa, repository.categoryFor(targetSeries))
        assertEquals(targetBytes, listOf(targetFirst, targetLatest).map { it.file.readBytes().toList() })

        val otherProgress = repository.titleProgress(otherSeries)!!
        assertEquals(otherBook.file.name, otherProgress.book.file.name)
        assertEquals(1, otherProgress.pageIndex)
        assertEquals(2, otherProgress.sliceIndex)
        assertEquals(50, repository.titleProgressPercentage(otherSeries))
        assertEquals(54_321L, repository.recentChaptersForSeries(listOf(otherSeries)).single().lastReadAt)
        assertEquals(otherBytes, otherBook.file.readBytes().toList())
        assertNull(MangaRepository(context).titleProgress(targetSeries))
    }

    @Test
    fun resetBaselineAllowsNewResumeWithoutCountingOldChapterHistoryAgain() {
        val first = libraryBook("Reset baseline Chapter 1.cbz", "Reset baseline", "Chapter 1", 4)
        val latest = libraryBook("Reset baseline Chapter 3.cbz", "Reset baseline", "Chapter 3", 4)
        val target = series(first, latest)
        repository.recordChapterRead(latest, timestamp = 12_345L)
        repository.saveTitleProgress(latest, pageIndex = 3, sliceIndex = 1)
        assertTrue(repository.resetTitleProgress(target))

        repository.recordChapterRead(first, timestamp = 54_321L)
        repository.saveTitleProgress(first, pageIndex = 1, sliceIndex = 0)

        val progress = repository.titleProgress(target)!!
        assertEquals(first.file.name, progress.book.file.name)
        assertEquals(1, progress.pageIndex)
        assertEquals(25, repository.titleProgressPercentage(target))
    }

    private fun series(vararg books: MangaBook) = groupMangaBooks(books.toList()).single()

    private fun libraryBook(name: String, title: String, chapter: String, pages: Int): MangaBook {
        val file = File(context.filesDir, "manga-library/$name").apply {
            parentFile?.mkdirs()
            writeBytes(byteArrayOf(1, 2, 3))
        }
        return MangaBook(file, title, chapter, (0 until pages).map { "page-$it.png" }, 0)
    }

    private fun book(name: String, title: String, chapter: String, pages: Int) = MangaBook(
        file = File(context.filesDir, name),
        title = title,
        chapter = chapter,
        pageEntries = (0 until pages).map { "page-$it.png" },
        lastPageIndex = 0
    )

    private fun tinyCbz(): ByteArray = ByteArrayOutputStream().use { output ->
        ZipOutputStream(output).use { zip ->
            zip.putNextEntry(ZipEntry("page.png"))
            zip.write(Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="))
            zip.closeEntry()
        }
        output.toByteArray()
    }
}

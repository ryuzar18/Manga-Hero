package com.ishar.mangahero.data

import android.content.Context
import java.io.File
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class MergedTitleRegressionTest {
    private val context: Context = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("manga-reader", 0)
    private val library get() = File(context.filesDir, "manga-library")
    private val legacyUndo get() = File(context.filesDir, "manga-library-undo-v1")
    private val legacyBin get() = File(context.filesDir, "manga-recycle-bin-v1")
    @Before fun prepare() { library.deleteRecursively(); legacyUndo.deleteRecursively(); legacyBin.deleteRecursively(); prefs.edit().clear().commit() }
    @After fun clean() { library.deleteRecursively(); legacyUndo.deleteRecursively(); legacyBin.deleteRecursively(); prefs.edit().clear().commit() }

    @Test fun comicInfoNamesAndNumbersDeduplicateIndependently() {
        archive("a.cbz", "1", "Arrival", "Provider A")
        archive("b.cbz", "2", "Arrival", "Provider B")
        archive("c.cbz", "01.00", "Renamed", "Provider C")
        archive("d.cbz", "3", "Next", "Provider D")
        val repository = MangaRepository(context)
        val books = repository.listBooks()
        assertEquals("Arrival", books.first { it.file.name == "a.cbz" }.chapterName)
        assertEquals("1", books.first { it.file.name == "a.cbz" }.chapterNumber)
        val merged = groupMangaBooks(books).single()
        assertEquals(2, merged.chapterCount)
        assertEquals(4, merged.allChapters.size)
        assertEquals(setOf("Provider A", "Provider B", "Provider C", "Provider D"), merged.providerNames.toSet())
    }

    @Test fun exactCaseOnlyTitlesAndNormalizedNumberMatching() {
        fun chapter(file: String, title: String, label: String) = MangaBook(File(file), title, label, listOf("1.png"), 0)
        val groups = groupMangaBooks(listOf(
            chapter("a", "Title", "Chapter 001"),
            chapter("b", "TITLE", "Episode 1.00"),
            chapter("c", "Title ", "Chapter 2"),
            chapter("d", "Title!", "Chapter 3")
        ))
        assertEquals(3, groups.size)
        assertEquals(3, groups.map { it.identity }.distinct().size)
        assertEquals(1, groups.single { it.title == "Title" }.chapterCount)
    }

    @Test fun legacySourcePreferencesMigrateAndDeletingMergedTitleRemovesEveryLibraryCopyOnly() {
        archive("a.cbz", "1", "Same", "Provider A")
        archive("b.cbz", "1", "Same", "Provider B")
        val legacyColorKey = "series-color-override:source:content://source/a.cbz"
        prefs.edit().putString("category:source:content://source/a.cbz", "Manhwa")
            .putString(legacyColorKey, "NonFullColor").commit()
        val repository = MangaRepository(context)
        val merged = groupMangaBooks(repository.listBooks()).single()
        assertEquals(MangaCategory.Manhwa, repository.categoryFor(merged))
        assertEquals("NonFullColor", prefs.getString(legacyColorKey, null))
        val source = File(context.cacheDir, "untouched-source.cbz").apply { writeText("not a library file") }
        val outcome = repository.deleteSeriesAndUpdateSummary(merged).outcome
        assertEquals(2, outcome.deletedFiles)
        assertEquals(0, outcome.failedFiles)
        assertTrue(repository.listBooks().isEmpty())
        assertTrue(source.exists())
        source.delete()
    }

    @Test fun userMergeChangesDisplayGroupingWithoutUndoAndKeepsExactProgress() {
        archive("a.cbz", "1", "Arrival", "Provider A", "Original A")
        archive("b.cbz", "01.00", "Different wording", "Provider B", "Original B")
        val repository = MangaRepository(context)
        val initial = groupMangaBooks(repository.listBooks())
        assertEquals(2, initial.size)
        val a = initial.single { it.title == "Original A" }
        val b = initial.single { it.title == "Original B" }
        val bookB = b.allChapters.single()
        repository.saveTitleProgress(bookB, 0, 1)
        repository.recordChapterRead(bookB, 50_000L)
        val bytesBefore = bookB.file.readBytes()

        assertTrue(repository.mergeTitles(listOf(a, b), "Combined shelf"))
        val merged = groupMangaBooks(repository.listBooks()).single()
        assertEquals("Combined shelf", merged.title)
        assertEquals(1, merged.chapterCount)
        assertEquals(2, merged.allChapters.size)
        assertEquals(setOf("Provider A", "Provider B"), merged.providerNames.toSet())
        assertEquals(setOf("Original A", "Original B"), merged.allChapters.mapNotNull { it.sourceMangaFolder }.toSet())
        val mergedProgress = repository.titleProgress(merged)
        assertEquals("b.cbz", mergedProgress?.book?.file?.name)
        assertEquals(0, mergedProgress?.pageIndex)
        assertEquals(1, mergedProgress?.sliceIndex)
        assertTrue(bookB.file.readBytes().contentEquals(bytesBefore))
        assertFalse(prefs.contains("merge-undo-stack:${merged.identity}"))
        val persistedMerge = groupMangaBooks(MangaRepository(context).listBooks()).single()
        assertEquals("Combined shelf", persistedMerge.title)
        assertEquals("b.cbz", repository.titleProgress(persistedMerge)?.book?.file?.name)
        assertEquals(1, repository.titleProgress(persistedMerge)?.sliceIndex)
    }

    @Test fun mergeRejectsUnselectedNameCollisionAndLibraryDeletionIsPermanent() {
        archive("a.cbz", "1", "One", "Provider A", "Title A")
        archive("b.cbz", "2", "Two", "Provider B", "Title B")
        archive("c.cbz", "3", "Three", "Provider C", "Title C")
        val repository = MangaRepository(context)
        val groups = groupMangaBooks(repository.listBooks())
        assertFalse(repository.mergeTitles(groups.filter { it.title != "Title C" }, "Title C"))
        assertEquals(3, groupMangaBooks(repository.listBooks()).size)
        val titleA = groupMangaBooks(repository.listBooks()).single { it.title == "Title A" }
        repository.saveTitleProgress(titleA.allChapters.single(), 0, 0)
        val outcome = repository.deleteSeriesAndUpdateSummary(titleA).outcome
        assertEquals(1, outcome.deletedFiles)
        assertEquals(0, outcome.failedFiles)
        assertTrue(repository.listBooks().none { it.file.name == "a.cbz" })
        assertFalse(File(library, "a.cbz").exists())
        assertNull(repository.titleProgress(titleA))
        assertEquals(setOf("Title B", "Title C"), groupMangaBooks(repository.listBooks()).map { it.title }.toSet())
    }

    @Test fun batchDeletePermanentlyRemovesCopiesCategoriesAndProgress() {
        archive("a.cbz", "1", "A", "Provider A", "Batch A")
        archive("b.cbz", "2", "B", "Provider B", "Batch B")
        val repository = MangaRepository(context)
        val before = groupMangaBooks(repository.listBooks())
        val titleA = before.single { it.title == "Batch A" }
        val titleB = before.single { it.title == "Batch B" }
        repository.saveCategory(titleA, MangaCategory.Doujin)
        repository.saveCategory(titleB, MangaCategory.Pornhwa)
        repository.saveTitleProgress(titleA.allChapters.single(), 0, 1)
        repository.saveTitleProgress(titleB.allChapters.single(), 0, 2)

        val removed = repository.deleteSeriesBatch(listOf(titleA, titleB))

        assertEquals(DeleteOutcome(2, 0), removed)
        assertTrue(repository.listBooks().isEmpty())
        assertFalse(File(library, "a.cbz").exists())
        assertFalse(File(library, "b.cbz").exists())
        assertNull(repository.titleProgress(titleA))
        assertNull(repository.titleProgress(titleB))
        assertFalse(prefs.contains("category:${titleA.identity}"))
        assertFalse(prefs.contains("category:${titleB.identity}"))
    }

    @Test fun categoryImportDoesNotGuessMatureFromTitleOrFilenameAndUsesExactComicInfoGenre() {
        archive("hentai-title.cbz", "1", "Hentai chapter", "Provider A", "Adult title")
        archive("explicit-genre.cbz", "1", "Ordinary chapter", "Provider B", "Ordinary", genre = "Pornhwa")
        val repository = MangaRepository(context)
        val titles = groupMangaBooks(repository.listBooks())

        assertEquals(MangaCategory.Manga, repository.categoryFor(titles.single { it.title == "Adult title" }))
        assertEquals(MangaCategory.Pornhwa, repository.categoryFor(titles.single { it.title == "Ordinary" }))
    }

    private fun archive(name: String, number: String, chapterName: String, provider: String, folder: String = "Merged", genre: String? = null) {
        library.mkdirs()
        ZipOutputStream(File(library, name).outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("ComicInfo.xml"))
            val genreTag = genre?.let { "<Genre>$it</Genre>" }.orEmpty()
            zip.write("<ComicInfo><Series>Merged</Series><Number>$number</Number><Title>$chapterName</Title>$genreTag</ComicInfo>".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("1.png"))
            zip.write(Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="))
            zip.closeEntry()
        }
        prefs.edit().putString("source-provider:$name", provider)
            .putString("source-manga-folder:$name", folder)
            .putString("source-folder-uri:$name", "content://source/$name").commit()
    }
}

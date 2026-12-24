package com.ishar.mangahero.data

import android.graphics.Bitmap
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MangaRepositoryIntegrationTest {
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var repository: MangaRepository

    @Before
    fun setUp() {
        File(context.filesDir, "manga-library").deleteRecursively()
        context.getSharedPreferences("manga-reader", 0).edit().clear().commit()
        repository = MangaRepository(context)
    }

    @Test
    fun legacyCategoryAssignmentsRemainUntouchedAndHiddenFromActiveCategories() {
        val book = MangaBook(
            file = File(context.cacheDir, "legacy-category.cbz"),
            title = "Legacy title",
            chapter = "Chapter 1",
            pageEntries = listOf("page.png"),
            lastPageIndex = 0,
            suggestedCategory = MangaCategory.Hentai
        )
        val series = MangaSeries(title = book.title, chapters = listOf(book))
        val preferences = context.getSharedPreferences("manga-reader", 0)

        assertEquals(MangaCategory.NoCategory, repository.categoryFor(series))
        assertTrue(repository.isNsfwSeries(series))

        preferences.edit().putString("category:legacy title", "Hentai").apply()
        assertEquals(MangaCategory.Hentai, repository.categoryFor(series))
        assertEquals("Hentai", preferences.getString("category:legacy title", null))
        assertNull(preferences.getString("category:${series.identity}", null))
        assertFalse(ACTIVE_MANGA_CATEGORIES.contains(repository.categoryFor(series)))
        assertTrue(runCatching { repository.saveCategory(series, MangaCategory.Hentai) }.isFailure)
        assertTrue(runCatching { repository.saveCategory(series, MangaCategory.NoCategory) }.isFailure)
        assertEquals("Hentai", preferences.getString("category:legacy title", null))

        preferences.edit().putString("category:${series.identity}", "Manga").apply()
        assertEquals(MangaCategory.Manga, repository.categoryFor(series))
        assertFalse(repository.isNsfwSeries(series))
        assertEquals("Hentai", preferences.getString("category:legacy title", null))
    }

    @Test
    fun explicitCbzMetadataPrecedesTitleFilenameAndFolderClues() {
        val book = MangaBook(
            file = File(context.cacheDir, "Manhwa Chapter 1.cbz"),
            title = "Manhwa title",
            chapter = "Chapter 1",
            pageEntries = listOf("page.png"),
            lastPageIndex = 0,
            suggestedCategory = MangaCategory.Manga,
            sourceMangaFolder = "Manhwa folder"
        )
        val series = MangaSeries(
            title = book.title,
            chapters = listOf(book),
            mangaFolderName = book.sourceMangaFolder,
            allChapters = listOf(book)
        )

        assertEquals(MangaCategory.Manga, repository.categoryFor(series))
    }

    @Test
    fun legacyNsfwMetadataIsNotDemotedBySafeTextClues() {
        val book = MangaBook(
            file = File(context.cacheDir, "Manhwa Chapter 1.cbz"),
            title = "Manhwa title",
            chapter = "Chapter 1",
            pageEntries = listOf("page.png"),
            lastPageIndex = 0,
            suggestedCategory = MangaCategory.Hentai
        )
        val series = MangaSeries(title = book.title, chapters = listOf(book), allChapters = listOf(book))

        assertEquals(MangaCategory.NoCategory, repository.categoryFor(series))
        assertTrue(repository.isNsfwSeries(series))
    }

    @Test
    fun manualCategoryAssignmentPrecedesMetadataAndTextClues() {
        val book = MangaBook(
            file = File(context.cacheDir, "Manhwa Chapter 1.cbz"),
            title = "Manhwa title",
            chapter = "Chapter 1",
            pageEntries = listOf("page.png"),
            lastPageIndex = 0,
            suggestedCategory = MangaCategory.Manga
        )
        val series = MangaSeries(title = book.title, chapters = listOf(book), allChapters = listOf(book))
        repository.saveCategory(series, MangaCategory.Doujin)

        assertEquals(MangaCategory.Doujin, repository.categoryFor(series))
    }

    @After
    fun tearDown() {
        File(context.filesDir, "manga-library").deleteRecursively()
        context.getSharedPreferences("manga-reader", 0).edit().clear().commit()
    }

    @Test
    fun fileUriImportDeletesOriginalOnlyAfterSuccessfulImport() {
        val source = sourceFile("successful.cbz", cbz("page.png" to png(16, 16, 100)))

        val imported = repository.importUri(Uri.fromFile(source), source.name)

        assertEquals(1, imported.size)
        assertFalse(source.exists())
        assertEquals(1, repository.listBooks().size)
    }

    @Test
    fun malformedArchiveRetainsOriginalSource() {
        val source = sourceFile("malformed.cbz", byteArrayOf(0x43, 0x42, 0x5a, 0x00))

        assertTrue(runCatching { repository.importUri(Uri.fromFile(source), source.name) }.isFailure)
        assertTrue(source.exists())
        assertTrue(repository.listBooks().isEmpty())
    }

    @Test
    fun ownLibraryContentAndFileProviderUrisCannotBeImported() {
        val source = sourceFile("library-source.cbz", cbz("page.png" to png(8, 8, 100)))
        val libraryUri = Uri.fromFile(File(context.filesDir, "manga-library/library-source.cbz"))
        val providerUri = Uri.parse("content://${context.packageName}.fileprovider/files/library-source.cbz")

        assertTrue(runCatching { repository.importUri(libraryUri, "library-source.cbz") }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(runCatching { repository.importUri(providerUri, "library-source.cbz") }.exceptionOrNull() is IllegalArgumentException)
        assertTrue(source.exists())
    }

    @Test
    fun deletingSeriesDoesNotDeleteSourceRecreatedAfterImportOrItsDirectory() {
        val sourceDirectory = File(context.cacheDir, "source-directory").apply { mkdirs() }
        val source = File(sourceDirectory, "recreated.cbz").apply { writeBytes(cbz("page.png" to png(8, 8, 100))) }
        val imported = repository.importUri(Uri.fromFile(source), source.name).single()
        val recreated = File(sourceDirectory, source.name).apply { writeBytes(cbz("new-page.png" to png(8, 8, 100))) }
        val book = repository.listBooks().single()
        val series = groupMangaBooks(listOf(book)).single()

        val outcome = repository.deleteSeriesAndUpdateSummary(series).outcome

        assertEquals(1, outcome.deletedFiles)
        assertFalse(imported.exists())
        assertTrue(recreated.exists())
        assertTrue(sourceDirectory.exists())
        sourceDirectory.deleteRecursively()
    }

    @Test
    fun colorTagsAreIgnoredWhileCategoryMetadataPagesAndLegacyValuesRemainAvailable() {
        val derivedDirectory = File(context.filesDir, "colorized-pages").apply { mkdirs() }
        val existingDerivedPage = File(derivedDirectory, "legacy-ai-page.jpg").apply { writeBytes(byteArrayOf(8, 7, 6, 5)) }
        val derivedBefore = existingDerivedPage.readBytes()
        val pageBytes = byteArrayOf(1, 2, 3, 4) // Deliberately not an image: metadata must be sufficient.
        val comicInfo = "<ComicInfo><Series>Metadata Manga</Series><Number>1</Number><BlackAndWhite>Yes</BlackAndWhite><Genre>Manhwa</Genre></ComicInfo>".toByteArray()
        val source = sourceFile("Metadata Manga.cbz", cbz("ComicInfo.xml" to comicInfo, "page.png" to pageBytes))

        try {
            repository.importUri(Uri.fromFile(source), source.name)
            val imported = repository.listBooks().single()
            assertEquals("Metadata Manga", imported.title)
            assertEquals(MangaCategory.Manhwa, imported.suggestedCategory)
            assertArrayEquals(pageBytes, repository.readPageBytes(imported, 0))
            assertTrue(existingDerivedPage.exists())
            assertArrayEquals(derivedBefore, existingDerivedPage.readBytes())
            val legacyKey = "series-color-override:${groupMangaBooks(listOf(imported)).single().identity}"
            context.getSharedPreferences("manga-reader", 0).edit().putString(legacyKey, "FullColor").commit()
            repository.listBooks()
            assertEquals("FullColor", context.getSharedPreferences("manga-reader", 0).getString(legacyKey, null))
        } finally {
            derivedDirectory.deleteRecursively()
        }
    }

    @Test
    fun openedTitleWithRoundedZeroProgressIsNotMarkedNeverOpened() {
        val largeChapter = MangaBook(
            file = File(context.cacheDir, "Large title Chapter 1.cbz"),
            title = "Large title",
            chapter = "Chapter 1",
            pageEntries = List(1_000) { "page-$it.png" },
            lastPageIndex = 0
        )
        val series = groupMangaBooks(listOf(largeChapter)).single()

        assertEquals(0, repository.titleProgressPercentage(series))
        assertFalse(repository.hasTitleBeenOpened(series))

        repository.recordChapterRead(largeChapter, timestamp = 1L)

        assertEquals(0, repository.titleProgressPercentage(series))
        assertTrue(repository.hasTitleBeenOpened(series))
    }

    private fun sourceFile(name: String, bytes: ByteArray): File = File(context.cacheDir, name).apply {
        parentFile?.mkdirs()
        writeBytes(bytes)
    }

    private fun cbz(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().use { output ->
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        output.toByteArray()
    }

    private fun png(width: Int, height: Int, colorPercent: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val colorPixelCount = (width.toLong() * height * colorPercent.coerceIn(0, 100) / 100).toInt()
        val pixels = IntArray(width * height) { index ->
            if (index < colorPixelCount) 0xffff2020.toInt() else 0xff777777.toInt()
        }
        bitmap.setPixels(pixels, 0, width, 0, 0, width, height)
        return ByteArrayOutputStream().use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            bitmap.recycle()
            output.toByteArray()
        }
    }

}

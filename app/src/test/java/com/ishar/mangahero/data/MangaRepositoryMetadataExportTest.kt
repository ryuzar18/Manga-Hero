package com.ishar.mangahero.data

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class MangaRepositoryMetadataExportTest {
    private val context = RuntimeEnvironment.getApplication()
    private val preferences get() = context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE)
    private lateinit var repository: MangaRepository

    @Before
    fun setUp() {
        preferences.edit().clear().commit()
        repository = MangaRepository(context)
    }

    @Test
    fun reopeningRepositoryRetainsExistingProgressAndMetadataRecords() {
        preferences.edit()
            .putInt("progress:chapter-1.cbz", 17)
            .putLong("history:chapter-1.cbz", 123456L)
            .putString("category:title-alpha", "READING")
            .putString("series-color-override:title-alpha", "FULL_COLOR")
            .putString("manual-chapter:chapter-1.cbz", "Chapter 2.5")
            .putString("source-provider:chapter-1.cbz", "Provider A")
            .putString("import-folder-uri", "content://private/source")
            .commit()

        val restoredRepository = MangaRepository(context)
        assertEquals(17, preferences.getInt("progress:chapter-1.cbz", -1))
        assertEquals(123456L, preferences.getLong("history:chapter-1.cbz", -1L))
        assertEquals("READING", preferences.getString("category:title-alpha", null))
        assertEquals("FULL_COLOR", preferences.getString("series-color-override:title-alpha", null))
        assertEquals("Chapter 2.5", preferences.getString("manual-chapter:chapter-1.cbz", null))
        assertEquals("Provider A", preferences.getString("source-provider:chapter-1.cbz", null))
        assertEquals("content://private/source", preferences.getString("import-folder-uri", null))
        assertTrue(restoredRepository.listBooks().isEmpty())
    }
    @Test
    fun localTitleRenameMigratesTitleScopedMetadataAndNeverTouchesSourceArchive() {
        val source = java.io.File(context.cacheDir, "protected-original.cbz")
        source.writeBytes(byteArrayOf(1, 2, 3, 4))
        val original = source.readBytes()
        preferences.edit()
            .putString("category:title:alpha", "Manhwa")
            .putString("series-color-override:title:alpha", "FullColor")
            .putString("title-progress-file:title:alpha", "alpha-1.cbz")
            .putInt("title-progress-page:title:alpha", 9)
            .putString("source-manga-folder:alpha-1.cbz", "Alpha")
            .commit()
        val book = MangaBook(
            file = java.io.File(context.filesDir, "alpha-1.cbz"), title = "Alpha", chapter = "Chapter 1",
            pageEntries = listOf("page.png"), lastPageIndex = 9, sourceProvider = "Provider A",
            sourceMangaFolder = "Alpha", sourceFolderUri = "content://local/source"
        )
        val series = MangaSeries("Alpha", listOf(book), providerName = "Provider A", mangaFolderName = "Alpha", sourceFolderUri = "content://local/source", allChapters = listOf(book))

        assertTrue(repository.renameSeries(series, "Beta Alpha"))

        assertEquals("Alpha", preferences.getString("source-manga-folder:alpha-1.cbz", null))
        assertEquals("Beta Alpha", preferences.getString("display-title-override:alpha-1.cbz", null))
        assertEquals("Manhwa", preferences.getString("category:title:beta alpha", null))
        assertEquals("FullColor", preferences.getString("series-color-override:title:beta alpha", null))
        assertEquals("alpha-1.cbz", preferences.getString("title-progress-file:title:beta alpha", null))
        assertEquals(9, preferences.getInt("title-progress-page:title:beta alpha", -1))
        assertTrue(source.exists())
        assertTrue(original.contentEquals(source.readBytes()))
    }

    @Test
    fun manualChapterCorrectionStoresOnlyAnOverride() {
        val source = java.io.File(context.cacheDir, "chapter-original.cbz")
        source.writeBytes(byteArrayOf(5, 6, 7))
        val original = source.readBytes()
        val book = MangaBook(file = java.io.File(context.filesDir, "chapter-1.cbz"), title = "Alpha", chapter = "Chapter 1", pageEntries = listOf("page.png"), lastPageIndex = 0)

        val updated = repository.setManualChapterLabel(book, "Chapter 2.5")

        assertEquals("Chapter 2.5", updated.chapter)
        assertEquals("Chapter 2.5", preferences.getString("manual-chapter:chapter-1.cbz", null))
        assertTrue(source.exists())
        assertTrue(original.contentEquals(source.readBytes()))
    }

}

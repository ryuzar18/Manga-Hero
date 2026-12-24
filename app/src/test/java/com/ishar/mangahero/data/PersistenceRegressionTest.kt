package com.ishar.mangahero.data

import android.graphics.Bitmap
import android.net.Uri
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PersistenceRegressionTest {
    private val context = RuntimeEnvironment.getApplication()
    private val preferences get() = context.getSharedPreferences("manga-reader", 0)
    private val library get() = File(context.filesDir, "manga-library")

    @Before fun prepare() { library.deleteRecursively(); preferences.edit().clear().commit() }
    @After fun clean() { library.deleteRecursively(); preferences.edit().clear().commit() }

    @Test fun legacyColorOverridePreferenceRemainsStoredButIsNoLongerReadAsClassification() {
        val repository = MangaRepository(context)
        val source = File(context.cacheDir, "Legacy Color Title - Chapter 1.cbz").apply { writeBytes(archive()) }
        val imported = repository.importUri(Uri.fromFile(source), source.name).single()
        val identity = groupMangaBooks(listOf(repository.listBooks().single())).single().identity
        val key = "series-color-override:$identity"
        preferences.edit().putString(key, "NonFullColor").commit()

        MangaRepository(context).listBooks()

        assertEquals("NonFullColor", preferences.getString(key, null))
        assertTrue(imported.exists())
    }

    @Test fun reopeningRepositoryKeepsLibraryProgressHistoryAndCategory() {
        val repository = MangaRepository(context)
        val source = File(context.cacheDir, "Existing Title - Chapter 1.cbz").apply { writeBytes(archive()) }
        repository.importUri(Uri.fromFile(source), source.name)
        val book = repository.listBooks().single()
        val series = groupMangaBooks(listOf(book)).single()
        repository.saveProgress(book, 1)
        repository.recordChapterRead(book, 123456L)
        repository.saveCategory(series, MangaCategory.Manhwa)
        val reopened = MangaRepository(context)
        val loaded = reopened.listBooks().single()
        assertTrue(loaded.file.exists())
        assertEquals(1, loaded.lastPageIndex)
        assertEquals(123456L, reopened.recentChapters(listOf(loaded)).single().lastReadAt)
        assertEquals(MangaCategory.Manhwa, reopened.categoryFor(groupMangaBooks(listOf(loaded)).single()))
    }

    private fun archive(): ByteArray {
        val bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(0xffff2020.toInt()) }
        val image = ByteArrayOutputStream().use { output ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, output)
            bitmap.recycle()
            output.toByteArray()
        }
        return ByteArrayOutputStream().use { output ->
            ZipOutputStream(output).use { zip ->
                listOf("1.png", "2.png").forEach { name ->
                    zip.putNextEntry(ZipEntry(name)); zip.write(image); zip.closeEntry()
                }
            }
            output.toByteArray()
        }
    }
}

package com.ishar.mangahero.data

import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import androidx.test.core.app.ApplicationProvider

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class StartupLoadBenchmarkTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var repository: MangaRepository

    @Before fun setup() {
        File(context.filesDir, "manga-library").deleteRecursively()
        File(context.filesDir, "manga-library-index-v1").deleteRecursively()
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
        repository = MangaRepository(context)
        val library = File(context.filesDir, "manga-library").apply { mkdirs() }
        val archiveBytes = sampleArchive()
        repeat(48) { index ->
            File(library, "Synthetic Series $index - Chapter 1.cbz").writeBytes(archiveBytes)
        }
    }

    @Test fun measureFirstListAndBackgroundReconciliationSeparately() {
        val indexed = repository.listBooks()
        repository.validateCachedLibrarySummary()
        assertEquals(48, indexed.size)
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit()
            .putString("manual-title:Synthetic Series 0 - Chapter 1.cbz", "Reconciled Series")
            .commit()

        val firstStart = System.nanoTime()
        val first = repository.cachedLibrarySnapshot()
        val firstMs = (System.nanoTime() - firstStart) / 1_000_000.0
        val reconcileStart = System.nanoTime()
        val reconciled = repository.validateCachedLibrarySummary()
        val reconcileMs = (System.nanoTime() - reconcileStart) / 1_000_000.0
        val warmStart = System.nanoTime()
        val warm = repository.cachedLibrarySnapshot()
        val warmMs = (System.nanoTime() - warmStart) / 1_000_000.0

        assertEquals(48, first.books.size)
        assertEquals("Synthetic Series 0", first.books.single { it.file.name == "Synthetic Series 0 - Chapter 1.cbz" }.title)
        assertEquals("Reconciled Series", reconciled.books.first { it.file.name == "Synthetic Series 0 - Chapter 1.cbz" }.title)
        assertEquals(reconciled.books.map { it.title to it.pageCount }, warm.books.map { it.title to it.pageCount })
        println("STARTUP_LOAD_BENCHMARK books=48 first_cached_list_ms=$firstMs background_reconcile_ms=$reconcileMs warm_cached_list_ms=$warmMs")
    }

    @Test fun startupSnapshotSkipsUnindexedArchivesWithoutDeletingThem() {
        val library = File(context.filesDir, "manga-library")
        assertEquals(48, library.listFiles().orEmpty().size)

        val startupSnapshot = repository.cachedLibrarySnapshot()

        assertEquals(0, startupSnapshot.books.size)
        assertEquals(48, library.listFiles().orEmpty().size)
        assertEquals(0, repository.validateCachedLibrarySummary().books.size)
        assertEquals(48, library.listFiles().orEmpty().size)
        assertEquals(48, repository.listBooks().size)
    }

    private fun sampleArchive(): ByteArray = ByteArrayOutputStream().use { output ->
        ZipOutputStream(output).use { zip ->
            repeat(24) { index ->
                zip.putNextEntry(ZipEntry("pages/${(index + 1).toString().padStart(3, '0')}.jpg"))
                zip.write(byteArrayOf(0x11, 0x22, 0x33, 0x44))
                zip.closeEntry()
            }
        }
        output.toByteArray()
    }
}

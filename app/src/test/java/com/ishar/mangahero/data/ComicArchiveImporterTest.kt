package com.ishar.mangahero.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ComicArchiveImporterTest {
    @Test
    fun importsZipThatContainsNestedCbz() {
        val innerCbz = zipOf("pages/10.jpg" to byteArrayOf(10), "pages/2.jpg" to byteArrayOf(2))
        val outerZip = zipOf("Chapter 1.cbz" to innerCbz)
        val folder = createTempDir(prefix = "manga-import-")
        try {
            val imported = ComicArchiveImporter.import(ByteArrayInputStream(outerZip), "Testingfile.zip", folder)
            assertEquals("Testingfile - Chapter 1.cbz", imported.name)
            assertEquals(listOf("pages/2.jpg", "pages/10.jpg"), ComicArchiveImporter.pageEntries(imported.readBytes()))
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun importsEveryNestedCbzAsASeparateChapter() {
        val firstChapter = zipOf("1.jpg" to byteArrayOf(1))
        val secondChapter = zipOf("1.jpg" to byteArrayOf(2), "2.jpg" to byteArrayOf(3))
        val outerZip = zipOf("Chapter 1.cbz" to firstChapter, "Chapter 2.cbz" to secondChapter)
        val folder = createTempDir(prefix = "manga-import-")
        try {
            val imported = ComicArchiveImporter.importAll(ByteArrayInputStream(outerZip), "Series.zip", folder)
            assertEquals(listOf("Series - Chapter 1.cbz", "Series - Chapter 2.cbz"), imported.map { it.name })
            assertEquals(listOf("Series", "Series"), imported.map { parseMangaFilenameChapter(it.nameWithoutExtension)?.first })
            assertEquals(listOf("1.jpg"), ComicArchiveImporter.pageEntries(imported[0].readBytes()))
            assertEquals(listOf("1.jpg", "2.jpg"), ComicArchiveImporter.pageEntries(imported[1].readBytes()))
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun importsDirectCbzAndAddsAUniqueLocalFilename() {
        val archive = zipOf("004.jpg" to byteArrayOf(4), "001.jpg" to byteArrayOf(1))
        val folder = createTempDir(prefix = "manga-import-")
        try {
            val first = ComicArchiveImporter.import(ByteArrayInputStream(archive), "My Manga.cbz", folder)
            val second = ComicArchiveImporter.import(ByteArrayInputStream(archive), "My Manga.cbz", folder)
            assertEquals("My Manga.cbz", first.name)
            assertEquals("My Manga (2).cbz", second.name)
            assertEquals(listOf("001.jpg", "004.jpg"), ComicArchiveImporter.pageEntries(second.readBytes()))
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun rejectsZipWithoutMangaImages() {
        val folder = createTempDir(prefix = "manga-import-")
        try {
            val error = runCatching {
                ComicArchiveImporter.import(ByteArrayInputStream(zipOf("readme.txt" to byteArrayOf(1))), "empty.zip", folder)
            }.exceptionOrNull()
            assertTrue(error is IllegalArgumentException)
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun everyPortraitPageIsSplit_squareAndLandscapeAreNot() {
        assertTrue(MangaReflowLayout.isTallPortrait(width = 800, height = 1200))
        // Ratio 1.125: under the pre-1.8.3 gate of 1.2 this page stayed whole
        // and rendered too small to read in the landscape reader.
        assertTrue(MangaReflowLayout.isTallPortrait(width = 800, height = 900))
        assertTrue(!MangaReflowLayout.isTallPortrait(width = 800, height = 800))
        assertTrue(!MangaReflowLayout.isTallPortrait(width = 1200, height = 800))
    }

    @Test
    fun bandCountAdaptsToPageAndLandscapeViewport() {
        assertEquals(1, MangaReflowLayout.bandCount(width = 1600, height = 900, targetAspectRatio = 2.0f))
        assertEquals(2, MangaReflowLayout.bandCount(width = 800, height = 2500, targetAspectRatio = 1.3f))
        assertEquals(3, MangaReflowLayout.bandCount(width = 800, height = 2500, targetAspectRatio = 2.0f))
        // Unclamped best fit would be 4; the legacy single-composite planner is
        // clamped to MAX_BANDS = 3 since 1.8.0 (this expectation predated the clamp).
        assertEquals(3, MangaReflowLayout.bandCount(width = 800, height = 6400, targetAspectRatio = 2.0f))
    }

    @Test
    fun horizontalBandsCoverEveryRowOnceAndAreNearlyEqual() {
        val bands = MangaReflowLayout.bands(height = 1601, count = 4)
        assertEquals(4, bands.size)
        assertEquals(0, bands[0].top)
        bands.zipWithNext().forEach { (first, next) -> assertEquals(first.bottom, next.top) }
        assertEquals(1601, bands.last().bottom)
        val heights = bands.map { it.bottom - it.top }
        assertTrue(heights.max() - heights.min() <= 1)
    }

    @Test
    fun rejectsMixedLoosePagesAndNestedChaptersWithoutLeavingLibraryCopies() {
        val inner = zipOf("1.jpg" to byteArrayOf(1))
        val archive = zipOf("cover.jpg" to byteArrayOf(2), "chapter.cbz" to inner)
        val folder = java.nio.file.Files.createTempDirectory("manga-mixed-").toFile()
        try {
            assertTrue(runCatching {
                ComicArchiveImporter.importAll(ByteArrayInputStream(archive), "mixed.cbz", folder)
            }.exceptionOrNull() is IllegalArgumentException)
            assertTrue(folder.listFiles().orEmpty().isEmpty())
        } finally { folder.deleteRecursively() }
    }

    @Test
    fun rejectsPartiallyInvalidNestedCollectionWithoutCommittingValidChapter() {
        val inner = zipOf("1.jpg" to byteArrayOf(1))
        val archive = zipOf("good.cbz" to inner, "bad.cbz" to byteArrayOf(1, 2, 3))
        val folder = java.nio.file.Files.createTempDirectory("manga-partial-").toFile()
        try {
            assertTrue(runCatching {
                ComicArchiveImporter.importAll(ByteArrayInputStream(archive), "partial.zip", folder)
            }.exceptionOrNull() is IllegalArgumentException)
            assertTrue(folder.listFiles().orEmpty().isEmpty())
        } finally { folder.deleteRecursively() }
    }

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip ->
            entries.forEach { (name, bytes) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(bytes)
                zip.closeEntry()
            }
        }
        return output.toByteArray()
    }
}

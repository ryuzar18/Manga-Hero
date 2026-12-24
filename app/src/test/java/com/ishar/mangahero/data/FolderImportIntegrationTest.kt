package com.ishar.mangahero.data

import android.content.ContentProvider
import android.content.ContentValues
import android.os.Bundle
import android.content.pm.ProviderInfo
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileNotFoundException
import java.security.MessageDigest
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
import org.robolectric.shadows.ShadowContentResolver

/** Exercises SAF tree scans, not just direct file imports. No device/cloud provider is needed. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FolderImportIntegrationTest {
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var repository: MangaRepository
    private lateinit var source: File
    private val tree: Uri get() = DocumentsContract.buildTreeDocumentUri(TestDocumentsProvider.AUTHORITY, "root")

    @Before fun setUp() {
        File(context.filesDir, "manga-library").deleteRecursively()
        context.getSharedPreferences("manga-reader", 0).edit().clear().commit()
        TestDocumentsProvider.root = File(context.cacheDir, "saf-source").apply { deleteRecursively(); mkdirs() }
        TestDocumentsProvider.denyDeletion = false
        TestDocumentsProvider.openFileCalls = 0
        TestDocumentsProvider.renameSupported = false
        TestDocumentsProvider.renameCalls = 0
        TestDocumentsProvider.renameFailureOnCall = null
        TestDocumentsProvider.failingOpenFileCalls = emptySet()
        TestDocumentsProvider.directoryMimeType = DocumentsContract.Document.MIME_TYPE_DIR
        TestDocumentsProvider.onBeforeDelete = null
        val provider = TestDocumentsProvider()
        provider.attachInfo(context, ProviderInfo().apply {
            authority = TestDocumentsProvider.AUTHORITY
            exported = true
            grantUriPermissions = true
        })
        ShadowContentResolver.registerProviderInternal(TestDocumentsProvider.AUTHORITY, provider)
        source = File(TestDocumentsProvider.root, "Provider/Title/chapter.cbz")
        writeSource()
        repository = MangaRepository(context)
    }

    @After fun tearDown() {
        TestDocumentsProvider.root.deleteRecursively()
        File(context.filesDir, "manga-library").deleteRecursively()
        context.getSharedPreferences("manga-reader", 0).edit().clear().commit()
        TestDocumentsProvider.onBeforeDelete = null
    }

    @Test fun progressReportsScanThenImportAndAnEmptyFolderHasNoArchiveReads() {
        val events = mutableListOf<FolderImportProgress>()
        val result = repository.importNewFromFolder(tree) { events += it }
        assertEquals(1, result.importedFiles.size)
        assertTrue(events.any { it.phase == "scanning-directory" && it.scannedDirectories > 0 })
        assertTrue(events.any { it.phase == "found-cbz" && it.discoveredFiles == 1 })
        val start = events.first { it.phase == "import-started" }
        assertEquals(0, start.completedFiles)
        assertEquals(1, start.totalFiles)
        assertEquals(source.name, start.currentName)
        val completed = events.last { it.phase == "import-completed" }
        assertEquals(1, completed.completedFiles)
        assertEquals(1, completed.totalFiles)
        val opened = TestDocumentsProvider.openFileCalls
        events.clear()
        assertTrue(repository.importNewFromFolder(tree) { events += it }.importedFiles.isEmpty())
        assertTrue(events.any { it.phase == "scanning-directory" })
        assertFalse(events.any { it.phase.startsWith("import") })
        assertEquals(opened, TestDocumentsProvider.openFileCalls)
    }

    @Test fun successfulFolderImportDeletesSourceAfterDurableLibraryCopy() {
        var metadataWasCommittedBeforeDelete = false
        TestDocumentsProvider.onBeforeDelete = {
            val imported = MangaRepository(context).listBooks().singleOrNull()
            metadataWasCommittedBeforeDelete = imported?.file?.exists() == true &&
                imported.pageCount > 0 &&
                context.getSharedPreferences("manga-reader", 0)
                    .getString("source-provider:${imported.file.name}", null) == "Provider"
        }
        try {
            val result = repository.importNewFromFolder(tree)
            assertEquals(1, result.importedFiles.size)
            assertEquals(0, result.failedFiles)
            assertTrue(result.importedFiles.single().exists())
            assertTrue(metadataWasCommittedBeforeDelete)
            assertFalse(source.exists())
            assertTrue(source.parentFile!!.isDirectory)
            val book = repository.listBooks().single()
            assertEquals("Provider", book.sourceProvider)
            assertEquals("Title", book.sourceMangaFolder)
            assertTrue(repository.importNewFromFolder(tree).importedFiles.isEmpty())
            repository.deleteSeriesAndUpdateSummary(groupMangaBooks(listOf(book)).single())
            assertFalse(source.exists())
            assertTrue(source.parentFile!!.parentFile!!.isDirectory)
        } finally {
            TestDocumentsProvider.onBeforeDelete = null
        }
    }

    @Test fun mixedSuccessAndFailureCleanEachSourceAccordingToOutcome() {
        TestDocumentsProvider.renameSupported = true
        val failed = File(source.parentFile, "broken.cbz").apply { writeText("not a CBZ") }

        val result = repository.importNewFromFolder(tree)

        assertEquals(1, result.importedFiles.size)
        assertEquals(1, result.failedFiles)
        assertEquals(
            "failure=${result.importFailures.single()} renameCalls=${TestDocumentsProvider.renameCalls} files=${source.parentFile!!.listFiles().orEmpty().map { it.name }}",
            3, result.importFailures.single().attempt
        )
        assertTrue(result.importFailures.single().sourceDeleted)
        assertNull(result.importFailures.single().deletionError)
        assertFalse(source.exists())
        assertTrue(result.importedFiles.single().exists())
        assertTrue(repository.listBooks().single().file.exists())
        // Only the failed source is deleted; the successful Library import is preserved.
        assertFalse(failed.exists())
        assertEquals(0, TestDocumentsProvider.root.walkTopDown()
            .filter { it.isFile && it.name.startsWith("retry-") && it.extension.equals("cbz", true) }
            .count())
        assertEquals(0, TestDocumentsProvider.renameCalls)
    }

    @Test fun retriesReadTheSameSourceImmediatelyWithoutRenamingIt() {
        val original = File(source.parentFile, "Original Series - Chapter 7.cbz")
        source.delete()
        original.writeBytes(cbzBytes())
        TestDocumentsProvider.failingOpenFileCalls = setOf(1, 2)
        TestDocumentsProvider.renameSupported = true

        val result = repository.importNewFromFolder(tree)

        assertEquals(
            "failures=${result.importFailures} renameCalls=${TestDocumentsProvider.renameCalls} files=${source.parentFile!!.listFiles().orEmpty().map { it.name }}",
            1, result.importedFiles.size
        )
        assertEquals(0, result.failedFiles)
        assertEquals(3, TestDocumentsProvider.openFileCalls)
        assertEquals(0, TestDocumentsProvider.renameCalls)
        assertFalse(original.exists())
        assertFalse(original.parentFile!!.listFiles().orEmpty().any { it.name.startsWith("retry-") && it.extension == "cbz" })
        assertTrue(result.importedFiles.single().exists())
        val book = repository.listBooks().single()
        assertEquals("Original Series", book.title)
        assertEquals("Chapter 7", book.chapter)
    }

    @Test fun oneScanAttemptsThreeTimesThenDeletesOnlyTheFailedCbz() {
        source.writeText("invalid archive")
        val unrelated = File(source.parentFile, "keep.txt").apply { writeText("keep") }

        val result = repository.importNewFromFolder(tree)

        assertEquals(3, TestDocumentsProvider.openFileCalls)
        assertEquals(3, result.importFailures.single().attempt)
        assertTrue(result.importFailures.single().sourceDeleted)
        assertNull(result.importFailures.single().deletionError)
        assertFalse(source.exists())
        assertTrue(unrelated.exists())
        assertTrue(source.parentFile!!.isDirectory)
        assertTrue(context.getSharedPreferences("manga-reader", 0).all.keys.none { it.startsWith("import-failure:") })
        assertTrue(context.getSharedPreferences("manga-reader", 0).all.keys.none { it.startsWith("folder-imported:") })
    }

    @Test fun deletionDenialIsReportedAndTheNextFreshScanStartsAtAttemptOneAgain() {
        source.writeText("invalid archive")
        TestDocumentsProvider.denyDeletion = true
        val first = repository.importNewFromFolder(tree)
        val failure = first.importFailures.single()
        assertEquals(3, failure.attempt)
        assertFalse(failure.sourceDeleted)
        assertTrue(failure.deletionError.orEmpty().contains("could not delete", ignoreCase = true))
        assertTrue(source.exists())
        assertEquals(3, TestDocumentsProvider.openFileCalls)

        TestDocumentsProvider.openFileCalls = 0
        repository = MangaRepository(context)
        val second = repository.importNewFromFolder(tree, forceContentScan = true).importFailures.single()
        assertEquals(3, second.attempt)
        assertFalse(second.sourceDeleted)
        assertEquals(3, TestDocumentsProvider.openFileCalls)
        assertTrue(source.exists())
        assertTrue(context.getSharedPreferences("manga-reader", 0).all.keys.none { it.startsWith("import-failure:") })
    }

    @Test fun retriesDoNotDependOnProviderRenameSupport() {
        source.writeText("invalid archive")

        val failure = repository.importNewFromFolder(tree).importFailures.single()

        assertEquals(3, failure.attempt)
        assertTrue(failure.sourceDeleted)
        assertFalse(source.exists())
        assertEquals("chapter.cbz", source.name)
        assertEquals(0, TestDocumentsProvider.renameCalls)
    }

    @Test fun importedCategoryMetadataIsUsedAndExplicitAssignmentAndProgressSurvive() {
        source.writeBytes(chapterCbzBytes(1, genre = "Manhwa"))
        assertEquals(1, repository.importNewFromFolder(tree).importedFiles.size)
        var series = groupMangaBooks(repository.listBooks()).single()
        assertEquals(MangaCategory.Manhwa, repository.categoryFor(series))
        val firstBook = series.allChapters.single()
        repository.saveCategory(series, MangaCategory.Doujin)
        repository.saveTitleProgress(firstBook, pageIndex = 0, sliceIndex = 0)

        val second = File(source.parentFile, "Chapter 2.cbz").apply {
            writeBytes(chapterCbzBytes(2, genre = "Manga"))
        }
        assertEquals(1, repository.importNewFromFolder(tree).importedFiles.size)

        series = groupMangaBooks(repository.listBooks()).single()
        assertEquals(MangaCategory.Doujin, repository.categoryFor(series))
        assertEquals(0, repository.titleProgress(series)?.pageIndex)
        assertFalse(second.exists())
    }

    @Test fun existingUncategorizedTitleDefaultsToMangaWithoutChangingProgressOrCbzBytes() {
        val local = File(context.filesDir, "manga-library/Unclassified.cbz").apply {
            parentFile!!.mkdirs()
            writeBytes(cbzBytes())
        }
        val originalBytes = local.readBytes()
        var series = groupMangaBooks(repository.listBooks()).single { it.title == "Unclassified" }
        assertEquals(MangaCategory.Manga, repository.categoryFor(series))
        repository.saveTitleProgress(series.allChapters.single(), pageIndex = 0, sliceIndex = 0)

        repository = MangaRepository(context)
        series = groupMangaBooks(repository.listBooks()).single { it.title == "Unclassified" }

        assertEquals(MangaCategory.Manga, repository.categoryFor(series))
        assertEquals(0, repository.titleProgress(series)?.pageIndex)
        assertArrayEquals(originalBytes, local.readBytes())
        repository.saveCategory(series, MangaCategory.Pornhwa)
        assertEquals(MangaCategory.Pornhwa, repository.categoryFor(series))
        assertTrue(local.exists())
    }

    @Test fun retainedSuccessfulSourceIsReadAgainAndDedupedOnlyFromLibraryChapters() {
        TestDocumentsProvider.denyDeletion = true
        val first = repository.importNewFromFolder(tree)
        assertEquals(1, first.importedFiles.size)
        assertEquals(0, first.failedFiles)
        assertFalse(first.pendingSourceCleanup.isEmpty())
        assertTrue(source.exists())
        TestDocumentsProvider.openFileCalls = 0
        val second = repository.importNewFromFolder(tree)
        assertTrue(second.importedFiles.isEmpty())
        assertEquals(1, TestDocumentsProvider.openFileCalls)
        assertEquals(1, repository.listBooks().size)
        repository.deleteSeriesAndUpdateSummary(groupMangaBooks(repository.listBooks()).single())
        assertTrue(source.exists())
        assertEquals(1, repository.importNewFromFolder(tree).importedFiles.size)
        assertEquals(1, repository.listBooks().size)
    }

    @Test fun changedRetainedSourceAtSameUriImportsNewChapterIntoExistingTitleOnlyOnce() {
        TestDocumentsProvider.denyDeletion = true
        source.writeBytes(chapterCbzBytes(1))
        val stableUri = sourceUri()
        assertEquals(1, repository.importNewFromFolder(tree).importedFiles.size)
        assertTrue(source.exists())

        val originalModified = source.lastModified()
        source.writeBytes(chapterCbzBytes(2))
        assertTrue(source.setLastModified(originalModified + 60_000L))
        assertEquals(stableUri, sourceUri())

        val second = repository.importNewFromFolder(tree)

        assertEquals(1, second.importedFiles.size)
        assertEquals(0, second.failedFiles)
        assertTrue(source.exists())
        val series = groupMangaBooks(repository.listBooks()).single()
        assertEquals("Title", series.title)
        assertEquals(2, series.chapterCount)
        assertEquals(setOf("Chapter 1", "Chapter 2"), series.chapters.map { it.chapter }.toSet())

        val opensAfterChangedImport = TestDocumentsProvider.openFileCalls
        assertTrue(repository.importNewFromFolder(tree).importedFiles.isEmpty())
        assertEquals(opensAfterChangedImport + 1, TestDocumentsProvider.openFileCalls)
        assertEquals(2, repository.listBooks().size)
    }

    @Test fun manualAndDailyRefreshReadRetainedSourceEvenWithSameUriNameAndMetadata() {
        TestDocumentsProvider.denyDeletion = true
        source.writeBytes(chapterCbzBytes(1))
        val stableUri = sourceUri()
        assertEquals(1, repository.importNewFromFolder(tree).importedFiles.size)
        assertTrue(source.exists())
        context.getSharedPreferences("manga-reader", 0).edit()
            .putBoolean(importedMarkerKey(stableUri), true).commit()

        TestDocumentsProvider.openFileCalls = 0
        assertTrue(repository.importNewFromFolder(tree, forceContentScan = false).importedFiles.isEmpty())
        assertEquals("The daily scan reads an unchanged retained source before Library dedupe.", 1, TestDocumentsProvider.openFileCalls)
        assertFalse(context.getSharedPreferences("manga-reader", 0).contains(importedMarkerKey(stableUri)))

        val originalSize = source.length()
        val originalModified = source.lastModified()
        source.writeBytes(chapterCbzBytes(2))
        assertEquals(originalSize, source.length())
        assertTrue(source.setLastModified(originalModified))
        assertEquals(stableUri, sourceUri())

        TestDocumentsProvider.openFileCalls = 0
        val updated = repository.importNewFromFolder(tree, forceContentScan = true)

        assertEquals(1, updated.importedFiles.size)
        assertEquals(0, updated.failedFiles)
        assertTrue(source.exists())
        val series = groupMangaBooks(repository.listBooks()).single()
        assertEquals("Title", series.title)
        assertEquals(2, series.chapterCount)
        assertEquals(setOf("Chapter 1", "Chapter 2"), series.chapters.map { it.chapter }.toSet())

        val opensAfterUpdate = TestDocumentsProvider.openFileCalls
        assertEquals("The changed CBZ is read once for durable import; name, size and mtime do not control scanning.", 1, opensAfterUpdate)
        assertTrue(repository.importNewFromFolder(tree, forceContentScan = false).importedFiles.isEmpty())
        assertEquals("A daily scan also reads the retained source before deduping it.", opensAfterUpdate + 1, TestDocumentsProvider.openFileCalls)
        assertEquals(2, repository.listBooks().size)
    }

    @Test fun retainedDuplicateSkipsPagePayloadValidationWhileNewChapterIsImported() {
        TestDocumentsProvider.denyDeletion = true
        source.writeBytes(chapterCbzBytes(1))
        assertEquals(1, repository.importNewFromFolder(tree).importedFiles.size)
        source.writeBytes(chapterCbzWithCorruptPagePayload(1))
        File(source.parentFile, "chapter-2.cbz").writeBytes(chapterCbzBytes(2))

        val progress = mutableListOf<FolderImportProgress>()
        TestDocumentsProvider.openFileCalls = 0
        val result = repository.importNewFromFolder(tree) { progress += it }

        assertEquals(0, result.failedFiles)
        assertEquals(1, result.importedFiles.size)
        assertTrue(progress.any { it.phase == "import-duplicate-skipped" && it.sourceUri == sourceUri() })
        assertEquals(2, TestDocumentsProvider.openFileCalls)
        val series = groupMangaBooks(repository.listBooks()).single()
        assertEquals(setOf("Chapter 1", "Chapter 2"), series.chapters.map { it.chapter }.toSet())
        assertTrue(source.exists())
    }

    @Test fun legacyBooleanAndStringMarkersNeverSkipFreshReadsAndAreCleared() {
        TestDocumentsProvider.denyDeletion = true
        val markerKey = importedMarkerKey(sourceUri())
        val preferences = context.getSharedPreferences("manga-reader", 0)

        preferences.edit().putBoolean(markerKey, true).commit()
        TestDocumentsProvider.openFileCalls = 0
        assertEquals(1, repository.importNewFromFolder(tree).importedFiles.size)
        assertEquals(1, TestDocumentsProvider.openFileCalls)
        assertFalse(preferences.contains(markerKey))

        preferences.edit().putString(markerKey, "true").commit()
        TestDocumentsProvider.openFileCalls = 0
        assertTrue(repository.importNewFromFolder(tree).importedFiles.isEmpty())
        assertEquals(1, TestDocumentsProvider.openFileCalls)
        assertFalse(preferences.contains(markerKey))
        assertTrue(source.exists())
    }

    @Test fun deeplyNestedNewFolderAndCbzAreDetectedAfterFirstImport() {
        assertEquals(1, repository.importNewFromFolder(tree).importedFiles.size)
        val nested = File(TestDocumentsProvider.root, "Provider/Title/Volumes/2026/Extra.cbz")
        nested.parentFile!!.mkdirs()
        nested.writeBytes(cbzBytes())

        val second = repository.importNewFromFolder(tree)

        assertEquals(1, second.importedFiles.size)
        assertEquals(2, repository.listBooks().size)
        assertFalse(nested.exists())
    }

    @Test fun nestedCbzDiscoveryAcceptsSafDirectoryMimeVariations() {
        TestDocumentsProvider.directoryMimeType = "application/x-directory"
        val first = repository.importNewFromFolder(tree)
        assertEquals(1, first.importedFiles.size)
        assertFalse(source.exists())

        val nested = File(TestDocumentsProvider.root, "Provider/Title/Volumes/2026/Mime.cbz")
        nested.parentFile!!.mkdirs()
        nested.writeBytes(chapterCbzBytes(2))
        TestDocumentsProvider.directoryMimeType = "inode/directory"

        val second = repository.importNewFromFolder(tree)

        assertEquals(1, second.importedFiles.size)
        assertEquals(2, repository.listBooks().size)
        assertFalse(nested.exists())
    }

    @Test fun externallyRemovedSourceDoesNotDeleteAlreadyImportedLibrary() {
        TestDocumentsProvider.denyDeletion = true
        assertEquals(1, repository.importNewFromFolder(tree).importedFiles.size)
        val imported = repository.listBooks().single().file
        assertTrue(imported.exists())

        assertTrue(source.delete())
        assertTrue(repository.importNewFromFolder(tree).importedFiles.isEmpty())
        assertTrue(imported.exists())
        assertEquals(1, repository.listBooks().size)
    }

    @Test fun aNewCbzAtAConsumedUriCanImportOnTheNextExplicitScan() {
        assertEquals(1, repository.importNewFromFolder(tree).importedFiles.size)
        assertFalse(source.exists())
        source.writeBytes(chapterCbzBytes(2))
        assertEquals(1, repository.importNewFromFolder(tree).importedFiles.size)
        assertEquals(2, repository.listBooks().size)
        assertFalse(source.exists())
    }

    @Test fun failedScanCounterDoesNotPersistAcrossRepositoryRecreation() {
        source.writeBytes(byteArrayOf(0x43, 0x42, 0x5a, 0x00))
        TestDocumentsProvider.denyDeletion = true
        val first = repository.importNewFromFolder(tree)
        assertEquals(3, first.importFailures.single().attempt)
        assertFalse(first.importFailures.single().sourceDeleted)
        assertTrue(source.exists())
        assertEquals(3, TestDocumentsProvider.openFileCalls)

        TestDocumentsProvider.openFileCalls = 0
        repository = MangaRepository(context)
        val freshScan = repository.importNewFromFolder(tree, forceContentScan = true)
        assertEquals(3, freshScan.importFailures.single().attempt)
        assertFalse(freshScan.importFailures.single().sourceDeleted)
        assertEquals(3, TestDocumentsProvider.openFileCalls)
        assertTrue(source.exists())
    }

    @Test fun thirdFailedImportDeletesOnlyTheSourceAndLeavesContainingFolders() {
        source.writeBytes(byteArrayOf(0x43, 0x42, 0x5a, 0x00))
        val third = repository.importNewFromFolder(tree)
        assertEquals(3, third.importFailures.single().attempt)
        assertTrue(third.importFailures.single().sourceDeleted)
        assertFalse(source.exists())
        assertTrue(File(TestDocumentsProvider.root, "Provider/Title").isDirectory)
    }

    @Test fun newSourceAtReusedUriImportsAfterTheFailedSourceWasDeleted() {
        source.writeText("invalid archive")
        val failed = repository.importNewFromFolder(tree)
        assertEquals(3, failed.importFailures.single().attempt)
        assertFalse(source.exists())
        assertTrue(repository.importNewFromFolder(tree).importFailures.isEmpty())
        source.writeBytes(cbzBytes())
        val retried = repository.importNewFromFolder(tree, forceContentScan = true)
        assertEquals(1, retried.importedFiles.size)
        assertTrue(retried.importFailures.isEmpty())
    }

    @Test fun folderScanRetriesAreIndependentOfDirectImportCounters() {
        source.writeText("invalid archive")
        TestDocumentsProvider.denyDeletion = true
        assertEquals(3, repository.importNewFromFolder(tree).importFailures.single().attempt)
        val direct = DocumentsContract.buildDocumentUri(TestDocumentsProvider.AUTHORITY, "root/Provider/Title/chapter.cbz")
        try { MangaRepository(context).importUri(direct, source.name); fail("invalid archive must fail") }
        catch (error: ImportFailureException) { assertEquals(1, error.failure.attempt) }
        val third = repository.importNewFromFolder(tree).importFailures.single()
        assertEquals(3, third.attempt)
        assertFalse(third.sourceDeleted)
        assertTrue(source.exists())
    }

    @Test fun directCbzImportDeletesOnlyTheFailedSourceAfterItsThirdAttempt() {
        source.writeText("invalid archive")

        repeat(3) { index ->
            try {
                repository.importUri(sourceUri(), source.name)
                fail("invalid archive must fail")
            } catch (error: ImportFailureException) {
                assertEquals(index + 1, error.failure.attempt)
                assertEquals(index == 2, error.failure.sourceDeleted)
            }
        }

        assertFalse(source.exists())
        assertTrue(source.parentFile!!.isDirectory)
    }

    @Test fun misleadingCallerNameCannotDeleteAnUnrelatedNonCbzFile() {
        val ordinary = File(context.cacheDir, "do-not-delete.txt").apply { writeText("not a CBZ") }
        try {
            repeat(3) { attempt ->
                try { repository.importUri(Uri.fromFile(ordinary), "misleading.cbz"); fail("invalid archive must fail") }
                catch (error: ImportFailureException) {
                    assertEquals(attempt + 1, error.failure.attempt)
                    assertFalse(error.failure.sourceDeleted)
                    if (attempt == 2) assertTrue(error.failure.deletionError.orEmpty().contains("not a CBZ", ignoreCase = true))
                }
            }
            assertTrue(ordinary.exists())
        } finally { ordinary.delete() }
    }

    @Test fun historicalCleanupWarningsAreNotRepeatedOnLaterNoNewChecks() {
        TestDocumentsProvider.denyDeletion = true
        repository.importUri(sourceUri(), source.name)
        assertEquals(1, repository.pendingSourceCleanupWarnings().size)
        assertTrue(repository.importNewFromFolder(tree).pendingSourceCleanup.isEmpty())
        assertEquals(1, repository.pendingSourceCleanupWarnings().size)
    }

    @Test fun interruptedChecksDoNotCountAsFailedImportsOrDeleteSources() {
        Thread.currentThread().interrupt()
        try {
            repository.importNewFromFolder(tree)
            fail("check should honor interruption")
        } catch (_: kotlinx.coroutines.CancellationException) {
            assertTrue(source.exists())
        } finally { Thread.interrupted() }
        source.writeText("invalid archive")
        assertEquals(3, repository.importNewFromFolder(tree).importFailures.single().attempt)
    }

    private fun cbzBytes(genre: String? = null): ByteArray = ByteArrayOutputStream().use { bytes ->
        ZipOutputStream(bytes).use { zip ->
            if (genre != null) {
                zip.putNextEntry(ZipEntry("ComicInfo.xml"))
                zip.write("<ComicInfo><Genre>$genre</Genre></ComicInfo>".toByteArray())
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("page.png"))
            zip.write(byteArrayOf(1, 2, 3, 4))
            zip.closeEntry()
        }
        bytes.toByteArray()
    }

    private fun chapterCbzBytes(number: Int, genre: String? = null): ByteArray = ByteArrayOutputStream().use { bytes ->
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("ComicInfo.xml"))
            zip.write("<ComicInfo><Series>Title</Series><Number>$number</Number><Title>Chapter $number</Title>${genre?.let { "<Genre>$it</Genre>" }.orEmpty()}</ComicInfo>".toByteArray())
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("page.png"))
            zip.write(byteArrayOf(1, 2, 3, 4))
            zip.closeEntry()
        }
        bytes.toByteArray()
    }

    private fun chapterCbzWithCorruptPagePayload(number: Int): ByteArray = ByteArrayOutputStream().use { bytes ->
        val page = byteArrayOf(1, 2, 3, 4)
        val crc = java.util.zip.CRC32().apply { update(page) }.value
        ZipOutputStream(bytes).use { zip ->
            zip.putNextEntry(ZipEntry("page.png").apply {
                method = ZipEntry.STORED
                size = page.size.toLong()
                compressedSize = page.size.toLong()
                this.crc = crc
            })
            zip.write(page)
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("ComicInfo.xml"))
            zip.write("<ComicInfo><Series>Title</Series><Number>$number</Number><Title>Chapter $number</Title></ComicInfo>".toByteArray())
            zip.closeEntry()
        }
        val result = bytes.toByteArray()
        fun littleEndianShort(offset: Int): Int =
            (result[offset].toInt() and 0xff) or ((result[offset + 1].toInt() and 0xff) shl 8)
        val pageDataOffset = 30 + littleEndianShort(26) + littleEndianShort(28)
        result[pageDataOffset] = (result[pageDataOffset].toInt() xor 0x01).toByte()
        result
    }

    private fun writeSource(genre: String? = null) {
        source.parentFile!!.mkdirs()
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            if (genre != null) {
                zip.putNextEntry(ZipEntry("ComicInfo.xml"))
                zip.write("<ComicInfo><Genre>$genre</Genre></ComicInfo>".toByteArray())
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("page.png"))
            // Archive import tests validate copying/metadata, not image decoding.
            zip.write(byteArrayOf(1, 2, 3, 4))
            zip.closeEntry()
        }
        source.writeBytes(bytes.toByteArray())
    }

    private fun sourceUri(): Uri = DocumentsContract.buildDocumentUriUsingTree(
        tree,
        "root/Provider/Title/chapter.cbz"
    )

    private fun importedMarkerKey(uri: Uri): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(uri.toString().toByteArray(Charsets.UTF_8))
            .joinToString("") { byte -> "%02x".format(byte) }
        return "folder-imported:$digest"
    }
}

class TestDocumentsProvider : ContentProvider() {
    companion object {
        const val AUTHORITY = "com.ishar.mangahero.test.documents"
        lateinit var root: File
        var denyDeletion = false
        var openFileCalls = 0
        var openFileDelayMillis = 0L
        var renameSupported = false
        var renameCalls = 0
        var renameFailureOnCall: Int? = null
        var failingOpenFileCalls: Set<Int> = emptySet()
        var directoryMimeType = DocumentsContract.Document.MIME_TYPE_DIR
        var onBeforeDelete: (() -> Unit)? = null
        val columns = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_FLAGS,
            DocumentsContract.Document.COLUMN_SIZE,
            DocumentsContract.Document.COLUMN_LAST_MODIFIED
        )
    }
    override fun onCreate() = true
    private fun file(id: String): File = if (id == "root") root else File(root, id.removePrefix("root/"))
    private fun id(file: File) = if (file == root) "root" else "root/" + file.relativeTo(root).invariantSeparatorsPath
    private fun row(cursor: MatrixCursor, file: File) {
        val values = mapOf<String, Any?>(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID to id(file),
            DocumentsContract.Document.COLUMN_DISPLAY_NAME to file.name,
            DocumentsContract.Document.COLUMN_MIME_TYPE to if (file.isDirectory) directoryMimeType
                else if (file.extension.equals("cbz", ignoreCase = true)) "application/vnd.comicbook+zip"
                else "application/octet-stream",
            DocumentsContract.Document.COLUMN_FLAGS to (DocumentsContract.Document.FLAG_SUPPORTS_DELETE or
                if (renameSupported) DocumentsContract.Document.FLAG_SUPPORTS_RENAME else 0),
            DocumentsContract.Document.COLUMN_SIZE to file.length(),
            DocumentsContract.Document.COLUMN_LAST_MODIFIED to file.lastModified()
        )
        cursor.addRow(cursor.columnNames.map { values[it] })
    }
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor =
        MatrixCursor(projection ?: columns).also { cursor ->
            val document = file(DocumentsContract.getDocumentId(uri))
            if (uri.lastPathSegment == "children") {
                document.listFiles().orEmpty().sortedBy { it.name }.forEach { row(cursor, it) }
            } else if (document.exists()) row(cursor, document)
        }
    override fun getType(uri: Uri): String = if (file(DocumentsContract.getDocumentId(uri)).isDirectory)
        directoryMimeType else if (file(DocumentsContract.getDocumentId(uri)).extension.equals("cbz", ignoreCase = true))
        "application/vnd.comicbook+zip" else "application/octet-stream"
    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        openFileCalls++
        if (openFileCalls in failingOpenFileCalls) throw FileNotFoundException("Test provider could not open this CBZ.")
        if (openFileDelayMillis > 0L) Thread.sleep(openFileDelayMillis)
        return ParcelFileDescriptor.open(file(DocumentsContract.getDocumentId(uri)), ParcelFileDescriptor.MODE_READ_ONLY)
    }
    override fun call(method: String, arg: String?, extras: Bundle?): Bundle {
        if (method == "android:renameDocument") {
            if (!renameSupported) throw UnsupportedOperationException("Provider does not support document renames.")
            renameCalls++
            if (renameFailureOnCall == renameCalls) throw IllegalStateException("Test provider rename failed.")
            val current = file(extras?.getParcelable<Uri>("uri")?.let { DocumentsContract.getDocumentId(it) }
                ?: arg ?: error("Missing source document ID"))
            val newName = extras?.getString(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                ?: error("Missing requested display name")
            val renamed = File(current.parentFile, newName)
            if (!current.renameTo(renamed)) throw IllegalStateException("Could not rename source in test provider.")
            return Bundle().apply {
                putParcelable("uri", DocumentsContract.buildDocumentUri(AUTHORITY, id(renamed)))
            }
        }
        if (method == "android:deleteDocument") {
            if (denyDeletion) throw SecurityException("Provider refused deletion")
            @Suppress("DEPRECATION")
            val uri = extras?.getParcelable<Uri>("uri") ?: error("Missing document URI")
            onBeforeDelete?.invoke()
            if (!file(DocumentsContract.getDocumentId(uri)).delete()) throw IllegalStateException("Could not delete document")
            return Bundle().apply { putBoolean("result", true) }
        }
        return Bundle()
    }
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

package com.ishar.mangahero.ui

import android.content.ContentProvider
import android.content.Context
import android.content.pm.ProviderInfo
import android.net.Uri
import android.provider.DocumentsContract
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.ishar.mangahero.MainActivity
import com.ishar.mangahero.data.MangaRepository
import com.ishar.mangahero.data.TestDocumentsProvider
import java.io.File
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver
import org.robolectric.Shadows.shadowOf

/** UI coverage for the saved-folder contract: startup stays idle; scanning is explicit. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MangaHeroImportMonitoringIntegrationTest {
    private val activityRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(SavedFolderUiFixtureRule(
            denySourceDeletion = {
                false
            }
        ))
        .around(activityRule)

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val repository: MangaRepository get() = MangaRepository(context)
    private val tree: Uri
        get() = DocumentsContract.buildTreeDocumentUri(TestDocumentsProvider.AUTHORITY, "root")
    @Test
    fun firstOpenDoesNotScanSavedFolderWithoutManualRefresh() {
        waitFor {
            activityRule.onNodeWithContentDescription("Refresh Library").assertExists()
        }
        assertTrue(repository.listBooks().isEmpty())
        assertTrue(SavedFolderUiFixtureRule.source.exists())
        assertEquals(0, TestDocumentsProvider.openFileCalls)
    }

    @Test
    fun reopeningDoesNotScanSavedFolderAgain() {
        waitFor { activityRule.onNodeWithContentDescription("Refresh Library").assertExists() }
        val added = addSource("reopen-without-scan.cbz")
        TestDocumentsProvider.openFileCalls = 0
        activityRule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        activityRule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        activityRule.mainClock.advanceTimeBy(16_000)
        activityRule.waitForIdle()
        assertEquals(0, TestDocumentsProvider.openFileCalls)
        assertTrue(repository.listBooks().isEmpty())
        assertTrue(added.exists())
        assertTrue(SavedFolderUiFixtureRule.source.exists())
    }

    @Test
    fun providerNotificationIsIgnoredUntilAnExplicitRefresh() {
        waitFor { activityRule.onNodeWithContentDescription("Refresh Library").assertExists() }
        val added = addSource("provider-notification.cbz")
        val addedUri = DocumentsContract.buildDocumentUri(
            TestDocumentsProvider.AUTHORITY,
            "root/Provider/Title/${added.name}"
        )

        assertTrue(shadowOf(context.contentResolver).getContentObservers(
            Uri.parse("content://${TestDocumentsProvider.AUTHORITY}")
        ).isEmpty())
        activityRule.runOnIdle { context.contentResolver.notifyChange(addedUri, null) }
        activityRule.mainClock.advanceTimeBy(16_000)
        activityRule.waitForIdle()

        assertEquals(0, repository.listBooks().size)
        assertTrue(added.exists())
    }

    @Test
    fun homeRefreshAlwaysImportsNewlyAddedNestedCbz() {
        waitFor { activityRule.onNodeWithContentDescription("Refresh Library").assertExists() }
        val added = addSource("manual-nested.cbz")

        activityRule.onNodeWithContentDescription("Refresh Library").performClick()
        waitFor {
            assertEquals(2, repository.listBooks().size)
            assertFalse(added.exists())
            assertTrue(repository.listBooks().all { it.file.exists() })
        }
        waitFor { activityRule.onNodeWithContentDescription("Refresh Library").assertIsEnabled() }
    }

    @Test
    fun importUsesCbzMetadataAndDefaultsUncategorizedTitleWithoutPicker() {
        waitFor { activityRule.onNodeWithContentDescription("Refresh Library").assertExists() }
        val metadataSource = addSource("Metadata title", "chapter.cbz", genre = "Manhwa")
        val uncategorizedSource = addSource("Uncategorized title", "chapter.cbz")

        activityRule.onNodeWithContentDescription("Refresh Library").performClick()

        waitFor {
            assertEquals(3, repository.listBooks().size)
        }
        activityRule.onNodeWithText("Choose a category for Uncategorized title").assertDoesNotExist()
        val metadataSeries = com.ishar.mangahero.data.groupMangaBooks(repository.listBooks())
            .single { it.title == "Metadata title" }
        assertEquals(com.ishar.mangahero.data.MangaCategory.Manhwa, repository.categoryFor(metadataSeries))
        val fallbackSeries = com.ishar.mangahero.data.groupMangaBooks(repository.listBooks())
            .single { it.title == "Uncategorized title" }
        assertEquals(com.ishar.mangahero.data.MangaCategory.Manga, repository.categoryFor(fallbackSeries))
        assertFalse(metadataSource.exists())
        assertFalse(uncategorizedSource.exists())
        assertTrue(repository.listBooks().all { it.file.exists() })
    }

    @Test
    fun noNewRefreshCompletesQuietlyWithoutPersistentSpinnerOrSnackbar() {
        waitFor { activityRule.onNodeWithContentDescription("Refresh Library").assertExists() }

        activityRule.onNodeWithContentDescription("Refresh Library").performClick()
        waitFor { assertEquals(1, repository.listBooks().size) }
        activityRule.onNodeWithContentDescription("Refresh Library").assertIsEnabled()
        activityRule.onNodeWithContentDescription("Refresh Library").performClick()
        waitFor { activityRule.onNodeWithContentDescription("Refresh Library").assertIsEnabled() }
        assertEquals(1, repository.listBooks().size)
        activityRule.onNodeWithText("No new CBZ files found.").assertDoesNotExist()
        activityRule.onNodeWithText("Scanning all CBZs in the selected folder…").assertDoesNotExist()
    }

    @Test
    fun oneRefreshShowsThreeImmediateFailuresAndDeletesOnlyThatSource() {
        waitFor { activityRule.onNodeWithContentDescription("Refresh Library").assertExists() }
        SavedFolderUiFixtureRule.source.writeText("not a ZIP archive")
        activityRule.onNodeWithContentDescription("Refresh Library").performClick()
        waitFor { activityRule.onNodeWithText("CBZ import failed").assertExists() }
        activityRule.onNodeWithText("startup.cbz:", substring = true).assertExists()
        activityRule.onNodeWithText("attempt 3/3", substring = true).assertExists()
        activityRule.onNodeWithText("source CBZ was deleted", substring = true).assertExists()
        assertFalse(SavedFolderUiFixtureRule.source.exists())
        activityRule.onNodeWithText("OK").performClick()
        waitFor { activityRule.onNodeWithContentDescription("Refresh Library").assertIsEnabled() }

        // A fresh scan has no source to retry after the terminal failure was deleted.
        activityRule.onNodeWithContentDescription("Refresh Library").performClick()
        waitFor { activityRule.onNodeWithContentDescription("Refresh Library").assertIsEnabled() }
        activityRule.onNodeWithText("CBZ import failed").assertDoesNotExist()
        assertFalse(SavedFolderUiFixtureRule.source.exists())
        assertTrue(repository.listBooks().isEmpty())
        assertTrue(SavedFolderUiFixtureRule.source.parentFile!!.isDirectory)
    }

    @Test
    fun manualRefreshReadsEveryDeleteDeniedSourceAgainButDoesNotDuplicateLibraryChapters() {
        waitFor { activityRule.onNodeWithContentDescription("Refresh Library").assertExists() }
        TestDocumentsProvider.denyDeletion = true
        val retained = addSource("retained.cbz")
        activityRule.onNodeWithContentDescription("Refresh Library").performClick()
        waitFor {
            assertEquals(2, repository.listBooks().size)
            assertTrue(SavedFolderUiFixtureRule.source.exists())
            assertTrue(retained.exists())
            activityRule.onNodeWithContentDescription("Refresh Library").assertIsEnabled()
        }
        TestDocumentsProvider.openFileCalls = 0
        activityRule.onNodeWithContentDescription("Refresh Library").performClick()
        waitFor { activityRule.onNodeWithContentDescription("Refresh Library").assertIsEnabled() }
        assertEquals(2, TestDocumentsProvider.openFileCalls)
        assertEquals(2, repository.listBooks().size)
        assertTrue(SavedFolderUiFixtureRule.source.exists())
        assertTrue(retained.exists())
    }

    @Test
    fun manualRefreshKeepsHomeAccessibilityResponsiveDuringRepeatedImportProgress() {
        waitFor { activityRule.onNodeWithContentDescription("Refresh Library").assertExists() }
        TestDocumentsProvider.denyDeletion = true
        val seed = File(TestDocumentsProvider.root, "Provider/Stress/Stress - Chapter 1.cbz")
        SavedFolderUiFixtureRule.writeCbz(seed)

        activityRule.onNodeWithContentDescription("Refresh Library").performClick()
        waitFor {
            assertEquals(2, repository.listBooks().size)
            activityRule.onNodeWithContentDescription("Refresh Library").assertIsEnabled()
        }
        repeat(80) { index ->
            val duplicate = File(
                TestDocumentsProvider.root,
                "Provider-$index/Stress/Stress - Chapter 1.cbz"
            )
            SavedFolderUiFixtureRule.writeCbz(duplicate)
        }

        TestDocumentsProvider.openFileCalls = 0
        TestDocumentsProvider.openFileDelayMillis = 15L
        try {
            activityRule.onNodeWithContentDescription("Refresh Library").performClick()
            val probeDurationsMs = mutableListOf<Long>()
            val deadline = System.nanoTime() + java.util.concurrent.TimeUnit.SECONDS.toNanos(30)
            var refreshFinished = false
            while (!refreshFinished && System.nanoTime() < deadline) {
                val probeStarted = System.nanoTime()
                activityRule.onNodeWithText("Pick up where you left off or search your shelf.").assertExists()
                probeDurationsMs += (System.nanoTime() - probeStarted) / 1_000_000
                refreshFinished = runCatching {
                    activityRule.onNodeWithContentDescription("Refresh Library").assertIsEnabled()
                }.isSuccess
                if (!refreshFinished) Thread.sleep(16L)
            }

            assertTrue("Refresh should finish within 30 seconds", refreshFinished)
            assertEquals("The manual scan should freshly open all 82 source CBZs", 82, TestDocumentsProvider.openFileCalls)
            assertTrue("Accessibility should be probed repeatedly during the scan: $probeDurationsMs", probeDurationsMs.size >= 3)
            val slowestProbeMs = probeDurationsMs.maxOrNull() ?: Long.MAX_VALUE
            println("Manual Refresh UI liveness: sources=82 accessibility_probes=${probeDurationsMs.size} max_probe_ms=$slowestProbeMs")
            assertTrue("Home accessibility query must not stall for 1 second during Refresh: ${probeDurationsMs}ms", slowestProbeMs < 1_000)
            assertEquals(2, repository.listBooks().size)
        } finally {
            TestDocumentsProvider.openFileDelayMillis = 0L
        }
    }

    private fun addSource(name: String): File = addSource("Title", name)

    private fun addSource(title: String, name: String, genre: String? = null): File = File(
        TestDocumentsProvider.root,
        "Provider/$title/$name"
    ).also { SavedFolderUiFixtureRule.writeCbz(it, genre) }

    private fun waitFor(timeoutMillis: Long = 5_000, assertion: () -> Unit) {
        activityRule.waitUntil(timeoutMillis) { runCatching { assertion() }.isSuccess }
    }
}

private class SavedFolderUiFixtureRule(
    private val denySourceDeletion: () -> Boolean = { false }
) : ExternalResource() {
    private val context: Context = ApplicationProvider.getApplicationContext()

    override fun before() {
        File(context.filesDir, "manga-library").deleteRecursively()
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
        TestDocumentsProvider.root = File(context.cacheDir, "ui-saf-source").apply {
            deleteRecursively()
            mkdirs()
        }
        TestDocumentsProvider.denyDeletion = denySourceDeletion()
        TestDocumentsProvider.openFileCalls = 0
        TestDocumentsProvider.directoryMimeType = DocumentsContract.Document.MIME_TYPE_DIR
        val provider: ContentProvider = TestDocumentsProvider()
        provider.attachInfo(context, ProviderInfo().apply {
            authority = TestDocumentsProvider.AUTHORITY
            exported = true
            grantUriPermissions = true
        })
        ShadowContentResolver.registerProviderInternal(TestDocumentsProvider.AUTHORITY, provider)
        source = File(TestDocumentsProvider.root, "Provider/Title/startup.cbz")
        writeCbz(source, genre = "Manga")
        MangaRepository(context).setImportFolder(
            DocumentsContract.buildTreeDocumentUri(TestDocumentsProvider.AUTHORITY, "root")
        )
    }

    override fun after() {
        TestDocumentsProvider.root.deleteRecursively()
        File(context.filesDir, "manga-library").deleteRecursively()
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
    }

    companion object {
        lateinit var source: File

        fun writeCbz(file: File, genre: String? = null) {
            file.parentFile?.mkdirs()
            ZipOutputStream(file.outputStream()).use { zip ->
                if (genre != null) {
                    zip.putNextEntry(ZipEntry("ComicInfo.xml"))
                    zip.write("<ComicInfo><Genre>$genre</Genre></ComicInfo>".toByteArray())
                    zip.closeEntry()
                }
                zip.putNextEntry(ZipEntry("page.png"))
                zip.write(ONE_PIXEL_PNG)
                zip.closeEntry()
            }
        }

        private val ONE_PIXEL_PNG: ByteArray = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
        )
    }
}

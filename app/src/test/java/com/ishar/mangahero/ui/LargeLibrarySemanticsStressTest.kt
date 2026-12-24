package com.ishar.mangahero.ui

import android.content.Context
import androidx.activity.compose.setContent
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import com.ishar.mangahero.MainActivity
import com.ishar.mangahero.data.LibraryDeleteCheckpoint
import com.ishar.mangahero.data.LibrarySummaryWork
import com.ishar.mangahero.data.MangaCategory
import com.ishar.mangahero.data.MangaRepository
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.Properties
import java.util.concurrent.CountDownLatch
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargeLibrarySemanticsStressTest {
    private val activityRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(LargeSemanticsLibraryFixtureRule(titleCount = 1_000))
        .around(activityRule)

    @Test
    fun categorySemanticsStayBoundedWhileScrollingAThousandTitles() {
        activityRule.waitUntil(30_000) {
            runCatching { activityRule.onNodeWithContentDescription("Refresh Library").assertExists() }.isSuccess
        }
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.waitUntil(30_000) {
            runCatching { activityRule.onNodeWithContentDescription("Open Manga titles").assertExists() }.isSuccess
        }
        activityRule.onNodeWithContentDescription("Open Manga titles").performClick()
        activityRule.onNodeWithText("1000 titles").assertExists()

        val initialActionCount = activityRule.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes().size
        assertTrue("Only visible/actionable cards should be present: actions=$initialActionCount", initialActionCount < 150)

        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Semantics 0999"))
        activityRule.onNodeWithText("Semantics 0999").assertExists()
        val targetBounds = activityRule.onNodeWithText("Semantics 0999").getUnclippedBoundsInRoot()
        assertTrue(
            "Visible title bounds should be finite and non-empty: $targetBounds",
            targetBounds.right > targetBounds.left && targetBounds.bottom > targetBounds.top
        )

        val scrolledActionCount = activityRule.onAllNodes(hasClickAction(), useUnmergedTree = true).fetchSemanticsNodes().size
        assertTrue("Visible action count should stay bounded after scrolling: actions=$scrolledActionCount", scrolledActionCount < 150)
        println(
            "Large Library Compose semantics: titles=1000 initial_action_nodes=$initialActionCount " +
                "scrolled_action_nodes=$scrolledActionCount target_bounds=$targetBounds"
        )
    }

    @Test
    fun cachedLibraryIsVisibleBeforeSingleRecentHistoryScanCompletes() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = MangaRepository(context)
        val scanCount = AtomicInteger()
        val scanEntered = CountDownLatch(1)
        val releaseScan = CountDownLatch(1)
        repository.summaryWorkObserverForTesting = { work ->
            if (work == LibrarySummaryWork.FULL_READING_HISTORY_SCAN) {
                scanCount.incrementAndGet()
                scanEntered.countDown()
                releaseScan.await(10, TimeUnit.SECONDS)
            }
        }
        activityRule.activity.setContent {
            MangaHeroTheme {
                MangaHeroApp(repositoryForTesting = repository)
            }
        }

        try {
            activityRule.waitUntil(30_000) { scanEntered.count == 0L }
            activityRule.onNodeWithContentDescription("Refresh Library").assertExists()
            activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
            activityRule.waitUntil(30_000) {
                runCatching { activityRule.onNodeWithContentDescription("Open Manga titles").assertExists() }.isSuccess
            }
            activityRule.onNodeWithContentDescription("Open Manga titles").performClick()
            activityRule.waitUntil(30_000) {
                runCatching { activityRule.onNodeWithText("1000 titles").assertExists() }.isSuccess
            }
            activityRule.onNodeWithText("1000 titles").assertExists()
        } finally {
            releaseScan.countDown()
        }

        activityRule.onNodeWithContentDescription("Back to Library").performClick()
        activityRule.onNode(hasText("Home").and(hasClickAction())).performClick()
        activityRule.waitUntil(30_000) {
            runCatching { activityRule.onNodeWithText("Nothing read yet").assertExists() }.isSuccess
        }
        repository.summaryWorkObserverForTesting = null
        assertEquals("Startup should scan saved reading history once", 1, scanCount.get())
    }

    @Test
    fun removeKeepsVoiceAccessActionsResponsiveWhileLibraryIoIsBlocked() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = MangaRepository(context)
        val startupHistoryReads = CountDownLatch(1)
        repository.summaryWorkObserverForTesting = { work ->
            if (work == LibrarySummaryWork.FULL_READING_HISTORY_SCAN) startupHistoryReads.countDown()
        }
        activityRule.activity.setContent {
            MangaHeroTheme {
                MangaHeroApp(repositoryForTesting = repository)
            }
        }
        activityRule.waitUntil(30_000) {
            runCatching { activityRule.onNodeWithContentDescription("Refresh Library").assertExists() }.isSuccess
        }
        activityRule.waitUntil(30_000) { startupHistoryReads.count == 0L }
        repository.summaryWorkObserverForTesting = null
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.waitUntil(30_000) {
            runCatching { activityRule.onNodeWithContentDescription("Open Manga titles").assertExists() }.isSuccess
        }
        activityRule.onNodeWithContentDescription("Open Manga titles").performClick()
        activityRule.waitUntil(30_000) {
            runCatching {
                activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Semantics 0999"))
                activityRule.onNodeWithContentDescription("Open Semantics 0999").assertExists()
            }.isSuccess
        }
        activityRule.onNodeWithContentDescription("Open Semantics 0999").performClick()
        activityRule.onNodeWithContentDescription("More actions for Semantics 0999").performClick()
        activityRule.onNodeWithText("Remove from Library").performClick()
        activityRule.onNodeWithText("Remove permanently").assertExists()

        val deletionStarted = CountDownLatch(1)
        val releaseDeletion = CountDownLatch(1)
        val removeWork = CopyOnWriteArrayList<LibrarySummaryWork>()
        repository.deleteCheckpointForTesting = { checkpoint ->
            if (checkpoint == LibraryDeleteCheckpoint.BEFORE_LIBRARY_FILE_DELETION) {
                deletionStarted.countDown()
                releaseDeletion.await(8, TimeUnit.SECONDS)
            }
        }
        try {
            repository.summaryWorkObserverForTesting = { removeWork.add(it) }
            val clickStart = System.nanoTime()
            activityRule.onNodeWithText("Remove permanently").performClick()
            val clickElapsedMs = (System.nanoTime() - clickStart) / 1_000_000
            assertTrue("Remove click must not wait for blocked file IO: ${clickElapsedMs}ms", clickElapsedMs < 5_000)
            assertTrue("Remove should reach its IO checkpoint", deletionStarted.await(2, TimeUnit.SECONDS))

            val semanticsStart = System.nanoTime()
            activityRule.onNodeWithContentDescription("Back to Library").assertExists()
            activityRule.onNodeWithContentDescription("More actions for Semantics 0999").assertExists()
            val semanticsElapsedMs = (System.nanoTime() - semanticsStart) / 1_000_000
            assertTrue("Voice Access targets must remain queryable during Remove: ${semanticsElapsedMs}ms", semanticsElapsedMs < 5_000)
            println("Remove UI liveness: visible_titles=1000 click_ms=$clickElapsedMs accessibility_query_ms=$semanticsElapsedMs")
        } finally {
            releaseDeletion.countDown()
            repository.deleteCheckpointForTesting = null
        }

        activityRule.waitUntil(15_000) {
            runCatching { activityRule.onNodeWithText("999 titles").assertExists() }.isSuccess
        }
        repository.summaryWorkObserverForTesting = null
        assertTrue("Remove must not trigger whole-library work: $removeWork", removeWork.isEmpty())
        activityRule.onNodeWithContentDescription("Open Semantics 0999").assertDoesNotExist()
    }
}

private class LargeSemanticsLibraryFixtureRule(private val titleCount: Int) : ExternalResource() {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val libraryDirectory get() = File(context.filesDir, "manga-library")
    private val indexDirectory get() = File(context.filesDir, "manga-library-index-v1")
    private val summaryFile get() = File(context.filesDir, "manga-library-summary-v2.json")
    private val removalJournalDirectory get() = File(context.filesDir, "manga-library-summary-remove-journal-v1")

    override fun before() {
        libraryDirectory.deleteRecursively()
        indexDirectory.deleteRecursively()
        summaryFile.delete()
        File(summaryFile.path + ".bak").delete()
        removalJournalDirectory.deleteRecursively()
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("manga-home-ui", Context.MODE_PRIVATE).edit().clear().commit()
        libraryDirectory.mkdirs()
        indexDirectory.mkdirs()

        val baseTime = 1_700_000_000_000L
        val pageEntry = listOf("page.png")
        repeat(titleCount) { index ->
            val title = "Semantics ${index.toString().padStart(4, '0')}"
            val file = File(libraryDirectory, "Semantics-$index.cbz").apply {
                writeBytes(TINY_CBZ)
                setLastModified(baseTime + index)
            }
            val properties = Properties().apply {
                setProperty("version", "1")
                setProperty("path", file.canonicalPath)
                setProperty("size", file.length().toString())
                setProperty("modified", file.lastModified().toString())
                setProperty("page-count", "1")
                setProperty("page.0", pageEntry.single())
                setProperty("title", title)
                setProperty("chapter", "Chapter 1")
                setProperty("category", MangaCategory.Manga.name)
                setProperty("chapter-number", "1")
                setProperty("category-metadata-version", "1")
            }
            val indexName = sha256(file.canonicalPath) + ".properties"
            FileOutputStream(File(indexDirectory, indexName)).use { properties.store(it, null) }
        }
        MangaRepository(context).validateCachedLibrarySummary()
    }

    override fun after() {
        libraryDirectory.deleteRecursively()
        indexDirectory.deleteRecursively()
        summaryFile.delete()
        File(summaryFile.path + ".bak").delete()
        removalJournalDirectory.deleteRecursively()
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("manga-home-ui", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun sha256(value: String): String = MessageDigest.getInstance("SHA-256")
        .digest(value.toByteArray(StandardCharsets.UTF_8))
        .joinToString("") { byte -> "%02x".format(byte) }

    private companion object {
        val TINY_CBZ = ByteArrayOutputStream().use { bytes ->
            ZipOutputStream(bytes).use { zip ->
                zip.putNextEntry(ZipEntry("page.png"))
                zip.write(Base64Png.ONE_PIXEL)
                zip.closeEntry()
            }
            bytes.toByteArray()
        }
    }
}

private object Base64Png {
    val ONE_PIXEL: ByteArray = java.util.Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
    )
}

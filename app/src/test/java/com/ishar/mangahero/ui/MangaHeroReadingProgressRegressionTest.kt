package com.ishar.mangahero.ui

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.test.core.app.ApplicationProvider
import com.ishar.mangahero.MainActivity
import com.ishar.mangahero.data.LocalUserFeatures
import com.ishar.mangahero.data.MangaRepository
import com.ishar.mangahero.data.PixelRegionDecoderShadow
import com.ishar.mangahero.data.ReaderMode
import com.ishar.mangahero.data.ReaderSettings
import com.ishar.mangahero.data.groupMangaBooks
import java.io.File
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Full-app regressions for title-level progress and cross-chapter reader navigation. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [PixelRegionDecoderShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MangaHeroReadingProgressRegressionTest {
    private val activityRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(ReadingProgressLibraryFixtureRule(seedProgress = false))
        .around(activityRule)

    @Test
    fun unreadTitleHidesContinueReadingButKeepsEveryOrdinaryChapterRow() {
        openJourneyDetail()

        activityRule.onNodeWithText("Continue Reading", substring = true).assertDoesNotExist()
        activityRule.onNode(hasContentDescription("Continue reading", substring = true)).assertDoesNotExist()
        activityRule.onNodeWithText("Chapter 1").assertExists()
        activityRule.onNodeWithText("Chapter 2").assertExists()
        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Chapter 3"))
        activityRule.onNodeWithText("Chapter 3").assertExists()
        activityRule.onNodeWithText("Other Title").assertDoesNotExist()
    }

    @Test
    fun seededTitleProgressShowsContinueAndReopensTheExactSavedPage() {
        // Seed through a fresh repository instance, then let the full app read that persisted state.
        val repository = MangaRepository(ApplicationProvider.getApplicationContext())
        val chapterTwo = repository.listBooks().single { it.file.name == "Journey Chapter 2.cbz" }
        repository.saveTitleProgress(chapterTwo, pageIndex = 1, sliceIndex = 0)
        openJourneyDetail()

        activityRule.onNodeWithContentDescription("Continue reading Chapter 2").assertExists().performClick()
        awaitPage(2)
        activityRule.onNodeWithText("Chapter 2").assertExists()
        assertSavedProgress("Chapter 2", 1)
        pressBackFromReader()
        activityRule.onNodeWithContentDescription("Back to Library").assertExists()
        activityRule.onNodeWithContentDescription("Continue reading Chapter 2").assertExists()
    }

    @Test
    fun readingAndClosingCreatesProgressAndContinueRestoresTheSavedPage() {
        openJourneyDetail()
        activityRule.onNodeWithText("Chapter 1").performClick()
        awaitPage(1)
        activityRule.onNodeWithContentDescription("Next page").performClick()
        awaitPage(2)
        pressBackFromReader()
        activityRule.onNodeWithContentDescription("Continue reading Chapter 1").performClick()
        awaitPage(2)
        assertSavedProgress("Chapter 1", 1)
    }

    @Test
    fun horizontalAutoScrollCrossesChapterAndBackResumesSavedPage() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val features = LocalUserFeatures(context)
        features.setGlobalReaderMode(ReaderMode.HORIZONTAL)
        features.setReaderSettings("title:journey", ReaderSettings(autoScrollSpeedDpPerSecond = 240))
        openJourneyDetail()
        activityRule.onNodeWithText("Chapter 1").performClick()
        awaitPage(1)
        activityRule.mainClock.autoAdvance = false

        activityRule.onNodeWithContentDescription("Auto-scroll: Off").performClick()
        activityRule.waitUntil(10_000) {
            activityRule.mainClock.advanceTimeByFrame()
            pollComposeAssertion {
                activityRule.onNodeWithContentDescription("Horizontal page 1").assertExists()
            }
        }
        val pageBounds = activityRule.onNodeWithContentDescription("Horizontal page 1")
            .getUnclippedBoundsInRoot()
        val pageWidthDp = (pageBounds.right - pageBounds.left).value
        val speed = features.getReaderSettings("title:journey").autoScrollSpeedDpPerSecond
        val timeToNextChapterMillis = (pageWidthDp * 1_000f / speed).toLong() + 300
        activityRule.mainClock.advanceTimeBy(timeToNextChapterMillis)
        activityRule.waitUntil(10_000) {
            activityRule.mainClock.advanceTimeByFrame()
            pollComposeAssertion { activityRule.onNodeWithText("Chapter 2").assertExists() }
        }

        val repository = MangaRepository(context)
        val series = groupMangaBooks(repository.listBooks()).single { it.title == "Journey" }
        val saved = requireNotNull(repository.titleProgress(series))
        assertEquals("Chapter 2", saved.book.chapter)
        val chapterOne = repository.listBooks().single { it.file.name == "Journey Chapter 1.cbz" }
        assertEquals(1, repository.chapterReadingProgress(chapterOne)?.pageIndex)

        activityRule.onNodeWithContentDescription("Auto-scroll: On").performClick()
        activityRule.waitUntil(5_000) {
            activityRule.mainClock.advanceTimeByFrame()
            pollComposeAssertion { activityRule.onNodeWithContentDescription("Auto-scroll: Off").assertExists() }
        }
        pressBackFromReader()
        activityRule.waitUntil(5_000) {
            activityRule.mainClock.advanceTimeByFrame()
            pollComposeAssertion { activityRule.onNodeWithContentDescription("Back to Library").assertExists() }
        }
        activityRule.onNodeWithContentDescription("Continue reading Chapter 2").performClick()
        awaitPage(saved.pageIndex + 1)
        assertSavedProgress("Chapter 2", saved.pageIndex)
        activityRule.mainClock.autoAdvance = true
    }

    @Test
    fun boundarySwipesMoveBetweenNaturalChaptersWithoutWrappingAndKeepControlsHidden() {
        openJourneyDetail()
        activityRule.onNodeWithText("Chapter 1").performClick()
        awaitPage(1)

        // Avoid clock-driven auto-hide races: make the hidden state deterministic.
        activityRule.mainClock.autoAdvance = false
        activityRule.mainClock.advanceTimeBy(3_200)
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()

        // First-page right swipe has no previous chapter and must not wrap to chapter 3.
        activityRule.onNodeWithContentDescription("Page 1, 1 bands")
            .performTouchInput { swipeRight() }
        activityRule.mainClock.advanceTimeByFrame()
        activityRule.onNodeWithContentDescription("Page 1, 1 bands").assertExists()
        activityRule.onNodeWithText("Journey · Chapter 3").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()

        // Go to the second page and then past the final page of chapter 1.
        activityRule.onNodeWithContentDescription("Page 1, 1 bands")
            .performTouchInput { swipeLeft() }
        awaitPage(2)
        activityRule.onNodeWithContentDescription("Page 2, 1 bands")
            .performTouchInput { swipeLeft() }
        awaitPage(1)
        assertSavedProgress("Chapter 2", 0)
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()

        // Chapter 2 page 0 -> right swipe returns to chapter 1 page 1.
        activityRule.onNodeWithContentDescription("Page 1, 1 bands")
            .performTouchInput { swipeRight() }
        awaitPage(2)
        assertSavedProgress("Chapter 1", 1)
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()

        // Traverse the rest and confirm the final chapter never wraps into another title.
        listOf(1, 2, 1, 2).forEach { expectedPage ->
            activityRule.onNodeWithContentDescription("Page ${if (expectedPage == 1) 2 else 1}, 1 bands")
                .performTouchInput { swipeLeft() }
            awaitPage(expectedPage)
            activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()
        }
        assertSavedProgress("Chapter 3", 1)
        activityRule.onNodeWithContentDescription("Page 2, 1 bands").performTouchInput { swipeLeft() }
        activityRule.mainClock.advanceTimeByFrame()
        assertSavedProgress("Chapter 3", 1)
        activityRule.onNodeWithContentDescription("Page 2, 1 bands").assertExists()
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()
        activityRule.mainClock.autoAdvance = true
    }

    private fun assertSavedProgress(chapter: String, pageIndex: Int) {
        val repository = MangaRepository(ApplicationProvider.getApplicationContext())
        val series = groupMangaBooks(repository.listBooks()).single { it.title == "Journey" }
        val progress = repository.titleProgress(series)
        assertEquals(chapter, progress?.book?.chapter)
        assertEquals(pageIndex, progress?.pageIndex)
    }

    private fun pressBackFromReader() {
        activityRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
    }

    private fun openJourneyDetail() {
        activityRule.waitUntil(30_000) {
            pollComposeAssertion { activityRule.onNodeWithText("Nothing read yet").assertExists() } ||
                pollComposeAssertion { activityRule.onNodeWithText("PICK UP WHERE YOU LEFT OFF").assertExists() }
        }
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.waitUntil(10_000) {
            pollComposeAssertion { activityRule.onNodeWithContentDescription("Open Manga titles").assertExists() }
        }
        activityRule.onNodeWithContentDescription("Open Manga titles").performClick()
        activityRule.waitUntil(10_000) {
            pollComposeAssertion { activityRule.onNode(hasScrollAction()).assertExists() }
        }
        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Journey"))
        activityRule.onNodeWithText("Journey").performClick()
        activityRule.waitUntil(5_000) {
            pollComposeAssertion { activityRule.onNodeWithContentDescription("Back to Library").assertExists() }
        }
    }

    private fun awaitPage(page: Int) {
        val autoAdvance = activityRule.mainClock.autoAdvance
        activityRule.mainClock.autoAdvance = false
        try {
            activityRule.waitUntil(10_000) {
                activityRule.mainClock.advanceTimeByFrame()
                shadowOf(Looper.getMainLooper()).idle()
                pollComposeAssertion {
                    activityRule.onNodeWithContentDescription("Page $page, 1 bands").assertExists()
                }
            }
        } finally {
            activityRule.mainClock.autoAdvance = autoAdvance
        }
    }
}

private class ReadingProgressLibraryFixtureRule(private val seedProgress: Boolean) : ExternalResource() {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val libraryDirectory get() = File(context.filesDir, "manga-library")

    private fun clearLibraryState() {
        libraryDirectory.deleteRecursively()
        File(context.filesDir, "manga-library-index-v1").deleteRecursively()
        val summary = File(context.filesDir, "manga-library-summary-v2.json")
        summary.delete()
        File(summary.path + ".bak").delete()
        File(context.filesDir, "manga-library-summary-remove-journal-v1").deleteRecursively()
        File(context.filesDir, "manga-library-undo-v1").deleteRecursively()
        File(context.filesDir, "manga-recycle-bin-v1").deleteRecursively()
    }

    private fun clearUserPreferences() {
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(LocalUserFeatures.DEFAULT_PREFERENCES_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("manga-home-ui", Context.MODE_PRIVATE).edit().clear().commit()
    }

    override fun before() {
        clearLibraryState()
        clearUserPreferences()
        writeChapter("Journey Chapter 1.cbz")
        writeChapter("Journey Chapter 2.cbz")
        writeChapter("Journey Chapter 3.cbz")
        writeChapter("Other Title.cbz")
        val repository = MangaRepository(context)
        val books = repository.listBooks()
        if (seedProgress) {
            val chapterTwo = books.single { it.file.name == "Journey Chapter 2.cbz" }
            repository.saveTitleProgress(chapterTwo, pageIndex = 1, sliceIndex = 0)
        }
    }

    override fun after() {
        clearLibraryState()
        clearUserPreferences()
    }

    private fun writeChapter(name: String) {
        val file = File(libraryDirectory, name)
        file.parentFile?.mkdirs()
        ZipOutputStream(file.outputStream()).use { zip ->
            listOf("01-page.png", "02-page.png").forEach { entryName ->
                zip.putNextEntry(ZipEntry(entryName))
                zip.write(ONE_PIXEL_PNG)
                zip.closeEntry()
            }
        }
    }

    private companion object {
        val ONE_PIXEL_PNG: ByteArray = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
        )
    }
}

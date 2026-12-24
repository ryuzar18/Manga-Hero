package com.ishar.mangahero.ui

import android.content.Context
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.hardware.display.DisplayManager
import android.view.Display
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.LinearLayout
import androidx.activity.compose.setContent
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import com.ishar.mangahero.MainActivity
import com.ishar.mangahero.data.LocalUserFeatures
import com.ishar.mangahero.data.MangaBook
import com.ishar.mangahero.data.MangaRepository
import com.ishar.mangahero.data.HorizontalAutoMode
import com.ishar.mangahero.data.ReaderSettings
import com.ishar.mangahero.data.ReadingDirection
import com.ishar.mangahero.data.ReaderMode
import com.ishar.mangahero.data.VerticalMirrorMode
import com.ishar.mangahero.data.PageSlice
import com.ishar.mangahero.data.PixelRegionDecoderShadow
import com.ishar.mangahero.data.planReflowPage
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowDisplayManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [PixelRegionDecoderShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdaptiveReaderScreenTest {
    @get:Rule
    val activityRule = createAndroidComposeRule<MainActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var fixtureFile: File
    private lateinit var repository: MangaRepository
    private lateinit var book: MangaBook
    private var step by mutableIntStateOf(0)
    private var stepChanges by mutableStateOf<List<Int>>(emptyList())
    private var rotateCalls by mutableIntStateOf(0)
    private var chapterBoundaryDirections by mutableStateOf<List<Int>>(emptyList())

    @Before
    fun setUp() {
        context.getSharedPreferences("mirror_audio", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("music_library", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(LocalUserFeatures.DEFAULT_PREFERENCES_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        repository = MangaRepository(context)
        fixtureFile = File(context.cacheDir, "adaptive-reader-${System.nanoTime()}.cbz")
        writeArchive(fixtureFile, includeBrokenPage = false)
        book = bookFor(fixtureFile, broken = false)
    }

    @After
    fun tearDown() {
        fixtureFile.delete()
    }

    @Test
    fun readerHasNoMusicLibraryControlsAndSoundtrackIsOffByDefault() {
        setReaderContent()
        awaitNode("Page 1, 2 bands")
        assertTrue(!context.getSharedPreferences("mirror_audio", Context.MODE_PRIVATE).getBoolean("enabled", false))
        activityRule.onNodeWithContentDescription("Next Song").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Music Library settings").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Background music: Off").assertDoesNotExist()
    }

    @Test
    fun readerNavigationUsesOneBottomRowAndSettingsSitsAtTopRight() {
        setReaderContent()
        awaitNode("Page 1, 2 bands")
        activityRule.onNodeWithContentDescription("Reader control toolbar").assertExists()
        activityRule.onNodeWithContentDescription("Close reader").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Page slider").assertExists()
        activityRule.onNodeWithContentDescription("Page 1 of 2").assertExists()

        val tops = listOf(
            "Previous chapter",
            "Previous page",
            "Next page",
            "Next chapter"
        ).map { description ->
            activityRule.onNodeWithContentDescription(description).getUnclippedBoundsInRoot().top
        }
        assertTrue("Reader navigation controls should share one row: $tops", tops.maxOrNull()!! - tops.minOrNull()!! < 1.dp)

        val previousChapter = activityRule.onNodeWithContentDescription("Previous chapter").getUnclippedBoundsInRoot()
        val previousPage = activityRule.onNodeWithContentDescription("Previous page").getUnclippedBoundsInRoot()
        val slider = activityRule.onNodeWithContentDescription("Page slider").getUnclippedBoundsInRoot()
        val counter = activityRule.onNodeWithContentDescription("Page 1 of 2").getUnclippedBoundsInRoot()
        val nextPage = activityRule.onNodeWithContentDescription("Next page").getUnclippedBoundsInRoot()
        val nextChapter = activityRule.onNodeWithContentDescription("Next chapter").getUnclippedBoundsInRoot()
        assertTrue(previousChapter.right <= previousPage.left)
        assertTrue("Previous page should appear before the page slider", previousPage.left < slider.left)
        assertTrue(slider.left < counter.left)
        assertTrue(counter.right <= nextPage.left)
        assertTrue(nextPage.right <= nextChapter.left)

        val settings = activityRule.onNodeWithContentDescription("Reader settings for this title").getUnclippedBoundsInRoot()
        val autoAdvance = activityRule.onNodeWithContentDescription("Auto-scroll: Off").getUnclippedBoundsInRoot()
        val root = activityRule.onRoot().getUnclippedBoundsInRoot()
        assertTrue("Settings should be above the navigation row", settings.top < previousChapter.top)
        assertTrue("Auto-advance should precede Reader settings at the upper right", autoAdvance.left < settings.left)
        assertTrue("Settings should sit at the upper-right edge", root.right - settings.right < 50.dp)
    }

    @Test
    fun horizontalAutoScrollFollowsRtlDirectionAndCanBeTurnedOff() {
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(direction = ReadingDirection.RTL, autoScrollSpeedDpPerSecond = 240)
        )
        val nextChapter = book.copy(
            file = File(context.cacheDir, "unused-rtl-next-${System.nanoTime()}.cbz"),
            chapter = "Chapter 2",
            chapterNumber = "2"
        )
        setReaderContent(chapterOptions = listOf(book, nextChapter))
        awaitNode("Page 1, 2 bands")
        activityRule.mainClock.autoAdvance = false

        activityRule.onNodeWithContentDescription("Auto-scroll: Off").performClick()
        awaitNodeWithFrames("Horizontal reader content")
        awaitNodeWithFrames("Horizontal page 1")
        activityRule.mainClock.advanceTimeBy(2_000)
        activityRule.waitUntil(5_000) { activityRule.mainClock.advanceTimeByFrame(); step == 1 }
        activityRule.runOnIdle { assertEquals(1, step) }
        awaitNodeWithFrames("Page 2 of 2")
        activityRule.waitUntil(5_000) { chapterBoundaryDirections == listOf(1) }

        activityRule.onNodeWithContentDescription("Auto-scroll: On").performClick()
        awaitNodeWithFrames("Auto-scroll: Off")
        activityRule.mainClock.advanceTimeBy(1_000)
        activityRule.runOnIdle { assertEquals(1, step) }
        activityRule.mainClock.autoAdvance = true
    }

    @Test
    fun horizontalAutoScrollFollowsLtrDirection() {
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(direction = ReadingDirection.LTR, autoScrollSpeedDpPerSecond = 240)
        )
        setReaderContent()
        awaitNode("Page 1, 2 bands")
        activityRule.mainClock.autoAdvance = false

        activityRule.onNodeWithContentDescription("Auto-scroll: Off").performClick()
        awaitNodeWithFrames("Horizontal reader content")
        awaitNodeWithFrames("Horizontal page 1")
        activityRule.mainClock.advanceTimeBy(2_000)
        activityRule.waitUntil(5_000) { activityRule.mainClock.advanceTimeByFrame(); step == 1 }
        activityRule.runOnIdle { assertEquals(1, step) }
        activityRule.mainClock.autoAdvance = true
    }

    @Test
    fun horizontalQuickModeSelectorIsAbsentAndSharedPlayPauseUsesReaderSettings() {
        setReaderContent()
        awaitNode("Page 1, 2 bands")

        activityRule.onNodeWithContentDescription("Switch horizontal automation to Auto-swipe").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Switch horizontal automation to Auto-scroll").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Auto-scroll: Off").assertExists()

        activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
        activityRule.onNodeWithContentDescription("Horizontal method Auto-swipe").performClick()
        activityRule.onNodeWithText("Save").performClick()
        assertEquals(
            HorizontalAutoMode.AUTO_SWIPE,
            LocalUserFeatures(context).getReaderSettings("title:adaptive fixture").horizontalAutoMode
        )
        awaitNode("Auto-swipe: Off")
        activityRule.onNodeWithContentDescription("Auto-swipe: Off").performClick()
        awaitNode("Auto-swipe: On")
        activityRule.onNodeWithContentDescription("Auto-swipe: On").performClick()
        awaitNode("Auto-swipe: Off")

        activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
        activityRule.onNodeWithContentDescription("Horizontal method Auto-scroll").performClick()
        activityRule.onNodeWithText("Save").performClick()
        awaitNode("Auto-scroll: Off")
        assertEquals(
            HorizontalAutoMode.AUTO_SCROLL,
            LocalUserFeatures(context).getReaderSettings("title:adaptive fixture").horizontalAutoMode
        )
    }

    @Test
    fun readerSettingsChooseHorizontalMethodAndSaveAutoSwipeInterval() {
        setReaderContent()
        awaitNode("Page 1, 2 bands")

        activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
        activityRule.onNodeWithContentDescription("Horizontal method Auto-scroll").assertIsSelected()
        activityRule.onNodeWithText("Auto-swipe interval").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Horizontal method Auto-swipe").performClick()
        activityRule.onNodeWithContentDescription("Auto-swipe interval value: 5").assertExists()
        activityRule.onNodeWithContentDescription("Auto-swipe interval increase").performScrollTo().performClick()
        activityRule.onNodeWithContentDescription("Auto-swipe interval value: 6").assertExists()
        activityRule.onNodeWithText("Save").performClick()

        val saved = LocalUserFeatures(context).getReaderSettings("title:adaptive fixture")
        assertEquals(HorizontalAutoMode.AUTO_SWIPE, saved.horizontalAutoMode)
        assertEquals(6, saved.autoAdvanceIntervalSeconds)
        awaitNode("Auto-swipe: Off")
        activityRule.onNodeWithContentDescription("Reader settings for this title").assertExists()
    }

    @Test
    fun autoSwipeIntervalStepperHonorsOneSecondBounds() {
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(horizontalAutoMode = HorizontalAutoMode.AUTO_SWIPE, autoAdvanceIntervalSeconds = 29)
        )
        setReaderContent()
        awaitNode("Page 1, 2 bands")
        activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()

        activityRule.onNodeWithContentDescription("Auto-swipe interval value: 29").assertExists()
        activityRule.onNodeWithContentDescription("Auto-swipe interval increase").performScrollTo().performClick()
        activityRule.onNodeWithContentDescription("Auto-swipe interval value: 30").assertExists()
        activityRule.onNodeWithContentDescription("Auto-swipe interval increase").assertIsNotEnabled()
        repeat(29) {
            activityRule.onNodeWithContentDescription("Auto-swipe interval decrease").performScrollTo().performClick()
        }
        activityRule.onNodeWithContentDescription("Auto-swipe interval value: 1").assertExists()
        activityRule.onNodeWithContentDescription("Auto-swipe interval decrease").assertIsNotEnabled()
    }

    @Test
    fun horizontalAutoSwipeUsesSavedIntervalAndKeepsControlsVisibleWhileActive() {
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(horizontalAutoMode = HorizontalAutoMode.AUTO_SWIPE, autoAdvanceIntervalSeconds = 2)
        )
        val nextChapter = book.copy(
            file = File(context.cacheDir, "unused-interval-next-${System.nanoTime()}.cbz"),
            chapter = "Chapter 2",
            chapterNumber = "2"
        )
        setReaderContent(chapterOptions = listOf(book, nextChapter))
        awaitNode("Page 1, 2 bands")
        activityRule.mainClock.autoAdvance = false

        activityRule.onNodeWithContentDescription("Auto-swipe: Off").performClick()
        awaitNode("Auto-swipe: On")
        activityRule.mainClock.advanceTimeBy(1_000)
        activityRule.mainClock.advanceTimeByFrame()
        activityRule.runOnIdle { assertEquals("saved 2-second interval should not advance early", 0, step) }

        activityRule.mainClock.advanceTimeBy(1_100)
        activityRule.waitUntil(5_000) { activityRule.mainClock.advanceTimeByFrame(); step == 1 }
        awaitNode("Page 2 of 2")
        activityRule.mainClock.advanceTimeBy(1_200)
        activityRule.onNodeWithContentDescription("Auto-swipe: On").assertExists()
        activityRule.onNodeWithContentDescription("Reader control toolbar").assertExists()
        activityRule.mainClock.autoAdvance = true
    }

    @Test
    fun horizontalAutoSwipeFollowsRtlDirection() {
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(direction = ReadingDirection.RTL, horizontalAutoMode = HorizontalAutoMode.AUTO_SWIPE, autoAdvanceIntervalSeconds = 1)
        )
        setReaderContent()
        awaitNode("Page 1, 2 bands")
        activityRule.mainClock.autoAdvance = false

        activityRule.onNodeWithContentDescription("Auto-swipe: Off").performClick()
        activityRule.mainClock.advanceTimeBy(1_100)
        activityRule.waitUntil(5_000) { activityRule.mainClock.advanceTimeByFrame(); step == 1 }
        activityRule.runOnIdle { assertEquals(1, step) }
        activityRule.mainClock.autoAdvance = true
    }

    @Test
    fun horizontalAutoSwipeFollowsLtrDirection() {
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(direction = ReadingDirection.LTR, horizontalAutoMode = HorizontalAutoMode.AUTO_SWIPE, autoAdvanceIntervalSeconds = 1)
        )
        setReaderContent()
        awaitNode("Page 1, 2 bands")
        activityRule.mainClock.autoAdvance = false

        activityRule.onNodeWithContentDescription("Auto-swipe: Off").performClick()
        activityRule.mainClock.advanceTimeBy(1_100)
        activityRule.waitUntil(5_000) { activityRule.mainClock.advanceTimeByFrame(); step == 1 }
        activityRule.runOnIdle { assertEquals(1, step) }
        activityRule.mainClock.autoAdvance = true
    }

    @Test
    fun horizontalAutoSwipeUsesExistingNextChapterBoundary() {
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(horizontalAutoMode = HorizontalAutoMode.AUTO_SWIPE, autoAdvanceIntervalSeconds = 1)
        )
        val nextChapter = book.copy(
            file = File(context.cacheDir, "unused-boundary-next-${System.nanoTime()}.cbz"),
            chapter = "Chapter 2",
            chapterNumber = "2"
        )
        setReaderContent(chapterOptions = listOf(book, nextChapter))
        awaitNode("Page 1, 2 bands")
        activityRule.mainClock.autoAdvance = false

        activityRule.onNodeWithContentDescription("Auto-swipe: Off").performClick()
        activityRule.waitUntil(5_000) { activityRule.mainClock.advanceTimeByFrame(); step == 1 }
        awaitNodeWithFrames("Page 2 of 2")
        activityRule.mainClock.advanceTimeBy(1_100)
        activityRule.waitUntil(5_000) { activityRule.mainClock.advanceTimeByFrame(); chapterBoundaryDirections == listOf(1) }
        activityRule.runOnIdle { assertEquals(listOf(1), chapterBoundaryDirections) }
        activityRule.mainClock.autoAdvance = true
    }

    @Test
    fun horizontalAutoSwipeStopsAtFinalPageWhenThereIsNoNextChapter() {
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(horizontalAutoMode = HorizontalAutoMode.AUTO_SWIPE, autoAdvanceIntervalSeconds = 1)
        )
        setReaderContent()
        awaitNode("Page 1, 2 bands")
        activityRule.mainClock.autoAdvance = false

        activityRule.onNodeWithContentDescription("Auto-swipe: Off").performClick()
        activityRule.waitUntil(5_000) { activityRule.mainClock.advanceTimeByFrame(); step == 1 }
        awaitNodeWithFrames("Page 2, 2 bands")
        activityRule.mainClock.advanceTimeBy(1_100)
        awaitNodeWithFrames("Auto-swipe: Off")
        activityRule.runOnIdle { assertEquals(1, step) }
        activityRule.mainClock.autoAdvance = true
    }

    @Test
    fun switchingHorizontalModesStopsThePreviouslyActiveAutomation() {
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(autoScrollSpeedDpPerSecond = 200, autoAdvanceIntervalSeconds = 2)
        )
        setReaderContent()
        awaitNode("Page 1, 2 bands")
        activityRule.mainClock.autoAdvance = false

        activityRule.onNodeWithContentDescription("Auto-scroll: Off").performClick()
        awaitNodeWithFrames("Horizontal reader content")
        activityRule.mainClock.advanceTimeBy(300)
        activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
        awaitNodeWithFrames("Horizontal method Auto-swipe")
        activityRule.onNodeWithContentDescription("Horizontal method Auto-swipe").performClick()
        activityRule.onNodeWithText("Save").performClick()
        awaitNode("Auto-swipe: Off")
        activityRule.onNodeWithContentDescription("Auto-scroll: On").assertDoesNotExist()
        awaitNodeWithFrames("Page 1, 2 bands")
        val afterSwitch = activityRule.onNodeWithContentDescription("Page 1, 2 bands").getUnclippedBoundsInRoot()
        activityRule.mainClock.advanceTimeBy(600)
        val afterPause = activityRule.onNodeWithContentDescription("Page 1, 2 bands").getUnclippedBoundsInRoot()
        assertEquals("switching away from Auto-scroll should stop continuous movement", afterSwitch.left, afterPause.left)

        activityRule.onNodeWithContentDescription("Auto-swipe: Off").performClick()
        awaitNode("Auto-swipe: On")
        activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
        awaitNodeWithFrames("Horizontal method Auto-scroll")
        activityRule.onNodeWithContentDescription("Horizontal method Auto-scroll").performClick()
        activityRule.onNodeWithText("Save").performClick()
        awaitNode("Auto-scroll: Off")
        activityRule.mainClock.advanceTimeBy(2_100)
        activityRule.mainClock.advanceTimeByFrame()
        activityRule.runOnIdle { assertEquals("switching must cancel the pending swipe", 0, step) }
        activityRule.onNodeWithContentDescription("Auto-swipe: On").assertDoesNotExist()
        activityRule.mainClock.autoAdvance = true
    }

    @Test
    fun horizontalAutoScrollMovesWithinPhoneViewportAndHidesControlsUntilTapped() {
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(autoScrollSpeedDpPerSecond = 20)
        )
        setReaderContent()
        awaitNode("Page 1, 2 bands")
        activityRule.mainClock.autoAdvance = false

        activityRule.onNodeWithContentDescription("Auto-scroll: Off").performClick()
        awaitNodeWithFrames("Horizontal reader content")
        awaitNodeWithFrames("Horizontal page 1")
        val beforeScroll = activityRule.onNodeWithContentDescription("Horizontal page 1").getUnclippedBoundsInRoot()
        activityRule.mainClock.advanceTimeBy(1_000)
        val duringScroll = activityRule.onNodeWithContentDescription("Horizontal page 1").getUnclippedBoundsInRoot()
        assertTrue("The phone page should move before the dominant page changes: before=$beforeScroll after=$duringScroll", duringScroll.left < beforeScroll.left)

        activityRule.mainClock.advanceTimeBy(2_500)
        activityRule.onNodeWithContentDescription("Auto-scroll: On").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Horizontal reader content")
            .performTouchInput { down(center); up() }
        activityRule.mainClock.advanceTimeByFrame()
        activityRule.onNodeWithContentDescription("Auto-scroll: On").assertExists()
        activityRule.mainClock.autoAdvance = true
    }

    @Test
    fun horizontalAutoScrollKeepsMirroredDisplayFollowingPages() {
        val displayId = addPresentationDisplay("w1920dp-h1080dp-land")
        try {
            LocalUserFeatures(context).setReaderSettings(
                "title:adaptive fixture",
                ReaderSettings(autoScrollSpeedDpPerSecond = 240)
            )
            setReaderContent()
            awaitNode("Page 1, 2 bands")
            awaitPresentationRow(1)
            val firstPageOnTv = findHorizontalLinearLayout(currentPresentation().window!!.decorView)
                .imageAt(0).bitmap()
            activityRule.mainClock.autoAdvance = false

            activityRule.onNodeWithContentDescription("Auto-scroll: Off").performClick()
            awaitNodeWithFrames("Horizontal reader content")
            awaitNodeWithFrames("Horizontal page 1")
            activityRule.mainClock.advanceTimeBy(2_000)
            activityRule.waitUntil(5_000) { activityRule.mainClock.advanceTimeByFrame(); step == 1 }
            activityRule.runOnIdle { assertEquals(1, step) }
            awaitPresentationReplacement(listOf(firstPageOnTv))
        } finally {
            activityRule.mainClock.autoAdvance = true
            ShadowDisplayManager.removeDisplay(displayId)
        }
    }

    @Test
    fun horizontalAutoScrollMirrorsMidPageMovementAndKeepsControlsVisible() {
        writeReadableArchive(fixtureFile)
        book = bookFor(fixtureFile, broken = false)
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(autoScrollSpeedDpPerSecond = 20)
        )
        val displayId = addPresentationDisplay("w1920dp-h1080dp-land")
        try {
            setReaderContent()
            awaitNode("Page 1, 1 bands")
            activityRule.mainClock.autoAdvance = false
            activityRule.onNodeWithContentDescription("Auto-scroll: Off").performClick()
            awaitNodeWithFrames("Horizontal reader content")
            awaitNodeWithFrames("Horizontal page 1")
            val tvSegment = awaitHorizontalAutoScrollPresentation()
            val beforeScroll = renderView(tvSegment)

            activityRule.mainClock.advanceTimeBy(1_000)
            val duringScroll = renderView(findVerticalPresentationLayout(currentPresentation().window!!.decorView)!!)
            assertTrue(
                "The TV image should move within the same page before the page index changes",
                sampledPixelsDiffer(beforeScroll, duringScroll)
            )
            assertEquals(0, step)
            beforeScroll.recycle()
            duringScroll.recycle()

            activityRule.mainClock.advanceTimeBy(3_500)
            activityRule.onNodeWithContentDescription("Auto-scroll: On").assertExists()
            activityRule.onNodeWithContentDescription("Reader control toolbar").assertExists()
        } finally {
            activityRule.mainClock.autoAdvance = true
            ShadowDisplayManager.removeDisplay(displayId)
        }
    }

    @Test
    fun readerSettingsSliderSavesThePerTitleAutoScrollSpeed() {
        setReaderContent()
        awaitNode("Page 1, 2 bands")
        activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
        repeat(7) { activityRule.onNodeWithContentDescription("Auto-scroll speed increase").performClick() }
        activityRule.onNodeWithContentDescription("Auto-scroll speed value: 200").assertExists()
        activityRule.onNodeWithText("Save").performClick()

        assertEquals(200, LocalUserFeatures(context).getReaderSettings("title:adaptive fixture").autoScrollSpeedDpPerSecond)
    }

    @Test
    fun verticalModeShowsContinuousReaderAndPersistsStepperSettings() {
        LocalUserFeatures(context).setGlobalReaderMode(ReaderMode.VERTICAL_CONTINUOUS)
        val mirrorModeBefore = LocalUserFeatures(context)
            .getReaderSettings("title:adaptive fixture").verticalMirrorMode
        setReaderContent()
        awaitNode("Vertical reader content")
        awaitNode("Auto-scroll: Off")
        activityRule.onNodeWithContentDescription("Switch horizontal automation to Auto-swipe").assertDoesNotExist()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activityRule.activity.requestedOrientation)
        val phoneBounds = activityRule.onRoot().getUnclippedBoundsInRoot()
        activityRule.waitUntil(10_000) {
            val bounds = runCatching {
                activityRule.onNodeWithContentDescription("Vertical page 1").getUnclippedBoundsInRoot()
            }.getOrNull()
            bounds != null && bounds.left != Dp.Unspecified && bounds.right != Dp.Unspecified
        }
        val pageBounds = activityRule.onNodeWithContentDescription("Vertical page 1").getUnclippedBoundsInRoot()
        assertEquals(phoneBounds.left, pageBounds.left)
        assertEquals(phoneBounds.right, pageBounds.right)

        activityRule.onNodeWithContentDescription("Previous page").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Page slider").assertExists()
        activityRule.onNodeWithContentDescription("Page 1 of 2").assertExists()
        activityRule.onNodeWithContentDescription("Previous chapter").assertExists()
        activityRule.onNodeWithContentDescription("Next chapter").assertExists()
        activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
        activityRule.onNodeWithContentDescription("TV vertical mode rotate 90 degrees").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("TV vertical mode upright").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Auto-scroll speed increase").performScrollTo().performClick()
        activityRule.onNodeWithContentDescription("Auto-scroll speed value: 80").assertExists()
        activityRule.onNodeWithText("Save").performClick()

        val saved = LocalUserFeatures(context).getReaderSettings("title:adaptive fixture")
        assertEquals(ReaderMode.VERTICAL_CONTINUOUS, LocalUserFeatures(context).getGlobalReaderMode())
        assertEquals(mirrorModeBefore, saved.verticalMirrorMode)
        assertEquals(ReaderSettings().autoAdvanceIntervalSeconds, saved.autoAdvanceIntervalSeconds)
        assertEquals(80, saved.autoScrollSpeedDpPerSecond)
    }

    @Test
    fun verticalAutoScrollStillMovesAndDoesNotShowHorizontalModeSwitch() {
        LocalUserFeatures(context).setGlobalReaderMode(ReaderMode.VERTICAL_CONTINUOUS)
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(autoScrollSpeedDpPerSecond = 200)
        )
        setReaderContent()
        awaitNode("Vertical reader content")
        awaitNode("Vertical page 1")
        awaitNode("Auto-scroll: Off")
        activityRule.onNodeWithContentDescription("Switch horizontal automation to Auto-swipe").assertDoesNotExist()
        activityRule.mainClock.autoAdvance = false

        val before = activityRule.onNodeWithContentDescription("Vertical page 1").getUnclippedBoundsInRoot()
        activityRule.onNodeWithContentDescription("Auto-scroll: Off").performClick()
        awaitNode("Auto-scroll: On")
        activityRule.mainClock.advanceTimeBy(600)
        val during = activityRule.onNodeWithContentDescription("Vertical page 1").getUnclippedBoundsInRoot()
        assertTrue("Vertical auto-scroll should keep moving the page", during.top < before.top)

        activityRule.onNodeWithContentDescription("Auto-scroll: On").performClick()
        awaitNode("Auto-scroll: Off")
        activityRule.mainClock.autoAdvance = true
    }

    @Test
    fun verticalPageChangeWithoutMirroringReportsProgressOnce() {
        LocalUserFeatures(context).setGlobalReaderMode(ReaderMode.VERTICAL_CONTINUOUS)
        setReaderContent()
        awaitNode("Vertical page 1")

        activityRule.onNodeWithContentDescription("Previous page").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Page slider").assertExists()
        activityRule.onNodeWithContentDescription("Page 1 of 2").assertExists()
        activityRule.onNodeWithContentDescription("Vertical reader content")
            .performTouchInput { repeat(10) { swipeUp() } }
        activityRule.waitUntil(5_000) { step == 1 }
        awaitNode("Vertical page 2")
        activityRule.waitUntil(10_000) {
            runCatching {
                activityRule.onNodeWithContentDescription("Vertical reader content")
                    .fetchSemanticsNode().config[SemanticsProperties.StateDescription] == "Page 2 of 2"
            }.getOrDefault(false)
        }
        val verticalState = activityRule.onNodeWithContentDescription("Vertical reader content")
            .fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        assertEquals("Page 2 of 2", verticalState)
        activityRule.runOnIdle {
            assertEquals("one visible-page progress event expected", listOf(1), stepChanges)
        }
    }

    @Test
    fun verticalPhoneContinuousScrollCrossesPageBoundaryWithoutMirroringAndKeepsReaderOpen() {
        LocalUserFeatures(context).setGlobalReaderMode(ReaderMode.VERTICAL_CONTINUOUS)
        setReaderContent()
        awaitNode("Vertical reader content")
        awaitNode("Vertical page 1")
        activityRule.onNodeWithContentDescription("Previous page").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Page slider").assertExists()

        repeat(10) {
            if (step == 0) {
                activityRule.onNodeWithContentDescription("Vertical reader content")
                    .performTouchInput { swipeUp() }
            }
        }
        activityRule.waitUntil(10_000) { step == 1 }
        awaitNode("Vertical page 2")
        activityRule.waitUntil(10_000) {
            runCatching {
                activityRule.onNodeWithContentDescription("Vertical reader content")
                    .fetchSemanticsNode().config[SemanticsProperties.StateDescription] == "Page 2 of 2"
            }.getOrDefault(false)
        }

        activityRule.onNodeWithContentDescription("Vertical reader content").assertExists()
        assertEquals(1, step)
        activityRule.runOnIdle {
            assertEquals("scroll progress must be reported once", listOf(1), stepChanges)
        }
    }

    @Test
    fun switchingReaderModesWhileMirroringChangesPhoneOrientationAndKeepsProgress() {
        val displayId = addPresentationDisplay("w1920dp-h1080dp-land")
        try {
            setReaderContent()
            awaitNode("Page 1, 2 bands")
            awaitPresentationRow(1)
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, activityRule.activity.requestedOrientation)

            activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
            activityRule.onNodeWithContentDescription("Continuous vertical reader mode").performClick()
            activityRule.onNodeWithText("Save").performClick()
            awaitNode("Vertical reader content")
            awaitNodeWithFrames("Vertical page 1")
            awaitVerticalPresentationMode(rotated = true)
            activityRule.waitUntil(5_000) {
                activityRule.activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }

            activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
            activityRule.onNodeWithContentDescription("Horizontal reader mode").performClick()
            activityRule.onNodeWithText("Save").performClick()
            awaitNode("Page 1, 2 bands")
            activityRule.waitUntil(5_000) {
                activityRule.activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
            }
            activityRule.onNodeWithContentDescription("Next page").performClick()
            awaitNode("Page 2, 2 bands")
            activityRule.waitUntil(5_000) { step == 1 }

            activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
            activityRule.onNodeWithContentDescription("Continuous vertical reader mode").performClick()
            activityRule.onNodeWithText("Save").performClick()
            awaitNode("Vertical reader content")
            assertEquals(1, step)
            awaitNodeWithFrames("Vertical page 2")
            activityRule.waitUntil(10_000) {
                runCatching {
                    activityRule.onNodeWithContentDescription("Vertical reader content")
                        .fetchSemanticsNode().config[SemanticsProperties.StateDescription] == "Page 2 of 2"
                }.getOrDefault(false)
            }
            val verticalState = activityRule.onNodeWithContentDescription("Vertical reader content")
                .fetchSemanticsNode().config[SemanticsProperties.StateDescription]
            assertEquals("Page 2 of 2", verticalState)
            awaitVerticalPresentationMode(rotated = true)
            activityRule.waitUntil(5_000) {
                activityRule.activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
            assertEquals(1, step)

            repeat(3) {
                activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
                activityRule.onNodeWithContentDescription("Horizontal reader mode").performClick()
                activityRule.onNodeWithText("Save").performClick()
                awaitNode("Page 2, 2 bands")
                activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
                activityRule.onNodeWithContentDescription("Continuous vertical reader mode").performClick()
                activityRule.onNodeWithText("Save").performClick()
                awaitNodeWithFrames("Vertical page 2")
            }
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activityRule.activity.requestedOrientation)
            assertEquals("step changes: $stepChanges", 1, step)
        } finally {
            ShadowDisplayManager.removeDisplay(displayId)
        }
    }

    @Test
    fun externalVerticalModesUseTheSameVisibleViewportAndOnlyExposeTwoChoices() {
        LocalUserFeatures(context).setGlobalReaderMode(ReaderMode.VERTICAL_CONTINUOUS)
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(verticalMirrorMode = VerticalMirrorMode.UPRIGHT)
        )
        val displayId = addPresentationDisplay("w1920dp-h1080dp-land")
        try {
            setReaderContent()
            awaitVerticalPresentationMode(rotated = false)
            val upright = findVerticalPresentationLayout(currentPresentation().window!!.decorView)!!
            assertEquals(currentPresentation().window!!.decorView.width, upright.width)
            assertEquals(currentPresentation().window!!.decorView.height, upright.height)

            activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
            activityRule.onNodeWithContentDescription("TV vertical mode upright").assertExists()
            activityRule.onNodeWithContentDescription("TV vertical mode rotate 90 degrees").assertExists()
            activityRule.onNodeWithContentDescription("TV vertical mode follow scroll segments").assertDoesNotExist()
            activityRule.onNodeWithContentDescription("TV vertical mode rotate 90 degrees").performClick()
            activityRule.onNodeWithText("Save").performClick()
            awaitVerticalPresentationMode(rotated = true)
            val rotated = findVerticalPresentationLayout(currentPresentation().window!!.decorView)!!
            assertEquals(currentPresentation().window!!.decorView.width, rotated.width)
            assertEquals(currentPresentation().window!!.decorView.height, rotated.height)

            activityRule.onNodeWithContentDescription("Vertical reader content")
                .performTouchInput { repeat(4) { swipeUp() } }
            activityRule.waitUntil(10_000) {
                runCatching {
                    val current = findVerticalPresentationLayout(currentPresentation().window!!.decorView)
                    current?.contentDescription == "TV visible segment rotated 90 degrees"
                }.getOrDefault(false)
            }
        } finally {
            ShadowDisplayManager.removeDisplay(displayId)
        }
    }

    @Test
    fun rotatedTvRendersTheFittedPhoneViewportAcrossTheFullPresentationArea() {
        writeReadableArchive(fixtureFile)
        LocalUserFeatures(context).setGlobalReaderMode(ReaderMode.VERTICAL_CONTINUOUS)
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(verticalMirrorMode = VerticalMirrorMode.ROTATED_90)
        )
        val displayId = addPresentationDisplay("w1920dp-h1080dp-land")
        try {
            setReaderContent()
            awaitVerticalPresentationMode(rotated = true)
            val layout = findVerticalPresentationLayout(currentPresentation().window!!.decorView)!!
            assertEquals(currentPresentation().window!!.decorView.width, layout.width)
            assertEquals(currentPresentation().window!!.decorView.height, layout.height)
            assertEquals("TV visible segment rotated 90 degrees", layout.contentDescription)
        } finally {
            ShadowDisplayManager.removeDisplay(displayId)
        }
    }

    @Test
    fun rotatedTvRemainsConnectedWhileThePhoneViewportScrolls() {
        LocalUserFeatures(context).setGlobalReaderMode(ReaderMode.VERTICAL_CONTINUOUS)
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(verticalMirrorMode = VerticalMirrorMode.ROTATED_90)
        )
        val displayId = addPresentationDisplay("w1920dp-h1080dp-land")
        try {
            setReaderContent()
            awaitVerticalPresentationMode(rotated = true)
            activityRule.onNodeWithContentDescription("Vertical reader content")
                .performTouchInput { swipeUp() }
            activityRule.runOnIdle {
                assertEquals(
                    "TV visible segment rotated 90 degrees",
                    findVerticalPresentationLayout(currentPresentation().window!!.decorView)?.contentDescription
                )
            }
        } finally {
            ShadowDisplayManager.removeDisplay(displayId)
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land", shadows = [PixelRegionDecoderShadow::class])
    fun all_bands_show_together_and_next_advances_original_page_directly() {
        setReaderContent()
        awaitNode("Page 1, 3 bands")
        activityRule.onNodeWithContentDescription("Next page").performClick()
        awaitNode("Page 2, 3 bands")
        assertEquals(1, step)
        activityRule.onNodeWithContentDescription("Previous page").performClick()
        awaitNode("Page 1, 3 bands")
        assertEquals(0, step)
    }

    @Test
    fun readerUsesIconControlsAndDistinctPreviousNextChapterNavigation() {
        val nextChapter = book.copy(
            file = File(context.cacheDir, "unused-next-${System.nanoTime()}.cbz"),
            chapter = "Chapter 2",
            chapterName = "Chapter",
            chapterNumber = "2"
        )
        setReaderContent(readerBook = book, chapterOptions = listOf(book, nextChapter))
        awaitNode("Page 1, 2 bands")
        activityRule.mainClock.autoAdvance = false

        activityRule.onNodeWithText("Jump").assertDoesNotExist()
        activityRule.onNodeWithText("Bookmark").assertDoesNotExist()
        activityRule.onNodeWithText("Bookmarks").assertDoesNotExist()
        activityRule.onNodeWithText("Settings").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Jump to page").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Open bookmark list").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Jump to chapter").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Reader settings for this title").assertExists()
        activityRule.onNodeWithContentDescription("Previous chapter").assertIsNotEnabled()
        activityRule.onNodeWithContentDescription("Next chapter").assertIsEnabled().performClick()
        activityRule.runOnIdle { assertEquals(listOf(1), chapterBoundaryDirections) }

        val previousChapter = book.copy(
            file = File(context.cacheDir, "unused-previous-${System.nanoTime()}.cbz"),
            chapter = "Chapter 0",
            chapterName = "Chapter",
            chapterNumber = "0"
        )
        activityRule.mainClock.autoAdvance = true
        setReaderContent(readerBook = book, chapterOptions = listOf(previousChapter, book))
        awaitNode("Page 1, 2 bands")
        activityRule.mainClock.autoAdvance = false
        activityRule.onNodeWithContentDescription("Previous chapter").assertIsEnabled().performClick()
        activityRule.onNodeWithContentDescription("Next chapter").assertIsNotEnabled()
        activityRule.runOnIdle { assertEquals(listOf(-1), chapterBoundaryDirections) }
        activityRule.mainClock.autoAdvance = true
    }

    @Test
    fun perTitleOrientationAppliesOnPhoneAndRestoresOnReaderExit() {
        val titleKey = "title:${book.displayTitle.lowercase(Locale.ROOT)}"
        LocalUserFeatures(context).setReaderSettings(
            titleKey,
            ReaderSettings(presetFields = mapOf(
                "orientation" to "portrait",
                "orientation_choice_version" to "global-mode-default-v1"
            ))
        )
        val original = activityRule.activity.requestedOrientation

        setReaderContent()
        awaitNode("Page 1, 2 bands")
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activityRule.activity.requestedOrientation)
        activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
        activityRule.onNodeWithContentDescription("Right to left reading").performClick()
        activityRule.onNodeWithText("Save").performClick()
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activityRule.activity.requestedOrientation)
        val savedSettings = LocalUserFeatures(context).getReaderSettings(titleKey)
        assertEquals("portrait", savedSettings.presetFields["orientation"])
        assertEquals("global-mode-default-v1", savedSettings.presetFields["orientation_choice_version"])

        activityRule.activity.setContent { }
        activityRule.waitForIdle()
        assertEquals(original, activityRule.activity.requestedOrientation)
    }

    @Test
    fun globalReaderModeIsSavedFromReaderSettingsAndDefaultOrientationTracksIt() {
        LocalUserFeatures(context).setReaderSettings(
            "title:adaptive fixture",
            ReaderSettings(presetFields = mapOf("orientation" to "landscape"))
        )
        setReaderContent()
        awaitNode("Page 1, 2 bands")
        activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
        activityRule.onNodeWithContentDescription("Continuous vertical reader mode").performClick()
        activityRule.onNodeWithText("Save").performClick()

        awaitNode("Vertical reader content")
        assertEquals(ReaderMode.VERTICAL_CONTINUOUS, LocalUserFeatures(context).getGlobalReaderMode())
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activityRule.activity.requestedOrientation)
        val savedOrientation = LocalUserFeatures(context).getReaderSettings("title:adaptive fixture").presetFields
        assertEquals("landscape", savedOrientation["orientation"])
        assertEquals(null, savedOrientation["orientation_choice_version"])
        activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
        activityRule.onNodeWithText("Phone orientation").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Reader orientation default").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("More reader settings").assertDoesNotExist()
        activityRule.onNodeWithText("Tap zones").assertDoesNotExist()
        activityRule.onNodeWithText("Preset").assertDoesNotExist()
        activityRule.onNodeWithText("Fit").assertDoesNotExist()
        activityRule.onNodeWithText("Phone page margin").assertDoesNotExist()
        activityRule.onNodeWithText("Save").performClick()

        activityRule.onNodeWithContentDescription("Reader settings for this title").performClick()
        activityRule.onNodeWithContentDescription("Horizontal reader mode").performClick()
        activityRule.onNodeWithText("Save").performClick()
        awaitNode("Page 1, 2 bands")
        assertEquals(ReaderMode.HORIZONTAL, LocalUserFeatures(context).getGlobalReaderMode())
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, activityRule.activity.requestedOrientation)
    }

    @Test
    fun externalPresentationKeepsLandscapeAndRestoresTitleOrientationOnDisconnect() {
        val titleKey = "title:${book.displayTitle.lowercase(Locale.ROOT)}"
        LocalUserFeatures(context).setReaderSettings(titleKey, ReaderSettings(presetFields = mapOf("orientation" to "portrait")))
        val displayId = addPresentationDisplay("w1920dp-h1080dp-land")
        var displayRemoved = false
        try {
            setReaderContent()
            awaitPresentationRow(1)
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, activityRule.activity.requestedOrientation)
            ShadowDisplayManager.removeDisplay(displayId)
            displayRemoved = true
            activityRule.waitUntil(10_000) {
                activityRule.activity.requestedOrientation == ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
            }
        } finally {
            if (!displayRemoved) ShadowDisplayManager.removeDisplay(displayId)
        }
    }

    @Test
    fun readable_page_is_planned_as_one_whole_page_slice() {
        val plan = planReflowPage(3840, 2160, 3840, 2160)

        assertTrue(plan.wholePage)
        assertEquals(listOf(PageSlice(0, 2160)), plan.slices)
    }

    @Test
    fun phoneCompositeUsesFullViewportAndControlsAutoHideThenTapRestoresThem() {
        setReaderContent()
        awaitNode("Page 1, 2 bands")
        val image = activityRule.onNodeWithContentDescription("Page 1, 2 bands")
        val bounds = image.getUnclippedBoundsInRoot()
        assertEquals(activityRule.onRoot().getUnclippedBoundsInRoot(), bounds)
        activityRule.mainClock.autoAdvance = false
        activityRule.mainClock.advanceTimeBy(3_200)
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()
        assertEquals(bounds, image.getUnclippedBoundsInRoot())
        image.performClick()
        activityRule.mainClock.advanceTimeByFrame()
        activityRule.onNodeWithContentDescription("Next page").assertExists().performClick()
        activityRule.mainClock.autoAdvance = true
        awaitNode("Page 2, 2 bands")
        assertEquals(1, step)
    }

    @Test
    fun rotateButtonStaysVisibleAfterControlsAutoHideAndKeepsItsCallback() {
        setReaderContent()
        awaitNode("Page 1, 2 bands")
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, activityRule.activity.requestedOrientation)
        activityRule.mainClock.autoAdvance = false
        activityRule.mainClock.advanceTimeBy(3_200)

        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()
        val rotateBounds = activityRule.onNodeWithContentDescription("Rotate reader 180 degrees").getUnclippedBoundsInRoot()
        val revealBounds = activityRule.onNodeWithContentDescription("Reveal reader controls").getUnclippedBoundsInRoot()
        assertTrue("Reveal control should sit beside Rotate", revealBounds.left >= rotateBounds.right)
        activityRule.onNodeWithContentDescription("Reveal reader controls").performClick()
        activityRule.mainClock.advanceTimeByFrame()
        activityRule.onNodeWithContentDescription("Next page").assertExists()
        activityRule.onNodeWithContentDescription("Rotate reader 180 degrees")
            .assertExists()
            .performClick()
        activityRule.mainClock.advanceTimeByFrame()
        activityRule.runOnIdle {
            assertEquals(1, rotateCalls)
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_REVERSE_LANDSCAPE, activityRule.activity.requestedOrientation)
        }
        activityRule.onNodeWithContentDescription("Rotate reader 180 degrees").performClick()
        activityRule.mainClock.advanceTimeByFrame()
        activityRule.runOnIdle {
            assertEquals(2, rotateCalls)
            assertEquals(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE, activityRule.activity.requestedOrientation)
        }
        activityRule.mainClock.autoAdvance = true
    }

    @Test
    fun hiddenControlsStayHiddenAcrossSwipesAndBoundarySwipeUntilTap() {
        setReaderContent()
        awaitNode("Page 1, 2 bands")
        activityRule.mainClock.autoAdvance = false
        activityRule.mainClock.advanceTimeBy(3_200)
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()

        // Swiping beyond the first page is navigation too, not a request for controls.
        activityRule.onNodeWithContentDescription("Page 1, 2 bands")
            .performTouchInput { swipeRight() }
        activityRule.mainClock.advanceTimeByFrame()
        assertEquals(0, step)
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()

        activityRule.onNodeWithContentDescription("Page 1, 2 bands")
            .performTouchInput { swipeLeft() }
        activityRule.mainClock.advanceTimeByFrame()
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()
        activityRule.mainClock.autoAdvance = true
        awaitNode("Page 2, 2 bands")
        assertEquals(1, step)
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()

        activityRule.onNodeWithContentDescription("Page 2, 2 bands")
            .performTouchInput { swipeRight() }
        awaitNode("Page 1, 2 bands")
        assertEquals(0, step)
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()

        activityRule.mainClock.autoAdvance = false
        activityRule.onNodeWithContentDescription("Page 1, 2 bands")
            .performTouchInput { down(center); up() }
        activityRule.mainClock.advanceTimeByFrame()
        activityRule.onNodeWithContentDescription("Next page").assertExists()
        activityRule.mainClock.advanceTimeBy(3_200)
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()
    }

    @Test
    fun presentationConnectionRestoresControlsAndDisconnectResumesAutoHide() {
        setReaderContent()
        awaitNode("Page 1, 2 bands")
        activityRule.mainClock.autoAdvance = false
        activityRule.mainClock.advanceTimeBy(3_200)
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()
        val displayId = addPresentationDisplay("w1920dp-h1080dp-land")
        try {
            shadowOf(android.os.Looper.getMainLooper()).idle()
            activityRule.mainClock.autoAdvance = true
            awaitPresentationRow(1)
            activityRule.mainClock.autoAdvance = false
            activityRule.mainClock.advanceTimeBy(5_000)
            activityRule.onNodeWithContentDescription("Next page").assertExists()
            // Display attach can briefly replace the phone bitmap semantics while the
            // presentation surface is created; wait for the phone image before tapping it.
            awaitNode("Page 1, 2 bands")
            activityRule.onNodeWithContentDescription("Page 1, 2 bands").performClick()
            activityRule.mainClock.advanceTimeByFrame()
            activityRule.onNodeWithContentDescription("Next page").assertExists()
        } finally {
            ShadowDisplayManager.removeDisplay(displayId)
            shadowOf(android.os.Looper.getMainLooper()).idle()
        }
        activityRule.mainClock.autoAdvance = true
        awaitNode("Page 1, 2 bands")
        activityRule.mainClock.autoAdvance = false
        activityRule.mainClock.advanceTimeBy(3_200)
        activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()
    }

    @Test
    fun cloneOnlyConnectionAlsoKeepsPhoneControlsVisible() {
        val displayId = ShadowDisplayManager.addDisplay("w1280dp-h720dp-land", 0)
        try {
            setReaderContent()
            awaitNode("Page 1, 2 bands")
            activityRule.mainClock.autoAdvance = false
            activityRule.mainClock.advanceTimeBy(5_000)
            activityRule.onNodeWithContentDescription("Next page").assertExists()
        } finally { ShadowDisplayManager.removeDisplay(displayId) }
    }

    @Test
    fun privateUtilityDisplayDoesNotDisablePhoneAutoHide() {
        val displayId = ShadowDisplayManager.addDisplay("w1280dp-h720dp-land", 0)
        val manager = activityRule.activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        shadowOf(manager.getDisplay(displayId)).setFlags(Display.FLAG_PRIVATE)
        try {
            setReaderContent()
            awaitNode("Page 1, 2 bands")
            activityRule.mainClock.autoAdvance = false
            activityRule.mainClock.advanceTimeBy(5_000)
            activityRule.onNodeWithContentDescription("Next page").assertDoesNotExist()
        } finally { ShadowDisplayManager.removeDisplay(displayId) }
    }

    @Test
    fun original_reflow_count_follows_phone_viewport_not_adaptive_slice_height() {
        val plan = planReflowPage(1200, 6000, 1280, 800)

        assertEquals(3, plan.slices.size)
        assertEquals(listOf(PageSlice(0, 2000), PageSlice(2000, 4000), PageSlice(4000, 6000)), plan.slices)
    }

    @Test
    fun decodeErrorDoesNotRemoveControls_andNextSkipsToTheValidPage() {
        writeArchive(fixtureFile, includeBrokenPage = true)
        book = bookFor(fixtureFile, broken = true)
        setReaderContent()

        awaitText("Unable to read this page. Use Next or swipe to skip it.")
        activityRule.mainClock.autoAdvance = false
        activityRule.mainClock.advanceTimeBy(5_000)
        activityRule.onNodeWithContentDescription("Next page").assertExists()
            .performClick()
        activityRule.mainClock.autoAdvance = true
        awaitNode("Page 2, 2 bands")
        activityRule.onNodeWithContentDescription("Previous page").assertExists()
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land", shadows = [PixelRegionDecoderShadow::class])
    fun presentationUsesIndependentTvCountAndFollowsPhoneOnNextPage() {
        val displayId = addPresentationDisplay("w800dp-h1280dp-port")
        try {
            setReaderContent()
            awaitNode("Page 1, 3 bands")
            awaitPresentationRow(1)
            val row = findHorizontalLinearLayout(currentPresentation().window!!.decorView)
            val composite = row.imageAt(0).bitmap()
            // Portrait TV gets 2 bands (aspect .8), not the phone's 3 (aspect 1.8).
            assertEquals(2, planExternalPage(1200, 6000, 800, 1280).slices.size)
            assertEquals(0.8, composite.width.toDouble() / composite.height, 0.02)
            assertEquals(Color.RED, composite.getPixel(composite.width / 6, composite.height / 2))
            assertEquals(Color.BLUE, composite.getPixel(composite.width * 5 / 6, composite.height / 2))
            activityRule.onNodeWithContentDescription("Previous page").assertExists()
            activityRule.onNodeWithContentDescription("Next page").assertExists()
            activityRule.onNodeWithContentDescription("Close reader").assertDoesNotExist()
            activityRule.onNodeWithContentDescription("Rotate reader 180 degrees").assertExists()
            activityRule.waitUntil(5_000) {
                runCatching {
                    activityRule.onNodeWithContentDescription("Background music: Off").assertExists()
                    activityRule.onNodeWithContentDescription("Reader settings for this title").assertExists()
                }.isSuccess
            }
            val music = activityRule.onNodeWithContentDescription("Background music: Off").getUnclippedBoundsInRoot()
            val settings = activityRule.onNodeWithContentDescription("Reader settings for this title").getUnclippedBoundsInRoot()
            assertTrue("Mirroring music toggle should precede settings at top-right", music.left < settings.left)
            assertTrue("Both mirroring actions should be at the top", settings.top < activityRule.onNodeWithContentDescription("Next page").getUnclippedBoundsInRoot().top)
            activityRule.onNodeWithContentDescription("Background music: Off").performClick()
            activityRule.onNodeWithContentDescription("Background music: On").assertExists()
            activityRule.onNodeWithContentDescription("Next page").performClick()
            awaitNode("Page 2, 3 bands")
            awaitPresentationReplacement(listOf(composite), expectedCount = 1)
            val nextComposite = findHorizontalLinearLayout(currentPresentation().window!!.decorView).imageAt(0).bitmap()
            assertEquals(Color.GREEN, nextComposite.getPixel(nextComposite.width / 6, nextComposite.height / 2))
            assertEquals(Color.YELLOW, nextComposite.getPixel(nextComposite.width * 5 / 6, nextComposite.height / 2))
        } finally { ShadowDisplayManager.removeDisplay(displayId) }
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1920dp-h1080dp-land", shadows = [PixelRegionDecoderShadow::class])
    fun wideLandscapePageStaysWholeOnPhoneAndTvAndNextReplacesItDirectly() {
        writeReadableArchive(fixtureFile)
        book = bookFor(fixtureFile, broken = false)
        val displayId = addPresentationDisplay("w1920dp-h1080dp-land")
        try {
            setReaderContent()
            awaitNode("Page 1, 1 bands")
            awaitPresentationRow(1)
            val firstPageBitmap = findHorizontalLinearLayout(currentPresentation().window!!.decorView)
                .imageAt(0).bitmap()

            activityRule.onNodeWithContentDescription("Next page").performClick()
            awaitNode("Page 2, 1 bands")
            awaitPresentationReplacement(listOf(firstPageBitmap), expectedCount = 1)
            val nextPageRow = findHorizontalLinearLayout(currentPresentation().window!!.decorView)
            assertEquals(1, nextPageRow.childCount)
            assertTrue(nextPageRow.imageAt(0).bitmap() !== firstPageBitmap)
        } finally {
            ShadowDisplayManager.removeDisplay(displayId)
        }
    }

    @Test
    fun tvReplansAfterReconnectWithoutChangingPhoneBandsAndSwipeKeepsControls() {
        var displayId = addPresentationDisplay("w1920dp-h1080dp-land")
        try {
            setReaderContent()
            awaitNode("Page 1, 2 bands")
            awaitPresentationRow(1)
            val first = findHorizontalLinearLayout(currentPresentation().window!!.decorView).imageAt(0).bitmap()
            assertEquals(1.8, first.width.toDouble() / first.height, 0.02)
            activityRule.onNodeWithContentDescription("Page 1, 2 bands").performTouchInput { swipeLeft() }
            awaitNode("Page 2, 2 bands")
            awaitPresentationReplacement(listOf(first))
            val second = findHorizontalLinearLayout(currentPresentation().window!!.decorView).imageAt(0).bitmap()
            assertEquals(Color.GREEN, second.getPixel(second.width / 6, second.height / 2))
            assertEquals(Color.YELLOW, second.getPixel(second.width * 5 / 6, second.height / 2))
            activityRule.mainClock.autoAdvance = false
            activityRule.mainClock.advanceTimeBy(5_000)
            activityRule.onNodeWithContentDescription("Next page").assertExists()
            activityRule.mainClock.autoAdvance = true

            ShadowDisplayManager.removeDisplay(displayId)
            displayId = addPresentationDisplay("w800dp-h1280dp-port")
            awaitPresentationRow(1)
            awaitPresentationReplacement(listOf(second))
            val portrait = findHorizontalLinearLayout(currentPresentation().window!!.decorView).imageAt(0).bitmap()
            assertEquals(0.8, portrait.width.toDouble() / portrait.height, 0.02)
            awaitNode("Page 2, 2 bands")
            assertEquals(1, step)
            assertEquals(Color.GREEN, portrait.getPixel(portrait.width / 6, portrait.height / 2))
            assertEquals(Color.YELLOW, portrait.getPixel(portrait.width * 5 / 6, portrait.height / 2))
        } finally { ShadowDisplayManager.removeDisplay(displayId) }
    }

    private fun setReaderContent(readerBook: MangaBook = book, chapterOptions: List<MangaBook> = emptyList()) {
        step = 0
        stepChanges = emptyList()
        rotateCalls = 0
        chapterBoundaryDirections = emptyList()
        activityRule.activity.setContent {
            MangaHeroTheme {
                AdaptiveReaderScreen(
                    book = readerBook,
                    repository = repository,
                    step = step,
                    onClose = {},
                    onRotate180 = { rotateCalls++ },
                    onStepChange = { step = it; stepChanges = stepChanges + it },
                    onChapterBoundary = { chapterBoundaryDirections = chapterBoundaryDirections + it },
                    chapterOptions = chapterOptions
                )
            }
        }
    }

    private fun awaitNode(description: String) {
        activityRule.waitUntil(10_000) {
            runCatching {
                activityRule.onNodeWithContentDescription(description).assertExists()
            }.isSuccess
        }
    }

    private fun awaitNodeWithFrames(description: String) {
        activityRule.waitUntil(10_000) {
            activityRule.mainClock.advanceTimeByFrame()
            shadowOf(android.os.Looper.getMainLooper()).idle()
            runCatching {
                activityRule.onNodeWithContentDescription(description).assertExists()
            }.isSuccess
        }
    }

    private fun awaitText(text: String) {
        activityRule.waitUntil(10_000) {
            runCatching { activityRule.onNodeWithText(text).assertExists() }.isSuccess
        }
    }

    private fun addPresentationDisplay(qualifiers: String): Int {
        val id = ShadowDisplayManager.addDisplay(qualifiers, 2)
        // AdaptiveReaderScreen observes the Activity's DisplayManager via LocalContext.
        // Robolectric can cache display wrappers/flags per context, so configuring the
        // application-context manager here may leave the production observer stale.
        val manager = activityRule.activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        shadowOf(manager.getDisplay(id)).setFlags(Display.FLAG_PRESENTATION)
        return id
    }

    private fun currentPresentation(): android.app.Presentation = ShadowDialog.getShownDialogs()
        .filterIsInstance<android.app.Presentation>().lastOrNull { it.isShowing }
        ?: error("No active presentation")

    private fun awaitPresentationRow(count: Int) {
        activityRule.waitUntil(10_000) {
            runCatching {
                // Synchronize Compose snapshots before inspecting the separate Android window.
                activityRule.onNodeWithContentDescription("Next page").assertExists()
                assertEquals(count, findHorizontalLinearLayout(currentPresentation().window!!.decorView).childCount)
            }.isSuccess
        }
    }

    private fun awaitPresentationReplacement(oldBitmaps: List<Bitmap>, expectedCount: Int = 1) {
        activityRule.waitUntil(10_000) {
            activityRule.mainClock.advanceTimeByFrame()
            runCatching {
                activityRule.onNodeWithContentDescription("Next page").assertExists()
                val row = findHorizontalLinearLayout(currentPresentation().window!!.decorView)
                assertEquals(expectedCount, row.childCount)
                assertTrue(oldBitmaps.none { old -> (0 until row.childCount).any { row.imageAt(it).bitmap() === old } })
            }.isSuccess
        }
    }

    private fun awaitHorizontalAutoScrollPresentation(): View {
        var readyLayout: View? = null
        activityRule.waitUntil(10_000) {
            activityRule.mainClock.advanceTimeByFrame()
            runCatching {
                val layout = findVerticalPresentationLayout(currentPresentation().window!!.decorView)
                    ?: error("No horizontal Auto-scroll TV viewport found")
                assertEquals("TV page slots follow normalized phone reading progress", layout.contentDescription)
                assertTrue(layout.width > 0 && layout.height > 0)
                val snapshot = renderView(layout)
                val hasArtwork = hasNonBlackArtwork(snapshot)
                snapshot.recycle()
                if (hasArtwork) readyLayout = layout
                assertTrue("TV viewport should contain the decoded page image", hasArtwork)
            }.isSuccess
        }
        return readyLayout ?: error("TV horizontal Auto-scroll viewport did not become ready")
    }

    private fun renderView(view: View): Bitmap = Bitmap.createBitmap(
        view.width.coerceAtLeast(1),
        view.height.coerceAtLeast(1),
        Bitmap.Config.ARGB_8888
    ).also { bitmap -> view.draw(Canvas(bitmap)) }

    private fun hasNonBlackArtwork(bitmap: Bitmap): Boolean {
        var coloredSamples = 0
        for (y in 0 until bitmap.height step 16) {
            for (x in 0 until bitmap.width step 16) {
                val pixel = bitmap.getPixel(x, y)
                if (((pixel shr 16) and 0xff) > 24 || ((pixel shr 8) and 0xff) > 24 || (pixel and 0xff) > 24) {
                    coloredSamples++
                    if (coloredSamples > 30) return true
                }
            }
        }
        return false
    }

    private fun sampledPixelsDiffer(first: Bitmap, second: Bitmap): Boolean {
        if (first.width != second.width || first.height != second.height) return true
        for (y in 0 until first.height step 8) {
            for (x in 0 until first.width step 8) {
                if (first.getPixel(x, y) != second.getPixel(x, y)) return true
            }
        }
        return false
    }

    private fun awaitVerticalPresentationMode(rotated: Boolean) {
        val expectedDescription = if (rotated) {
            "TV visible segment rotated 90 degrees"
        } else {
            "TV visible segment upright"
        }
        activityRule.waitUntil(10_000) {
            runCatching {
                activityRule.onNodeWithContentDescription("Auto-scroll: Off").assertExists()
                val layout = findVerticalPresentationLayout(currentPresentation().window!!.decorView)
                    ?: error("No vertical TV segment layout found")
                assertEquals(expectedDescription, layout.contentDescription)
                assertTrue(layout.width > 0 && layout.height > 0)
            }.isSuccess
        }
    }

    private fun findVerticalPresentationLayout(view: View): View? {
        val description = view.contentDescription?.toString()
        if (description?.startsWith("TV visible segment ") == true ||
            description == "TV page slots follow normalized phone reading progress"
        ) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findVerticalPresentationLayout(view.getChildAt(index))?.let { return it }
            }
        }
        return null
    }

    private fun findHorizontalLinearLayout(view: View): LinearLayout {
        if (view is LinearLayout && view.orientation == LinearLayout.HORIZONTAL) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findHorizontalLinearLayoutOrNull(view.getChildAt(index))?.let { return it }
            }
        }
        error("No horizontal slice row found")
    }

    private fun findHorizontalLinearLayoutOrNull(view: View): LinearLayout? = try {
        findHorizontalLinearLayout(view)
    } catch (_: IllegalStateException) {
        null
    }

    private fun LinearLayout.imageAt(index: Int): ImageView = getChildAt(index) as ImageView

    private fun ImageView.bitmap(): Bitmap = (drawable as BitmapDrawable).bitmap

    private fun bookFor(file: File, broken: Boolean): MangaBook {
        val entries = if (broken) listOf("01-broken.png", "02-page.png")
        else listOf("01-page.png", "02-page.png")
        return MangaBook(
            file = file,
            title = "Adaptive fixture",
            chapter = "Chapter 1",
            pageEntries = entries,
            lastPageIndex = 0,
        )
    }

    private fun writeArchive(file: File, includeBrokenPage: Boolean) {
        file.delete()
        val longPage = longPagePng(Color.RED, Color.BLUE)
        ZipOutputStream(file.outputStream()).use { zip ->
            if (includeBrokenPage) {
                zip.putNextEntry(ZipEntry("01-broken.png"))
                zip.write("not a PNG".toByteArray())
                zip.closeEntry()
            } else {
                zip.putNextEntry(ZipEntry("01-page.png"))
                zip.write(longPage)
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("02-page.png"))
            zip.write(longPagePng(Color.GREEN, Color.YELLOW))
            zip.closeEntry()
        }
    }

    private fun writeReadableArchive(file: File) {
        file.delete()
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("01-page.png"))
            zip.write(readableLandscapePng(Color.RED, Color.BLUE))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("02-page.png"))
            zip.write(readableLandscapePng(Color.GREEN, Color.YELLOW))
            zip.closeEntry()
        }
    }

    /** A real 1200x600 wide PNG should remain a single whole-page slice. */
    private fun readableLandscapePng(left: Int, right: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(1200, 600, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(left)
            drawRect(600f, 0f, 1200f, 600f, android.graphics.Paint().apply { color = right })
        }
        return ByteArrayOutputStream().also {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            bitmap.recycle()
        }.toByteArray()
    }

    /** A real 1200x6000 PNG produces three legacy bands in a landscape phone viewport. */
    private fun longPagePng(top: Int, bottom: Int): ByteArray {
        val bitmap = Bitmap.createBitmap(1200, 6000, Bitmap.Config.ARGB_8888)
        Canvas(bitmap).apply {
            drawColor(top)
            drawRect(0f, 3000f, 1200f, 6000f, android.graphics.Paint().apply { color = bottom })
        }
        return ByteArrayOutputStream().also {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            bitmap.recycle()
        }.toByteArray()
    }
}

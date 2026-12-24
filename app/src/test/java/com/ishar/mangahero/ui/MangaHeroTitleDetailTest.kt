package com.ishar.mangahero.ui

import android.content.Context
import android.os.Looper
import android.content.ContentProvider
import android.content.pm.ProviderInfo
import android.provider.DocumentsContract
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.graphics.luminance
import androidx.test.core.app.ApplicationProvider
import com.ishar.mangahero.MainActivity
import com.ishar.mangahero.data.MangaRepository
import com.ishar.mangahero.data.MangaCategory
import com.ishar.mangahero.data.PixelRegionDecoderShadow
import com.ishar.mangahero.data.TestDocumentsProvider
import com.ishar.mangahero.data.groupMangaBooks
import java.io.File
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.rules.TestName
import org.junit.rules.TestRule
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowContentResolver

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [PixelRegionDecoderShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MangaHeroTitleDetailTest {
    private val activityRule = createAndroidComposeRule<MainActivity>()
    private val testName = TestName()

    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(testName)
        .around(TitleDetailLibraryFixtureRule(
            chapters = listOf(1, 3),
            includeTwoPageChapterOne = {
                testName.methodName in setOf(
                    "continueLabelUsesHighestReadChapterButResumesSavedChapterPageAndSlice",
                    "openingChapterRowResumesItsLatestSavedPage"
                )
            }
        ))
        .around(activityRule)

    @Test
    fun titleDetailShowsGapNoticeForMissingChapter() {
        openTitleDetail()

        activityRule.onNodeWithText("Missing chapters · tap to jump").assertExists()
        activityRule.onNode(
            hasText("No imported whole-number chapters for 2.", substring = true)
        ).assertExists()
    }

    @Test
    fun titleDetailGapNoticeDisappearsWhenChaptersAreContiguous() {
        resetLibraryTo(listOf(1, 2, 3))
        openTitleDetail()

        activityRule.onNodeWithText("Missing chapters · tap to jump").assertDoesNotExist()
        activityRule.onNode(
            hasText("No imported whole-number chapters for", substring = true)
        ).assertDoesNotExist()
    }

    @Test
    fun titleDetailRefreshRemovesGapNoticeAfterMissingChapterIsImported() {
        openTitleDetail()
        activityRule.onNodeWithText("Missing chapters · tap to jump").assertExists()

        writeChapter(2)
        activityRule.onNodeWithContentDescription("Back to Library").performClick()
        activityRule.onNodeWithContentDescription("Refresh Library").performClick()
        waitFor {
            activityRule.onNodeWithContentDescription("Refresh Library").assertIsEnabled()
            check(File(ApplicationProvider.getApplicationContext<Context>().filesDir, "manga-library/Gap Series Chapter 2.cbz").exists())
        }
        org.junit.Assert.assertFalse(TitleDetailLibraryFixtureRule.source.exists())
        activityRule.activityRule.scenario.recreate()
        openTitleDetail()

        activityRule.onNodeWithText("Missing chapters · tap to jump").assertDoesNotExist()
    }

    @Test
    fun missingChaptersPageShowsEveryRangeOnceAndOpensTitleDetailReadOnly() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = MangaRepository(context)
        listOf(6, 8).forEach { chapter ->
            writeCbz(File(context.filesDir, "manga-library/Gap Series Chapter $chapter.cbz"))
        }
        listOf("No Gaps Chapter 1.cbz", "No Gaps Chapter 2.cbz").forEach { name ->
            writeCbz(File(context.filesDir, "manga-library/$name"))
        }
        repository.listBooks()
        activityRule.activityRule.scenario.recreate()
        val gapSeries = groupMangaBooks(repository.listBooks()).single { it.title == "Gap Series" }
        assertEquals(
            setOf("Chapter 1", "Chapter 3", "Chapter 6", "Chapter 8"),
            gapSeries.allChapters.map { it.chapter }.toSet()
        )
        val filesBefore = repository.listBooks().associate { it.file.name to it.file.readBytes().contentHashCode() }

        activityRule.onNodeWithContentDescription("Home options menu").performClick()
        activityRule.onNodeWithContentDescription("Open missing chapters").performClick()
        activityRule.onNodeWithText("Missing Chapters").assertExists()
        val gapPrefix = "Missing chapters for Gap Series"
        activityRule.onAllNodesWithContentDescription(gapPrefix, substring = true).assertCountEquals(1)
        val gapRow = activityRule.onNode(hasContentDescription(gapPrefix, substring = true))
        val gapDescription = gapRow.fetchSemanticsNode().config[SemanticsProperties.ContentDescription]
        assertEquals(listOf("Missing chapters for Gap Series: 2, 4–5, 7"), gapDescription)
        activityRule.onAllNodesWithContentDescription("Missing chapters for No Gaps", substring = true).assertCountEquals(0)

        gapRow.performClick()
        activityRule.onNodeWithContentDescription("Back to Library").assertExists()
        activityRule.onNodeWithText("Missing chapters · tap to jump").assertExists()

        assertEquals(filesBefore, repository.listBooks().associate { it.file.name to it.file.readBytes().contentHashCode() })
        assertEquals(
            null,
            repository.titleProgress(groupMangaBooks(repository.listBooks()).single { it.title == "Gap Series" })
        )
    }

    @Test
    fun missingChaptersPageShowsEmptyStateForContiguousChapters() {
        resetLibraryTo(listOf(1, 2, 3))

        activityRule.onNodeWithContentDescription("Home options menu").performClick()
        activityRule.onNodeWithContentDescription("Open missing chapters").performClick()

        activityRule.onNodeWithText("No missing chapters found.").assertExists()
    }

    @Test
    fun missingChaptersPageRespectsNsfwFilterWithoutDeletingFiles() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = MangaRepository(context)
        val series = groupMangaBooks(repository.listBooks()).single()
        repository.saveCategory(series, MangaCategory.Doujin)
        val filesBefore = repository.listBooks().associate { it.file.name to it.file.readBytes().contentHashCode() }

        activityRule.onNodeWithContentDescription("Home options menu").performClick()
        if (pollComposeAssertion { activityRule.onNodeWithContentDescription("Hide NSFW categories: On").assertExists() }) {
            activityRule.onNodeWithContentDescription("Hide NSFW categories: On").performClick()
        } else {
            activityRule.onNodeWithContentDescription("Home options menu").performClick()
        }
        activityRule.onNodeWithContentDescription("Home options menu").performClick()
        activityRule.onNodeWithContentDescription("Hide NSFW categories: Off").performClick()
        activityRule.onNodeWithContentDescription("Home options menu").performClick()
        activityRule.onNodeWithContentDescription("Open missing chapters").performClick()
        activityRule.onNodeWithText("No missing chapters found.").assertExists()
        activityRule.onNodeWithContentDescription("Back to Home").performClick()

        activityRule.onNodeWithContentDescription("Home options menu").performClick()
        activityRule.onNodeWithContentDescription("Hide NSFW categories: On").performClick()
        activityRule.onNodeWithContentDescription("Home options menu").performClick()
        activityRule.onNodeWithContentDescription("Open missing chapters").performClick()
        activityRule.onNode(hasContentDescription("Missing chapters for Gap Series", substring = true)).assertExists()

        assertEquals(MangaCategory.Doujin, repository.categoryFor(series))
        assertEquals(filesBefore, repository.listBooks().associate { it.file.name to it.file.readBytes().contentHashCode() })
    }

    @Test
    fun savedChapterShowsResumeLabelAndOpensThatChapter() {
        val repository = MangaRepository(ApplicationProvider.getApplicationContext())
        val savedChapter = repository.listBooks().single { it.chapter == "Chapter 3" }
        repository.saveTitleProgress(savedChapter, pageIndex = 0, sliceIndex = 0)

        openTitleDetail()

        activityRule.onNodeWithText("Continue · Chapter 3").assertExists()
        activityRule.onNodeWithContentDescription("Continue reading Chapter 3")
            .assertExists()
            .performClick()
        activityRule.waitUntil(10_000) {
            pollComposeAssertion {
                activityRule.onNodeWithContentDescription("Page 1, 1 bands").assertExists()
            }
        }
        pressBackFromReader()
    }

    @Test
    fun continueAndSortAreAdjacentHighContrastActionsWhenProgressExists() {
        val repository = MangaRepository(ApplicationProvider.getApplicationContext())
        val savedChapter = repository.listBooks().single { it.chapter == "Chapter 3" }
        repository.saveTitleProgress(savedChapter, pageIndex = 0, sliceIndex = 0)
        openTitleDetail()

        val continueAction = activityRule.onNodeWithContentDescription("Continue reading Chapter 3")
        val sortAction = activityRule.onNodeWithContentDescription("Sort chapters: Chapter number (ascending)")
        val continueBounds = continueAction.getUnclippedBoundsInRoot()
        val sortBounds = sortAction.getUnclippedBoundsInRoot()
        assertTrue("Continue should appear immediately before chapter sort", continueBounds.right <= sortBounds.left + 1.dp)
        activityRule.onNodeWithText("Continue · Chapter 3").assertExists()
        assertNotEquals("Continue and Sort need visually distinct button backgrounds", TitleContinueSurface, TitleChapterSortSurface)
        val contrastRatio = (maxOf(TitleContinueSurface.luminance(), TitleChapterSortSurface.luminance()) + 0.05f) /
            (minOf(TitleContinueSurface.luminance(), TitleChapterSortSurface.luminance()) + 0.05f)
        assertTrue("Continue and Sort surfaces should remain visually distinct", contrastRatio >= 3f)
    }

    @Test
    fun titleOverflowHasFourLabeledIconActionsAndKeepsRemovalLast() {
        openTitleDetail()
        activityRule.onNodeWithContentDescription("More actions for Gap Series").performClick()

        val labels = listOf("Rename title", "Edit category", "Move earlier chapters", "Remove from Library")
        labels.forEach { activityRule.onNodeWithText(it).assertExists() }
        activityRule.onNodeWithText("Undo merge · split back").assertDoesNotExist()
        listOf("rename", "category", "keep-earlier", "remove-library").forEach { action ->
            activityRule.onNodeWithTag("title-action-icon-$action", useUnmergedTree = true).assertExists()
        }

        val actionTops = labels.map { activityRule.onNodeWithText(it).getUnclippedBoundsInRoot().top }
        assertTrue("Rename and category edits must come before destructive actions: $actionTops", actionTops[0] < actionTops[1])
        assertTrue("Move earlier chapters should be near the bottom", actionTops[1] < actionTops[2])
        assertTrue("Remove from Library should be the final action", actionTops[2] < actionTops[3])
    }

    @Test
    fun continueLabelUsesHighestReadChapterButResumesSavedChapterPageAndSlice() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = MangaRepository(context)
        val books = repository.listBooks()
        val resumeChapter = books.single { it.chapter == "Chapter 1" }
        val highestReadChapter = books.single { it.chapter == "Chapter 3" }
        val series = com.ishar.mangahero.data.groupMangaBooks(books).single()
        repository.recordChapterRead(resumeChapter, timestamp = 200L)
        repository.recordChapterRead(highestReadChapter, timestamp = 100L)
        repository.saveTitleProgress(resumeChapter, pageIndex = 1, sliceIndex = 2)

        openTitleDetail()

        activityRule.onNodeWithContentDescription("Continue reading Chapter 3")
            .assertExists()
            .performClick()
        activityRule.waitUntil(10_000) {
            pollComposeAssertion { activityRule.onNodeWithText("2 / 2", substring = true).assertExists() }
        }
        activityRule.onNodeWithText("Chapter 1", substring = true).assertExists()
        val resumed = repository.titleProgress(series)!!
        org.junit.Assert.assertEquals(resumeChapter.file.name, resumed.book.file.name)
        org.junit.Assert.assertEquals(1, resumed.pageIndex)
        org.junit.Assert.assertEquals(2, resumed.sliceIndex)
        pressBackFromReader()
    }

    @Test
    fun openingChapterRowResumesItsLatestSavedPage() {
        val repository = MangaRepository(ApplicationProvider.getApplicationContext())
        val chapter = repository.listBooks().single { it.chapter == "Chapter 1" }
        repository.saveTitleProgress(chapter, pageIndex = 1, sliceIndex = 0)

        openTitleDetail()
        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Chapter 1"))
        activityRule.onNodeWithText("Chapter 1").performClick()
        waitFor { activityRule.onNodeWithText("2 / 2", substring = true).assertExists() }

        assertEquals(chapter.file.name, repository.titleProgress(groupMangaBooks(repository.listBooks()).single())!!.book.file.name)
        assertEquals(1, repository.chapterReadingProgress(chapter)?.pageIndex)
        pressBackFromReader()
    }

    @Test
    fun titleDetailNoLongerExposesColorClassificationOrPicker() {
        openTitleDetail()

        activityRule.onNode(hasContentDescription("Title color:", substring = true)).assertDoesNotExist()
        activityRule.onNodeWithText("Full color").assertDoesNotExist()
        activityRule.onNodeWithText("Non-full color").assertDoesNotExist()
    }

    @Test
    fun homeSearchFindsChapterNumbersAsTheUserTypes() {
        activityRule.onNodeWithContentDescription("Search Home").performClick()
        activityRule.onNodeWithContentDescription("Search titles, providers or chapter numbers")
            .performTextInput("Chapter 3")

        waitFor {
            activityRule.onNodeWithText("Gap Series").assertExists()
            activityRule.onNodeWithText("Results · 1 titles").assertExists()
        }
    }

    @Test
    fun returningFromSearchResultRestoresQueryAndTitleResults() {
        activityRule.onNodeWithContentDescription("Search Home").performClick()
        activityRule.onNodeWithContentDescription("Search titles, providers or chapter numbers")
            .performTextInput("Gap Series")
        activityRule.onNodeWithContentDescription("Open Gap Series").performClick()
        activityRule.onNodeWithContentDescription("Back to Library").performClick()

        activityRule.onNodeWithText("Results · 1 titles").assertExists()
        activityRule.onNodeWithContentDescription("Open Gap Series").assertExists()
        activityRule.onNodeWithContentDescription("Search titles, providers or chapter numbers")
            .assertExists()
    }

    @Test
    fun returningFromLibrarySearchResultRestoresQueryAndTitleResults() {
        activityRule.onNodeWithText("Library").performClick()
        activityRule.onNodeWithContentDescription("Search Library").performClick()
        activityRule.onNodeWithContentDescription("Search titles, providers or chapter numbers")
            .performTextInput("Gap Series")
        activityRule.onNodeWithContentDescription("Open Gap Series").performClick()
        activityRule.onNodeWithContentDescription("Back to Library").performClick()

        activityRule.onNodeWithText("Results · 1 titles").assertExists()
        activityRule.onNodeWithContentDescription("Open Gap Series").assertExists()
        activityRule.onNodeWithContentDescription("Search titles, providers or chapter numbers")
            .assertExists()
    }

    @Test
    fun unreadHomeSearchResultShowsZeroProgressBadge() {
        activityRule.onNodeWithContentDescription("Search Home").performClick()
        activityRule.onNodeWithContentDescription("Search titles, providers or chapter numbers")
            .performTextInput("Gap Series")

        val badgeDescription = "Reading progress 0 · never opened"
        activityRule.waitUntil(5_000) {
            pollComposeAssertion { activityRule.onNodeWithContentDescription(badgeDescription).assertExists() }
        }
        activityRule.onNodeWithContentDescription(badgeDescription).assertExists()
        activityRule.onNodeWithText("%", substring = true).assertDoesNotExist()
        activityRule.onNodeWithText("Provider").assertExists()
    }

    @Test
    fun unopenedCategoryFilterUsesExplicitOpenHistory() {
        val repository = MangaRepository(ApplicationProvider.getApplicationContext())
        repository.recordChapterRead(repository.listCachedBooks().first(), timestamp = 1L)

        activityRule.onNodeWithText("Library").performClick()
        activityRule.onNodeWithContentDescription("Open Manga titles").performClick()
        activityRule.onNodeWithContentDescription("Filter titles: All titles").performClick()
        activityRule.onNodeWithText("Unopened titles").performClick()

        activityRule.onNodeWithText("No unopened titles in this category.").assertExists()
        activityRule.onNodeWithContentDescription("Open Gap Series").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Back to Library").performClick()
        activityRule.onNode(hasContentDescription("Filter titles:", substring = true)).assertDoesNotExist()
    }

    @Test
    fun homeDoesNotExposeSortOrFilterControls() {
        activityRule.onNodeWithContentDescription("Sort titles: Newest import first").assertDoesNotExist()
        activityRule.onNode(hasContentDescription("Filter titles:", substring = true)).assertDoesNotExist()
    }

    @Test
    fun titleDetailHasNoCoverImagesAndKeepsTheTitleVisible() {
        openTitleDetail()

        activityRule.onNodeWithText("Gap Series").assertExists()
        activityRule.onNode(hasContentDescription("Cover of", substring = true)).assertDoesNotExist()
        activityRule.onNodeWithText("Provider").assertExists()
        val series = groupMangaBooks(MangaRepository(ApplicationProvider.getApplicationContext()).listCachedBooks()).single()
        val detailMetadata = "Provider · ${MangaRepository(ApplicationProvider.getApplicationContext()).categoryFor(series).displayName}"
        activityRule.onNodeWithContentDescription(detailMetadata).assertExists()
        activityRule.onNodeWithText("Notes").assertDoesNotExist()
        activityRule.onNodeWithText("Bookmark").assertDoesNotExist()
        activityRule.onNodeWithText("Read next").assertDoesNotExist()
    }

    @Test
    fun chapterRowsDoNotShowIndividualReadingProgress() {
        openTitleDetail()

        activityRule.onNodeWithText("% read", substring = true).assertDoesNotExist()
        activityRule.onAllNodes(hasText("pages", substring = true)).assertCountEquals(2)
    }

    @Test
    fun failedChapterLoadOffersRetryAndKeepsTheLibraryCbz() {
        openTitleDetail()
        val cbz = File(ApplicationProvider.getApplicationContext<Context>().filesDir, "manga-library/Gap Series Chapter 1.cbz")
        cbz.writeText("not a CBZ archive")

        activityRule.onNodeWithText("Chapter 1").performClick()
        waitFor { activityRule.onNodeWithText("Retry").assertExists() }
        assertTrue(cbz.isFile)

        activityRule.onNodeWithText("Retry").performClick()
        waitFor { activityRule.onNodeWithText("Retry").assertExists() }
        assertTrue(cbz.isFile)
    }

    @Test
    fun chapterNameAndNumberAreNotDisplayedTwice() {
        val book = MangaRepository(ApplicationProvider.getApplicationContext()).listBooks().first()

        assertEquals("Chapter 22.1", formatChapterDisplayName(book.copy(
            chapter = "Chapter 22.1",
            chapterName = "Chapter 22.1",
            chapterNumber = "22.1"
        )))
        assertEquals("Chapter 22.1", formatChapterDisplayName(book.copy(
            chapter = "Chapter 22.1",
            chapterName = "Chapter",
            chapterNumber = "22.1"
        )))
        assertEquals("One Piece 22.1", formatChapterDisplayName(book.copy(
            chapter = "One Piece 22.1",
            chapterName = "One Piece",
            chapterNumber = "22.1"
        )))
    }

    @Test
    fun colorizeFlowAndGlobalReferenceSelectorAreAbsent() {
        activityRule.onNodeWithText("Palette reference").assertDoesNotExist()
        openTitleDetail()
        activityRule.onNodeWithText("Colorize").assertDoesNotExist()
        activityRule.onNodeWithText("Offline AI colorization").assertDoesNotExist()
    }

    @Test
    fun deletingChapterCanBeCancelledWithoutRemovingItsRow() {
        openTitleDetail()
        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Chapter 1"))

        activityRule.onNodeWithContentDescription("More actions for Chapter 1").performClick()
        activityRule.onNodeWithText("Delete Library copy").performClick()
        activityRule.onNodeWithText("Delete Chapter 1?").assertExists()
        activityRule.onNodeWithText("Cancel").performClick()

        activityRule.onNodeWithText("Chapter 1").assertExists()
        activityRule.onNodeWithContentDescription("More actions for Chapter 1").assertExists()
    }

    @Test
    fun confirmingDeleteRemovesTheLastChapterFromTitleDetail() {
        resetLibraryTo(listOf(1))
        openTitleDetail()
        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Chapter 1"))

        activityRule.onNodeWithContentDescription("More actions for Chapter 1").performClick()
        activityRule.onNodeWithText("Delete Library copy").performClick()
        activityRule.onNodeWithText("Delete Chapter 1?").assertExists()
        activityRule.onNodeWithText("Delete permanently").performClick()

        activityRule.waitUntil(5_000) {
            pollComposeAssertion {
                activityRule.onNodeWithText("Chapter 1").assertDoesNotExist()
                activityRule.onNodeWithContentDescription("Open Gap Series").assertDoesNotExist()
            }
        }
    }

    @Test
    fun titleDetailSortMenuSwitchesBetweenNumberAndNewestImportDate() {
        openTitleDetail()

        activityRule.onNodeWithContentDescription("Sort chapters: Chapter number (ascending)").performClick()
        activityRule.onNodeWithText("Import date (newest first)").assertExists().performClick()
        activityRule.onNodeWithContentDescription("Sort chapters: Import date (newest first)").assertExists()

        activityRule.onNodeWithContentDescription("Sort chapters: Import date (newest first)").performClick()
        activityRule.onNodeWithText("Chapter number (ascending)").performClick()
        activityRule.onNodeWithContentDescription("Sort chapters: Chapter number (ascending)").assertExists()
    }

    @Test
    fun multiSelectShowsCountAndCanCancelWithoutDeleting() {
        openTitleDetail()

        activityRule.onNodeWithText("Long-press a chapter to select").assertDoesNotExist()
        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Chapter 1"))
        activityRule.onNodeWithText("Chapter 1").performTouchInput { longClick() }
        activityRule.onNodeWithText("1 selected").assertExists()
        activityRule.onNodeWithContentDescription("Delete selected chapters").performClick()
        activityRule.onNodeWithText("Delete 1 selected chapters?").assertExists()
        activityRule.onNodeWithText("Cancel").performClick()
        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Chapter 1"))
        activityRule.onNodeWithText("Chapter 1").assertExists()
        activityRule.onNodeWithContentDescription("Finish chapter selection").assertExists()
    }

    @Test
    fun bulkDeleteRemovesOnlySelectedLibraryCopyAndLeavesOriginalSourceFile() {
        val original = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "bulk-original-source.cbz")
        writeCbz(original)
        val originalBefore = original.readBytes()
        openTitleDetail()

        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Chapter 1"))
        activityRule.onNodeWithText("Chapter 1").performTouchInput { longClick() }
        activityRule.onNodeWithContentDescription("Delete selected chapters").performClick()
        activityRule.onNodeWithText("Delete 1 permanently").performClick()

        activityRule.waitUntil(5_000) {
            pollComposeAssertion {
                activityRule.onNodeWithText("Chapter 1").assertDoesNotExist()
                activityRule.onNodeWithText("Chapter 3").assertExists()
            }
        }
        org.junit.Assert.assertTrue(original.exists())
        org.junit.Assert.assertArrayEquals(originalBefore, original.readBytes())
    }

    @Test
    fun keepCurrentAndNewerConfirmsOnlyEarlierNumberedChapterIsRemovedPermanently() {
        val original = File(ApplicationProvider.getApplicationContext<Context>().cacheDir, "keep-highest-original-source.cbz")
        writeCbz(original)
        val originalBefore = original.readBytes()
        val repository = MangaRepository(ApplicationProvider.getApplicationContext())
        repository.saveTitleProgress(repository.listBooks().single { it.chapter == "Chapter 3" }, pageIndex = 0)
        openTitleDetail()

        activityRule.onNodeWithContentDescription("More actions for Gap Series").performClick()
        activityRule.onNodeWithText("Move earlier chapters").performClick()
        activityRule.onNodeWithText("Remove earlier chapters permanently?").assertExists()
        activityRule.onNode(hasText("below Chapter 3", substring = true)).assertExists()
        activityRule.onNodeWithText("Remove earlier chapters").performClick()

        activityRule.waitUntil(5_000) {
            pollComposeAssertion {
                activityRule.onNodeWithText("Chapter 1").assertDoesNotExist()
                activityRule.onNodeWithText("Chapter 3").assertExists()
            }
        }
        org.junit.Assert.assertTrue(original.exists())
        org.junit.Assert.assertArrayEquals(originalBefore, original.readBytes())
    }

    @Test
    fun removeTitleRemovesOnlyLibraryCopiesAndReturnsToOriginatingHome() {
        openTitleDetail()
        val original = File(
            TitleDetailLibraryFixtureRule.sourceRoot,
            "Provider/Gap Series/Gap Series Chapter 1.cbz"
        )
        writeCbz(original)
        val originalBefore = original.readBytes()

        activityRule.onNodeWithContentDescription("More actions for Gap Series").performClick()
        activityRule.onNodeWithText("Remove from Library").performClick()
        activityRule.onNodeWithText("Remove Gap Series from Library?").assertExists()
        activityRule.onNodeWithText("Remove permanently").performClick()

        activityRule.waitUntil(5_000) {
            pollComposeAssertion {
                activityRule.onNodeWithContentDescription("Home options menu").assertExists()
                activityRule.onNode(hasContentDescription("Open Gap Series", substring = true)).assertDoesNotExist()
            }
        }
        org.junit.Assert.assertTrue(original.exists())
        org.junit.Assert.assertArrayEquals(originalBefore, original.readBytes())
        org.junit.Assert.assertTrue(File(ApplicationProvider.getApplicationContext<Context>().filesDir, "manga-library").listFiles().orEmpty().isEmpty())
    }

    @Test
    fun removingTitlePermanentlyClearsSavedProgressAndHomeHasNoRestoreMenu() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = MangaRepository(context)
        val series = groupMangaBooks(repository.listBooks()).single()
        openTitleDetail()
        repository.saveCategory(series, MangaCategory.Manhwa)
        repository.saveTitleProgress(series.allChapters.single { it.chapter == "Chapter 1" }, pageIndex = 0)
        val original = File(
            TitleDetailLibraryFixtureRule.sourceRoot,
            "Provider/Gap Series/Gap Series Chapter 1.cbz"
        )
        writeCbz(original)
        val originalBefore = original.readBytes()
        activityRule.onNodeWithContentDescription("More actions for Gap Series").performClick()
        activityRule.onNodeWithText("Remove from Library").performClick()
        activityRule.onNodeWithText("Remove permanently").performClick()
        activityRule.waitUntil(5_000) {
            repository.listBooks().isEmpty() && pollComposeAssertion {
                activityRule.onNodeWithContentDescription("Home options menu").assertExists()
                activityRule.onNode(hasContentDescription("Open Gap Series", substring = true)).assertDoesNotExist()
            }
        }

        activityRule.onNodeWithContentDescription("Home options menu").performClick()
        activityRule.onNodeWithContentDescription("Open Recycle Bin").assertDoesNotExist()
        activityRule.onNodeWithText("Recycle Bin").assertDoesNotExist()
        assertNull(repository.titleProgress(series))
        assertTrue(repository.listBooks().isEmpty())
        assertTrue(original.exists())
        assertArrayEquals(originalBefore, original.readBytes())
    }

    @Test
    fun resetProgressRequiresConfirmationAndKeepsHistoryCategoryAndCbzFiles() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = MangaRepository(context)
        val series = groupMangaBooks(repository.listBooks()).single()
        val latest = series.allChapters.single { it.chapter == "Chapter 3" }
        val libraryBytes = series.allChapters.map { it.file.readBytes().toList() }
        val originalSource = File(
            TitleDetailLibraryFixtureRule.sourceRoot,
            "Provider/Gap Series/Gap Series Chapter 3.cbz"
        )
        writeCbz(originalSource)
        val sourceBytes = originalSource.readBytes().toList()
        repository.saveCategory(series, MangaCategory.Manhwa)
        repository.recordChapterRead(latest, timestamp = 12_345L)
        repository.saveTitleProgress(latest, pageIndex = 0, sliceIndex = 1)

        openTitleDetail()
        activityRule.onNodeWithContentDescription("More actions for Gap Series").performClick()
        activityRule.onNodeWithText("Reset progress").performClick()
        activityRule.onNodeWithText("Reset progress for Gap Series?").assertExists()
        activityRule.onNodeWithText("Cancel").performClick()
        assertEquals(latest.file.name, repository.titleProgress(series)?.book?.file?.name)
        assertEquals(1, repository.titleProgress(series)?.sliceIndex)

        activityRule.onNodeWithContentDescription("More actions for Gap Series").performClick()
        activityRule.onNodeWithText("Reset progress").performClick()
        activityRule.onNodeWithText("Reset progress for Gap Series?").assertExists()
        activityRule.onNodeWithText("Reset progress").performClick()

        waitFor {
            assertNull(repository.titleProgress(series))
            activityRule.onNodeWithContentDescription("Start reading Chapter 1").assertExists()
        }
        assertTrue(repository.hasTitleBeenOpened(series))
        assertEquals(12_345L, repository.recentChaptersForSeries(listOf(series)).single().lastReadAt)
        assertEquals(MangaCategory.Manhwa, repository.categoryFor(series))
        assertEquals(libraryBytes, series.allChapters.map { it.file.readBytes().toList() })
        assertEquals(sourceBytes, originalSource.readBytes().toList())

        activityRule.onNodeWithContentDescription("More actions for Gap Series").performClick()
        activityRule.onNodeWithText("Reset progress").assertDoesNotExist()
    }

    @Test
    fun titleDetailFavoriteStarTogglesPersistedStateWithAccessibleLabels() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val features = com.ishar.mangahero.data.LocalUserFeatures(context)
        features.setFavorite("title:gap series", false)
        openTitleDetail()

        val addFavorite = activityRule.onNodeWithContentDescription("Add Gap Series to Favorites").assertExists()
        assertEquals("Not a favorite", addFavorite.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        addFavorite.performClick()
        assertTrue(features.getFavoriteTitleIds().contains("title:gap series"))
        val removeFavorite = activityRule.onNodeWithContentDescription("Remove Gap Series from Favorites").assertExists()
        assertEquals("Favorite", removeFavorite.fetchSemanticsNode().config[SemanticsProperties.StateDescription])
        removeFavorite.performClick()
        org.junit.Assert.assertFalse(features.getFavoriteTitleIds().contains("title:gap series"))
    }

    @Test
    fun noProgressShowsStartReadingAndOpensFirstChapterFromBeginning() {
        val repository = MangaRepository(ApplicationProvider.getApplicationContext<Context>())
        openTitleDetail()

        activityRule.onNodeWithContentDescription("Continue reading Chapter 3").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Sort chapters: Chapter number (ascending)").performClick()
        activityRule.onNodeWithText("Import date (newest first)").performClick()
        activityRule.onNodeWithContentDescription("Start reading Chapter 1").assertExists().performClick()
        activityRule.waitUntil(5_000) {
            val progress = repository.titleProgress(groupMangaBooks(repository.listBooks()).single())
            progress?.book?.chapter == "Chapter 1" && progress.pageIndex == 0
        }
        pressBackFromReader()
    }

    private fun pressBackFromReader() {
        activityRule.activityRule.scenario.onActivity { activity ->
            activity.onBackPressedDispatcher.onBackPressed()
        }
    }

    private fun openTitleDetail() {
        if (pollComposeAssertion { activityRule.onNodeWithContentDescription("Close search").assertExists() }) {
            activityRule.onNodeWithContentDescription("Close search").performClick()
        }
        activityRule.onNodeWithContentDescription("Search Home").performClick()
        activityRule.onNodeWithContentDescription("Search titles, providers or chapter numbers")
            .performTextInput("Gap Series")
        val result = hasContentDescription("Open Gap Series", substring = true).and(hasClickAction())
        activityRule.waitUntil(5_000) {
            pollComposeAssertion { activityRule.onNode(result).assertExists() }
        }
        activityRule.onNode(result).performClick()
        waitFor { activityRule.onNodeWithContentDescription("Back to Library").assertExists() }
    }

    private fun resetLibraryTo(chapters: List<Int>) {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val directory = File(context.filesDir, "manga-library")
        directory.deleteRecursively()
        chapters.forEach { chapter -> writeCbz(File(directory, "Gap Series Chapter $chapter.cbz")) }
        File(context.filesDir, "manga-library-index-v1").deleteRecursively()
        MangaRepository(context).listBooks()
        activityRule.activityRule.scenario.recreate()
    }

    private fun writeChapter(chapter: Int) {
        writeCbz(
            File(
                TitleDetailLibraryFixtureRule.sourceRoot,
                "Provider/Gap Series/Gap Series Chapter $chapter.cbz"
            )
        )
    }

    private fun waitFor(timeoutMillis: Long = 5_000, assertion: () -> Unit) {
        val autoAdvance = activityRule.mainClock.autoAdvance
        activityRule.mainClock.autoAdvance = false
        try {
            activityRule.waitUntil(timeoutMillis) {
                activityRule.mainClock.advanceTimeByFrame()
                shadowOf(Looper.getMainLooper()).idle()
                pollComposeAssertion { assertion() }
            }
        } finally {
            activityRule.mainClock.autoAdvance = autoAdvance
        }
    }

    private fun writeCbz(file: File) {
        file.parentFile?.mkdirs()
        ZipOutputStream(file.outputStream()).use { zip ->
            zip.putNextEntry(ZipEntry("page.png"))
            zip.write(ONE_PIXEL_PNG)
            zip.closeEntry()
        }
    }

    private companion object {
        val ONE_PIXEL_PNG: ByteArray = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
        )
    }
}

private class TitleDetailLibraryFixtureRule(
    private val chapters: List<Int>,
    private val includeTwoPageChapterOne: () -> Boolean
) : ExternalResource() {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val libraryDirectory get() = File(context.filesDir, "manga-library")

    override fun before() {
        libraryDirectory.deleteRecursively()
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
        sourceRoot = File(context.cacheDir, "title-gap-source").apply {
            deleteRecursively()
            mkdirs()
        }
        TestDocumentsProvider.root = sourceRoot
        TestDocumentsProvider.denyDeletion = false
        val provider: ContentProvider = TestDocumentsProvider()
        provider.attachInfo(context, ProviderInfo().apply {
            authority = TestDocumentsProvider.AUTHORITY
            exported = true
            grantUriPermissions = true
        })
        ShadowContentResolver.registerProviderInternal(TestDocumentsProvider.AUTHORITY, provider)
        MangaRepository(context).setImportFolder(
            DocumentsContract.buildTreeDocumentUri(TestDocumentsProvider.AUTHORITY, "root")
        )
        chapters.forEach { chapter ->
            val file = File(libraryDirectory, "Gap Series Chapter $chapter.cbz")
            file.parentFile?.mkdirs()
            ZipOutputStream(file.outputStream()).use { zip ->
                val pages = if (chapter == 1 && includeTwoPageChapterOne()) {
                    listOf("page-1.png", "page-2.png")
                } else {
                    listOf("page.png")
                }
                pages.forEach { name ->
                    zip.putNextEntry(ZipEntry(name))
                    zip.write(ONE_PIXEL_PNG)
                    zip.closeEntry()
                }
            }
        }
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().apply {
            chapters.forEach { chapter ->
                putString("source-provider:Gap Series Chapter $chapter.cbz", "Provider")
            }
        }.commit()
        MangaRepository(context).listBooks()
    }

    override fun after() {
        sourceRoot.deleteRecursively()
        libraryDirectory.deleteRecursively()
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
    }

    companion object {
        lateinit var sourceRoot: File
        val source: File
            get() = File(sourceRoot, "Provider/Gap Series/Gap Series Chapter 2.cbz")

        val ONE_PIXEL_PNG: ByteArray = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
        )
    }
}

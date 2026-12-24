package com.ishar.mangahero.ui

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.core.app.ApplicationProvider
import com.ishar.mangahero.MainActivity
import com.ishar.mangahero.data.MangaRepository
import com.ishar.mangahero.data.MangaCategory
import com.ishar.mangahero.data.LocalUserFeatures
import com.ishar.mangahero.data.groupMangaBooks
import java.io.File
import java.util.Base64
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Before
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MangaHeroNavigationTest {
    private val activityRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(LibraryFixtureRule(populate = false))
        .around(activityRule)

    @Before
    fun waitForStartupHistory() {
        activityRule.waitUntil(30_000) {
            pollComposeAssertion { activityRule.onNodeWithText("Nothing read yet").assertExists() }
        }
    }

    @Test
    fun emptyHomeHasNoFavoriteOrRecentImportShelves() {
        activityRule.onNodeWithContentDescription("Refresh Library").assertExists()
        activityRule.onNodeWithText("Pick up where you left off or search your shelf.").assertExists()
        activityRule.onNodeWithText("Recently imported  ›").assertDoesNotExist()
        activityRule.onNodeWithText("Favorite").assertDoesNotExist()
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithText("Your manga, organized").assertExists()
        activityRule.onNode(hasText("Home").and(hasClickAction())).performClick()
        activityRule.onNodeWithText("Manga Hero").assertExists()
    }

    @Test
    fun globalTopBarAppearsOnlyOnHomeAndManualUploadsAreAbsent() {
        activityRule.onNodeWithText("Manga Hero").assertExists()
        activityRule.onNodeWithText("Choose folder").assertExists()
        activityRule.onNodeWithText("Import manga file").assertDoesNotExist()

        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithText("Manga Hero").assertDoesNotExist()
        activityRule.onNodeWithText("Choose folder").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Open local tools and storage").assertDoesNotExist()

        activityRule.onNode(hasText("Home").and(hasClickAction())).performClick()
        activityRule.onNodeWithText("Manga Hero").assertExists()
    }

}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MangaHeroPopulatedNavigationTest {
    private val activityRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(LibraryFixtureRule(populate = true))
        .around(activityRule)

    @Before
    fun waitForStartupHistory() {
        activityRule.waitUntil(30_000) {
            pollComposeAssertion { activityRule.onNodeWithText("PICK UP WHERE YOU LEFT OFF").assertExists() }
        }
    }

    @Test
    fun homeRecentImportsRailOpensFullListPage() {
        val homeList = activityRule.onNode(hasScrollAction())
        activityRule.onNodeWithText("Recent imports").assertExists()
        activityRule.onNodeWithContentDescription("See all recent imports").assertExists()
        activityRule.onNode(hasText("Recent imports").and(hasClickAction())).assertDoesNotExist()
        listOf("Newest", "Featured", "Echo", "Delta", "Charlie", "Bravo", "Alpha").forEach { title ->
            homeList.performScrollToNode(hasContentDescription("Open $title"))
            activityRule.onNodeWithContentDescription("Open $title").assertExists()
        }
        activityRule.onNodeWithContentDescription("See all recent imports").performClick()
        activityRule.onNodeWithText("7 titles").assertExists()
        activityRule.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Open Alpha"))
        activityRule.onNodeWithContentDescription("Open Alpha").assertExists()
        activityRule.onNodeWithContentDescription("Back to Home").performClick()
        activityRule.onNodeWithText("Recent imports").assertExists()
        activityRule.onNodeWithContentDescription("See all recent imports").assertExists()
    }

    @Test
    fun expandingLibraryCategoryShowsAllTitlesInTitleOrderWithoutRecentPreview() {
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithContentDescription("Expand Manga titles").performClick()
        val list = activityRule.onNode(hasScrollAction())
        list.performScrollToNode(hasText("Alpha"))
        activityRule.onNodeWithText("Alpha").assertExists()
        list.performScrollToNode(hasText("Newest"))
        activityRule.onNodeWithText("Newest").assertExists()
        list.performScrollToNode(hasText("Echo"))
        activityRule.onNodeWithText("Echo").assertExists()
        activityRule.onNodeWithText("Showing 5 of 7 titles").assertDoesNotExist()
    }

    @Test
    fun categorySortKeepsAllTitlesAndOffersTheUnopenedFilter() {
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithContentDescription("Open Manga titles").performClick()

        activityRule.onNodeWithContentDescription("Reading progress 0 · never opened").assertExists()
        activityRule.onNodeWithContentDescription("Sort titles: Newest import first").performClick()
        activityRule.onNodeWithText("Title A–Z").performClick()
        activityRule.onNodeWithContentDescription("Sort titles: Title A–Z").assertExists()
        activityRule.onNodeWithContentDescription("Sort titles: Title A–Z").performClick()
        activityRule.onNodeWithText("Last opened").performClick()
        activityRule.onNodeWithContentDescription("Sort titles: Last opened").assertExists()
        activityRule.onNodeWithText("7 titles").assertExists()
        activityRule.onNodeWithContentDescription("Filter titles: All titles").assertExists()
        activityRule.onNodeWithContentDescription("Refresh Library").assertDoesNotExist()

        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Alpha"))
        activityRule.onNodeWithText("Alpha").assertExists()
    }

    @Test
    fun homeSearchFavoriteButtonPersistsAndLibraryFavoriteSectionCanOpenIt() {
        val features = LocalUserFeatures(ApplicationProvider.getApplicationContext<Context>())
        features.setFavorite("title:delta", false)

        activityRule.onNodeWithContentDescription("Search Home").performClick()
        activityRule.onNodeWithContentDescription("Search titles, providers or chapter numbers").performTextInput("Delta")
        val addFavorite = activityRule.onNodeWithContentDescription("Add Delta to Favorites").assertExists()
        org.junit.Assert.assertEquals(
            "Not a favorite",
            addFavorite.fetchSemanticsNode().config[SemanticsProperties.StateDescription]
        )
        addFavorite.performClick()
        org.junit.Assert.assertTrue(features.getFavoriteTitleIds().contains("title:delta"))
        activityRule.onNodeWithContentDescription("Remove Delta from Favorites").assertExists()
        activityRule.onNodeWithText("Favorite").assertDoesNotExist()
        activityRule.onNodeWithText("Recently imported  ›").assertDoesNotExist()

        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithContentDescription("Expand Favorite section").assertExists().performClick()
        activityRule.onNodeWithText("Delta").assertExists()
        activityRule.onNodeWithContentDescription("Remove Delta from Favorites").assertExists()
    }

    @Test
    fun legacyNsfwMetadataRemainsInNoCategoryAndIsBrowsableWithoutPrompt() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val file = File(context.filesDir, "manga-library/No category sample.cbz")
        val secondFile = File(context.filesDir, "manga-library/Another no category sample.cbz")
        writeCbz(file, genre = "Hentai")
        writeCbz(secondFile, genre = "Hentai")
        val repository = MangaRepository(context)
        val series = groupMangaBooks(repository.listBooks()).single { it.title == "No category sample" }
        org.junit.Assert.assertEquals(MangaCategory.NoCategory, repository.categoryFor(series))
        org.junit.Assert.assertTrue(repository.isNsfwSeries(series))
        activityRule.activityRule.scenario.recreate()

        activityRule.waitUntil(5_000) {
            pollComposeAssertion {
                activityRule.onNodeWithContentDescription("Refresh Library").assertExists()
            }
        }
        activityRule.onNodeWithText("Choose a category for No category sample").assertDoesNotExist()
        activityRule.onNodeWithText("Choose a category for Another no category sample").assertDoesNotExist()

        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNode(hasScrollAction()).performScrollToNode(hasContentDescription("Open No category titles"))
        activityRule.onNodeWithContentDescription("Open No category titles").performClick()
        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("No category sample"))
        activityRule.onNodeWithText("No category sample").assertExists()
        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Another no category sample"))
        activityRule.onNodeWithText("Another no category sample").assertExists()
    }

    @Test
    fun hideNsfwCategoriesHidesMatchingTitlesAcrossScreensWithoutDeletingData() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = MangaRepository(context)
        val newest = groupMangaBooks(repository.listBooks()).single { it.title == "Newest" }
        repository.saveCategory(newest, MangaCategory.Doujin)
        val newestBook = newest.allChapters.single()
        val newestCopyBytes = newestBook.file.readBytes()
        val historyTimestamp = System.currentTimeMillis() + 10_000L
        repository.recordChapterRead(newestBook, historyTimestamp)
        repository.saveTitleProgress(newestBook, 0, 0)
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit()
            .putString("source-provider:Newest.cbz", "Provider A")
            .commit()
        val keywordTitleCopy = File(context.filesDir, "manga-library/Pornhwa keyword.cbz")
        keywordTitleCopy.writeBytes(File(context.filesDir, "manga-library/Alpha.cbz").readBytes())
        val safeKeyword = groupMangaBooks(repository.listBooks()).single { it.title == "Pornhwa keyword" }
        org.junit.Assert.assertEquals(MangaCategory.Manga, repository.categoryFor(safeKeyword))
        activityRule.activityRule.scenario.recreate()

        activityRule.onNodeWithContentDescription("Home options menu").performClick()
        activityRule.onNodeWithContentDescription("Hide NSFW categories: Off").performClick()
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.waitUntil(10_000) {
            pollComposeAssertion { activityRule.onNodeWithContentDescription("Open Manga titles").assertExists() }
        }
        activityRule.onNodeWithContentDescription("Open Doujin titles").assertDoesNotExist()

        activityRule.onNodeWithContentDescription("Search Library").performClick()
        activityRule.onNodeWithContentDescription("Search titles, providers or chapter numbers").performTextInput("Pornhwa")
        activityRule.onNodeWithText("Pornhwa keyword").assertExists()
        activityRule.onNodeWithContentDescription("Expand Manga titles").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Close search").performClick()
        activityRule.onNodeWithContentDescription("Search Library").performClick()
        activityRule.onNodeWithContentDescription("Search titles, providers or chapter numbers").performTextInput("Newest")
        activityRule.onNodeWithText("No titles or chapters match “Newest”.").assertExists()
        activityRule.onNodeWithContentDescription("Close search").performClick()

        activityRule.onNodeWithContentDescription("Expand Provider section").performClick()
        activityRule.onNodeWithText("No provider information available.").assertExists()
        activityRule.onNodeWithContentDescription("Show titles from Provider A").assertDoesNotExist()

        activityRule.onNode(hasText("Home").and(hasClickAction())).performClick()
        activityRule.onNodeWithContentDescription("Search Home").performClick()
        activityRule.onNodeWithContentDescription("Search titles, providers or chapter numbers").performTextInput("Newest")
        activityRule.onNodeWithText("No titles, sources, or chapter numbers match “Newest”. Try a shorter title or chapter number.").assertExists()
        activityRule.onNodeWithContentDescription("Close Home search").performClick()
        activityRule.onNode(hasText("History").and(hasClickAction())).performClick()
        activityRule.onNodeWithText("Newest").assertDoesNotExist()
        activityRule.onNodeWithText("Featured").assertExists()

        activityRule.onNode(hasText("Home").and(hasClickAction())).performClick()
        activityRule.onNodeWithContentDescription("Home options menu").performClick()
        activityRule.onNodeWithContentDescription("Hide NSFW categories: On").performClick()
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithContentDescription("Open Doujin titles").assertExists()
        activityRule.onNodeWithContentDescription("Expand Provider section").performClick()
        activityRule.onNodeWithContentDescription("Show titles from Provider A").assertExists()

        val booksAfterFiltering = repository.listBooks()
        org.junit.Assert.assertEquals(8, groupMangaBooks(booksAfterFiltering).size)
        org.junit.Assert.assertArrayEquals(newestCopyBytes, newestBook.file.readBytes())
        org.junit.Assert.assertEquals(MangaCategory.Doujin, repository.categoryFor(newest))
        org.junit.Assert.assertEquals(0, repository.titleProgress(newest)?.pageIndex)
        org.junit.Assert.assertEquals(
            historyTimestamp,
            repository.recentChapters(booksAfterFiltering).single { it.book.file == newestBook.file }.lastReadAt
        )
        org.junit.Assert.assertEquals(
            "Provider A",
            context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE)
                .getString("source-provider:Newest.cbz", null)
        )
    }

    @Test
    fun categoryGridOrListPreferencePersistsWhenReopeningCategory() {
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithContentDescription("Open Manga titles").performClick()
        activityRule.onNodeWithContentDescription("Category display: Grid").performClick()
        activityRule.onNodeWithText("List").performClick()
        activityRule.onNodeWithContentDescription("Category display: List").assertExists()

        activityRule.onNodeWithContentDescription("Back to Library").performClick()
        activityRule.onNodeWithContentDescription("Open Manga titles").performClick()
        activityRule.onNodeWithContentDescription("Category display: List").assertExists()
        activityRule.onNodeWithContentDescription("Category display: List").performClick()
        activityRule.onNodeWithText("Grid").performClick()
        activityRule.onNodeWithContentDescription("Category display: Grid").assertExists()
    }

    @Test
    fun longPressSelectionCanSelectAllVisibleCategoryTitles() {
        val repository = MangaRepository(ApplicationProvider.getApplicationContext<Context>())
        val expected = groupMangaBooks(repository.listBooks()).count { repository.categoryFor(it) == MangaCategory.Manga }
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithContentDescription("Open Manga titles").performClick()
        activityRule.onNodeWithText("Newest").performTouchInput { longClick() }
        activityRule.onNodeWithContentDescription("Select all visible titles").performClick()
        activityRule.onNodeWithText("$expected selected").assertExists()
        activityRule.onNodeWithContentDescription("Cancel title selection").performClick()
    }

    @Test
    fun categoryGridBulkEditSetsOneCategoryOnEverySelectedTitle() {
        val repository = MangaRepository(ApplicationProvider.getApplicationContext<Context>())
        val groups = groupMangaBooks(repository.listBooks())
        val newest = groups.single { it.title == "Newest" }
        val alpha = groups.single { it.title == "Alpha" }

        waitForStartupHistory()
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithContentDescription("Open Manga titles").performClick()
        activityRule.onNodeWithText("Newest").performTouchInput { longClick() }
        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Alpha"))
        activityRule.onNodeWithText("Alpha").performClick()
        waitForNode { activityRule.onNodeWithText("2 selected").assertExists() }
        activityRule.onNodeWithContentDescription("Edit category for selected titles").performClick()
        activityRule.onNodeWithText("Edit category for 2 titles").assertExists()
        activityRule.onNodeWithText("Doujin").performClick()
        activityRule.onNodeWithText("Save category").performClick()

        activityRule.waitUntil(5_000) {
            repository.categoryFor(newest) == MangaCategory.Doujin && repository.categoryFor(alpha) == MangaCategory.Doujin
        }
    }

    @Test
    fun categoryGridBulkRemovePermanentlyDeletesSelectedCopiesWithoutUndo() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = MangaRepository(context)
        val library = File(context.filesDir, "manga-library")
        val alphaCopy = File(library, "Alpha.cbz")
        val newestCopy = File(library, "Newest.cbz")
        org.junit.Assert.assertTrue(alphaCopy.isFile)
        org.junit.Assert.assertTrue(newestCopy.isFile)

        waitForStartupHistory()
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithContentDescription("Open Manga titles").performClick()
        activityRule.onNodeWithText("Newest").performTouchInput { longClick() }
        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Alpha"))
        activityRule.onNodeWithText("Alpha").performClick()
        withManualComposeClock {
            activityRule.onNodeWithContentDescription("Remove selected titles from Library").performClick()
        }
        activityRule.onNodeWithText("Remove selected titles?").assertExists()
        activityRule.onNodeWithText("Remove permanently").performClick()

        activityRule.waitUntil(5_000) {
            val remaining = groupMangaBooks(repository.listBooks()).map { it.title }.toSet()
            "Alpha" !in remaining && "Newest" !in remaining
        }
        activityRule.onNodeWithText("Undo").assertDoesNotExist()
        org.junit.Assert.assertFalse(alphaCopy.exists())
        org.junit.Assert.assertFalse(newestCopy.exists())
        org.junit.Assert.assertFalse(File(context.filesDir, "manga-recycle-bin-v1").exists())
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h640dp")
    fun removeFromCategoryRestoresOriginSortAndScrollAnchorWithoutColorFilter() {
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithContentDescription("Open Manga titles").performClick()
        activityRule.onNodeWithContentDescription("Sort titles: Newest import first").performClick()
        activityRule.onNodeWithText("Title A–Z").performClick()
        activityRule.onNodeWithContentDescription("Filter titles: All titles").assertExists()

        val grid = activityRule.onNode(hasScrollAction())
        grid.performTouchInput { swipeUp() }
        grid.performScrollToNode(hasText("Delta"))
        val charlieTopBefore = activityRule.onNodeWithText("Charlie").getUnclippedBoundsInRoot().top
        activityRule.onNodeWithText("Delta").performClick()
        activityRule.onNodeWithContentDescription("More actions for Delta").performClick()
        activityRule.onNodeWithText("Remove from Library").performClick()
        activityRule.onNodeWithText("Remove permanently").performClick()

        activityRule.waitUntil(5_000) {
            pollComposeAssertion {
                activityRule.onNodeWithContentDescription("Sort titles: Title A–Z").assertExists()
                activityRule.onNodeWithContentDescription("Filter titles: All titles").assertExists()
                activityRule.onNodeWithText("Delta").assertDoesNotExist()
                activityRule.onNodeWithText("Charlie").assertExists()
            }
        }
        val charlieTopAfter = activityRule.onNodeWithText("Charlie").getUnclippedBoundsInRoot().top
        org.junit.Assert.assertTrue(
            "The category grid should return to the same scroll anchor: before=$charlieTopBefore after=$charlieTopAfter",
            kotlin.math.abs((charlieTopBefore - charlieTopAfter).value) < 2f
        )
    }

    @Test
    fun categoryLongPressCombinesTitlesWithSelectedNameAfterPreview() {
        val repository = MangaRepository(ApplicationProvider.getApplicationContext<Context>())
        val originalGroupCount = groupMangaBooks(repository.listBooks()).size
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithContentDescription("Open Manga titles").performClick()
        activityRule.onNodeWithText("Newest").performTouchInput { longClick() }
        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Alpha"))
        activityRule.onNodeWithText("Alpha").performClick()
        waitForNode { activityRule.onNodeWithText("2 selected").assertExists() }

        activityRule.onNodeWithContentDescription("Combine selected titles").performClick()
        activityRule.onNodeWithText("Combine preview").assertExists()
        activityRule.onNodeWithText("Use Newest").assertExists()
        activityRule.onNodeWithText("Display title").assertExists()
        activityRule.onNodeWithText("Use Newest").performClick()
        activityRule.onAllNodesWithText("Combine").get(1).performClick()

        activityRule.waitUntil(5_000) {
            pollComposeAssertion { activityRule.onNodeWithText("Combine preview").assertDoesNotExist() }
        }
        val mergedGroups = groupMangaBooks(MangaRepository(ApplicationProvider.getApplicationContext<Context>()).listBooks())
        org.junit.Assert.assertEquals(originalGroupCount - 1, mergedGroups.size)
        org.junit.Assert.assertTrue(mergedGroups.any { it.title == "Newest" })
        org.junit.Assert.assertFalse(mergedGroups.any { it.title == "Alpha" })

        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Newest"))
        activityRule.onNodeWithText("Newest").performClick()
        activityRule.onNodeWithContentDescription("More actions for Newest").performClick()
        activityRule.onNodeWithText("Undo merge · split back").assertDoesNotExist()
        activityRule.onNodeWithTag("title-action-icon-undo-merge", useUnmergedTree = true).assertDoesNotExist()
        val stillMerged = groupMangaBooks(MangaRepository(ApplicationProvider.getApplicationContext<Context>()).listBooks())
        org.junit.Assert.assertEquals(originalGroupCount - 1, stillMerged.size)
        org.junit.Assert.assertTrue(stillMerged.any { it.title == "Newest" })
    }

    private fun waitForNode(assertion: () -> Unit) {
        val autoAdvance = activityRule.mainClock.autoAdvance
        activityRule.mainClock.autoAdvance = false
        try {
            activityRule.waitUntil(5_000) {
                activityRule.mainClock.advanceTimeByFrame()
                shadowOf(Looper.getMainLooper()).idle()
                pollComposeAssertion { assertion() }
            }
        } finally {
            activityRule.mainClock.autoAdvance = autoAdvance
        }
    }

    private fun <T> withManualComposeClock(block: () -> T): T {
        val autoAdvance = activityRule.mainClock.autoAdvance
        activityRule.mainClock.autoAdvance = false
        try {
            activityRule.mainClock.advanceTimeByFrame()
            val result = block()
            activityRule.mainClock.advanceTimeByFrame()
            return result
        } finally {
            activityRule.mainClock.autoAdvance = autoAdvance
        }
    }

    private fun writeCbz(file: File, genre: String?) {
        file.parentFile?.mkdirs()
        ZipOutputStream(file.outputStream()).use { zip ->
            if (genre != null) {
                zip.putNextEntry(ZipEntry("ComicInfo.xml"))
                zip.write("<ComicInfo><Genre>$genre</Genre></ComicInfo>".toByteArray())
                zip.closeEntry()
            }
            zip.putNextEntry(ZipEntry("page.png"))
            zip.write(Base64.getDecoder().decode(
                "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
            ))
            zip.closeEntry()
        }
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MangaHeroCategoryUnopenedFilterTest {
    private val activityRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(
            LibraryFixtureRule(
                populate = true,
                categoryAssignments = mapOf("Alpha" to MangaCategory.Doujin)
            )
        )
        .around(activityRule)

    @Test
    fun unopenedFilterIsPerCategoryAndSurvivesReturningFromTitleDetail() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val repository = MangaRepository(context)
        val newest = groupMangaBooks(repository.listBooks()).single { it.title == "Newest" }
        repository.recordChapterRead(newest.allChapters.single(), timestamp = 2L)

        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithContentDescription("Open Manga titles").performClick()
        activityRule.onNodeWithContentDescription("Filter titles: All titles").performClick()
        activityRule.onNodeWithText("Unopened titles").performClick()
        activityRule.onNodeWithText("4 unopened · 6 titles").assertExists()
        activityRule.onNodeWithText("Newest").assertDoesNotExist()

        activityRule.onNodeWithContentDescription("Back to Library").performClick()
        activityRule.onNodeWithContentDescription("Open Doujin titles").performClick()
        activityRule.onNodeWithContentDescription("Filter titles: All titles").assertExists()
        activityRule.onNodeWithText("Alpha").performClick()
        activityRule.onNodeWithContentDescription("Back to Library").performClick()
        activityRule.onNodeWithContentDescription("Filter titles: All titles").performClick()
        activityRule.onNodeWithText("Unopened titles").performClick()
        activityRule.onNodeWithText("1 unopened · 1 title").assertExists()

        activityRule.onNodeWithText("Alpha").performClick()
        activityRule.onNodeWithText("Alpha").assertExists()
        activityRule.onNodeWithContentDescription("Back to Library").performClick()
        activityRule.onNodeWithContentDescription("Filter titles: Unopened only").assertExists()
        activityRule.onNodeWithText("Alpha").assertExists()

        activityRule.onNodeWithContentDescription("Filter titles: Unopened only").performClick()
        activityRule.onNodeWithText("All titles").performClick()
        activityRule.onNodeWithContentDescription("Filter titles: All titles").assertExists()
        activityRule.onNodeWithContentDescription("Back to Library").performClick()
        activityRule.onNodeWithContentDescription("Open Manga titles").performClick()
        activityRule.onNodeWithContentDescription("Filter titles: Unopened only").assertExists()
        activityRule.onNodeWithText("Newest").assertDoesNotExist()

        activityRule.onNodeWithContentDescription("Back to Library").performClick()
        activityRule.onNodeWithContentDescription("Open Doujin titles").performClick()
        activityRule.onNodeWithContentDescription("Filter titles: All titles").assertExists()
        activityRule.onNodeWithText("Alpha").assertExists()
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MangaHeroMergedTitleNavigationTest {
    private val activityRule = createAndroidComposeRule<MainActivity>()

    @get:Rule
    val rules: TestRule = RuleChain
        .outerRule(LibraryFixtureRule(populate = true, merged = true))
        .around(activityRule)

    @Test
    fun mergedDetailHidesProviderNamesAndNoFileOrFolderButtons() {
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithContentDescription("Open Manga titles").performClick()
        activityRule.onNode(hasScrollAction()).performScrollToNode(hasText("Newest"))
        activityRule.onNodeWithText("Newest").performClick()
        activityRule.onNodeWithText("Provider A").assertDoesNotExist()
        activityRule.onNodeWithText("Provider B").assertDoesNotExist()
        activityRule.onNodeWithText("File").assertDoesNotExist()
        activityRule.onNodeWithText("Folder").assertDoesNotExist()
        activityRule.onNodeWithText("Duplicate manga folder").assertDoesNotExist()
    }

    @Test
    fun libraryProviderPagesIncludeMergedTitlesForEveryProviderWithoutDuplicateTitles() {
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithText("Provider").assertExists()
        activityRule.onNodeWithContentDescription("Show titles from Provider B").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Expand Provider section").assertExists().performClick()
        activityRule.onNodeWithContentDescription("Show titles from Provider B").assertExists()
        activityRule.onNodeWithContentDescription("Collapse Provider section").assertExists().performClick()
        activityRule.onNodeWithContentDescription("Show titles from Provider B").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Expand Provider section").performClick()

        activityRule.onNodeWithContentDescription("Show titles from Provider B").performClick()
        activityRule.onNodeWithContentDescription("Back to providers").assertExists()
        activityRule.onNodeWithText("1 title").assertExists()
        activityRule.onAllNodesWithText("Newest").assertCountEquals(1)

        activityRule.onNodeWithContentDescription("Back to providers").performClick()
        activityRule.onNodeWithContentDescription("Expand Provider section").performClick()
        activityRule.onNodeWithContentDescription("Show titles from Provider A").performClick()
        activityRule.onNodeWithContentDescription("Back to providers").assertExists()
        activityRule.onNodeWithText("1 title").assertExists()
        activityRule.onAllNodesWithText("Newest").assertCountEquals(1)
    }

    @Test
    fun providerPageHasNoColorFilterAndSortsImmediately() {
        activityRule.onNode(hasText("Library").and(hasClickAction())).performClick()
        activityRule.onNodeWithContentDescription("Expand Provider section").performClick()
        activityRule.onNodeWithContentDescription("Show titles from Provider B").performClick()
        activityRule.onNode(hasContentDescription("Filter titles:", substring = true)).assertDoesNotExist()
        activityRule.onNodeWithText("1 title").assertExists()
        activityRule.onNodeWithContentDescription("Sort titles: Newest import first").performClick()
        activityRule.onNodeWithText("Title A–Z").performClick()
        activityRule.onNodeWithContentDescription("Sort titles: Title A–Z").assertExists()
        activityRule.onNodeWithText("Newest").assertExists()
    }

    @Test
    fun removingJsonToolsKeepsExistingRecordsAndStorageTools() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val libraryPreferences = context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE)
        libraryPreferences.edit()
            .putInt("progress:retained.cbz", 8)
            .putLong("history:retained.cbz", 1234L)
            .putString("category:title:retained", "Manga")
            .commit()
        val localFeatures = LocalUserFeatures(context)
        localFeatures.setFavorite("title:retained", true)

        activityRule.onNodeWithContentDescription("Home options menu").performClick()
        activityRule.onNodeWithContentDescription("Open local tools and storage").performClick()
        activityRule.onNodeWithText("Local tools").assertExists()
        activityRule.onNodeWithText("Storage").assertExists()
        activityRule.onNodeWithText("This week").assertExists()
        activityRule.onNodeWithText("Metadata and progress files").assertDoesNotExist()
        activityRule.onNodeWithText("Export").assertDoesNotExist()
        activityRule.onNodeWithText("Import").assertDoesNotExist()

        org.junit.Assert.assertEquals(8, libraryPreferences.getInt("progress:retained.cbz", -1))
        org.junit.Assert.assertEquals(1234L, libraryPreferences.getLong("history:retained.cbz", -1L))
        org.junit.Assert.assertEquals("Manga", libraryPreferences.getString("category:title:retained", null))
        org.junit.Assert.assertTrue(localFeatures.getFavoriteTitleIds().contains("title:retained"))
    }

    @Test
    fun mangaCardsHideNewAndCompletedStatusMarks() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val homePreferences = context.getSharedPreferences("manga-home-ui", Context.MODE_PRIVATE)
        homePreferences.edit()
            .putStringSet("completed-titles", setOf("title:newest"))
            .putStringSet("last-refresh-new-titles", setOf("title:newest"))
            .commit()
        activityRule.activityRule.scenario.recreate()
        activityRule.onNodeWithContentDescription("Search Home").performClick()
        activityRule.onNodeWithContentDescription("Search titles, providers or chapter numbers").performTextInput("Newest")

        activityRule.onNodeWithText("NEW").assertDoesNotExist()
        activityRule.onNodeWithContentDescription("Mark Newest completed").assertDoesNotExist()
    }
}

private class LibraryFixtureRule(
    private val populate: Boolean,
    private val merged: Boolean = false,
    private val categoryAssignments: Map<String, MangaCategory> = emptyMap()
) : ExternalResource() {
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

    override fun before() {
        clearLibraryState()
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(LocalUserFeatures.DEFAULT_PREFERENCES_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("manga-home-ui", Context.MODE_PRIVATE).edit().clear().commit()
        if (!populate) return

        val titles = listOf("Alpha", "Bravo", "Charlie", "Delta", "Echo", "Featured", "Newest")
        val now = System.currentTimeMillis()
        titles.forEachIndexed { index, title ->
            val file = File(libraryDirectory, "$title.cbz")
            writeCbz(file)
            file.setLastModified(now - (titles.size - index) * 60_000L)
        }
        if (merged) {
            val duplicate = File(libraryDirectory, "provider-b.cbz")
            writeCbz(duplicate)
            duplicate.setLastModified(now - 120_000L)
            context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit()
                .putString("source-provider:Newest.cbz", "Provider A")
                .putString("source-manga-folder:Newest.cbz", "Newest")
                .putString("source-folder-uri:Newest.cbz", "content://source/a/newest")
                .putString("source-provider:provider-b.cbz", "Provider B")
                .putString("source-manga-folder:provider-b.cbz", "newest")
                .putString("source-folder-uri:provider-b.cbz", "content://source/b/newest")
                .commit()
        }
        val repository = MangaRepository(context)
        val featured = repository.listBooks().single { it.title == "Featured" }
        repository.recordChapterRead(featured, now + 1_000L)
        categoryAssignments.forEach { (title, category) ->
            val series = groupMangaBooks(repository.listBooks()).single { it.title == title }
            repository.saveCategory(series, category)
        }
    }

    override fun after() {
        clearLibraryState()
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences(LocalUserFeatures.DEFAULT_PREFERENCES_NAME, Context.MODE_PRIVATE).edit().clear().commit()
        context.getSharedPreferences("manga-home-ui", Context.MODE_PRIVATE).edit().clear().commit()
    }

    private fun writeCbz(file: File, genre: String? = "Manga") {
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

    private companion object {
        val ONE_PIXEL_PNG: ByteArray = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mNk+A8AAQUBAScY42YAAAAASUVORK5CYII="
        )
    }
}

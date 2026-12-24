package com.ishar.mangahero.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MangaLibraryTest {
    @Test
    fun groupsTitlesIgnoringCaseAndSortsChaptersNaturally() {
        val books = listOf(
            book("ten.cbz", "The Manga", "Chapter 10"),
            book("two.cbz", " the manga ", "Chapter 2"),
            book("other.cbz", "Other", "Chapter 1")
        )

        val series = groupMangaBooks(books)

        assertEquals(listOf(" the manga ", "Other", "The Manga"), series.map { it.title })
        assertEquals(listOf("Chapter 2"), series.first().chapters.map { it.chapter })
        assertEquals(1, series.first().chapterCount)
    }

    @Test
    fun sourceFolderTitlesMergeAcrossProvidersAndDeduplicateChapters() {
        val firstProvider = book("first.cbz", "Metadata title one", "Chapter 1").copy(
            sourceProvider = "Provider A",
            sourceMangaFolder = "Manga Name",
            sourceFolderUri = "content://first"
        )
        val sameProviderNextChapter = book("next.cbz", "Different metadata", "Chapter 2").copy(
            sourceProvider = "provider a",
            sourceMangaFolder = "manga name",
            sourceFolderUri = "content://first"
        )
        val otherProvider = book("other.cbz", "Manga Name", "Chapter 1").copy(
            sourceProvider = "Provider B",
            sourceMangaFolder = "MANGA NAME",
            sourceFolderUri = "content://second"
        )

        val series = groupMangaBooks(listOf(firstProvider, sameProviderNextChapter, otherProvider))

        assertEquals(listOf("Manga Name"), series.map { it.title })
        assertEquals(listOf(2), series.map { it.chapterCount })
        assertEquals("Manga Name", firstProvider.displayTitle)
        assertEquals(listOf("Provider A", "Provider B"), series.single().providerNames)
        assertEquals(1, series.map { it.identity }.distinct().size)
    }


    @Test
    fun parsesExplicitAndNumericChapterFilenameSuffixes() {
        assertEquals("Series" to "Chapter 12", parseMangaFilenameChapter("Series - Chapter 12"))
        assertEquals("Series" to "Chapter 003", parseMangaFilenameChapter("Series_003"))
        assertEquals(null, parseMangaFilenameChapter("Standalone"))
    }

    @Test
    fun automaticCategoryUsesExactCategoryLabelsInsteadOfTitleText() {
        assertEquals(
            listOf(MangaCategory.Manga, MangaCategory.Manhwa, MangaCategory.Doujin, MangaCategory.Pornhwa),
            ACTIVE_MANGA_CATEGORIES
        )
        assertTrue(MangaCategory.NoCategory !in ACTIVE_MANGA_CATEGORIES)
        assertTrue(MangaCategory.NoCategory in LIBRARY_MANGA_CATEGORIES)
        assertEquals("No category", MangaCategory.NoCategory.displayName)
        assertEquals(MangaCategory.NoCategory, inferMangaCategory(""))
        assertEquals(MangaCategory.NoCategory, inferMangaCategory("Doujinshi"))
        assertEquals(MangaCategory.NoCategory, inferMangaCategory("Korean Webtoon"))
        assertEquals(MangaCategory.Manhwa, inferMangaCategory("Action|Manhwa"))
        assertEquals(MangaCategory.NoCategory, inferMangaCategory("Adult fantasy|Hentai story"))
        assertEquals(MangaCategory.Manga, inferMangaCategory("Action|Manga"))
        assertEquals(MangaCategory.Adult, inferMangaCategory("Action|Adult"))
        assertEquals(MangaCategory.Hentai, inferMangaCategory("Comedy|HENTAI"))
        assertEquals(MangaCategory.Ecchi, inferMangaCategory("Ecchi"))
        assertEquals(MangaCategory.EighteenPlus, inferMangaCategory("18+"))
        assertEquals(MangaCategory.R18, inferMangaCategory("R18"))
        assertEquals(MangaCategory.Doujin, inferMangaCategory("Doujin"))
        assertEquals(MangaCategory.Pornhwa, inferMangaCategory("Pornhwa"))
        assertEquals(MangaCategory.NoCategory, inferMangaCategory("Series Chapter 1"))
    }

    @Test
    fun safeCategoryCluesComeFromTitleFilenameOrSourceFolder() {
        assertEquals(
            MangaCategory.Manhwa,
            inferMangaSeriesCategoryFromClues(clueSeries("Manhwa title", "chapter.cbz"))
        )
        assertEquals(
            MangaCategory.Manhwa,
            inferMangaSeriesCategoryFromClues(clueSeries("Generic title", "Manhwa Chapter 1.cbz"))
        )
        assertEquals(
            MangaCategory.Manhwa,
            inferMangaSeriesCategoryFromClues(clueSeries("Generic title", "chapter.cbz", sourceFolder = "Manhwa"))
        )
        assertEquals(
            MangaCategory.Manga,
            inferMangaSeriesCategoryFromClues(clueSeries("Unclear title", "chapter.cbz"))
        )
        assertEquals(
            MangaCategory.Manga,
            inferMangaSeriesCategoryFromClues(clueSeries("Pornhwa keyword", "chapter.cbz"))
        )
    }

    @Test
    fun nsfwCategoryFilterMatchesWholeCategoryNamesCaseInsensitively() {
        listOf("Doujin", "Pornhwa", "Hentai", "Adult", "Ecchi", "18+", "R18", "  pOrNhWa  ")
            .forEach { assertTrue(isNsfwCategoryName(it)) }
        listOf("Some Pornhwa title", "Adult fantasy", "R18 romance", "Manhwa", "")
            .forEach { assertFalse(isNsfwCategoryName(it)) }
    }

    @Test
    fun categorySortingAndChapterCountsRemainAvailableWithoutColorClassification() {
        val folder = createTempDir(prefix = "manga-category-sort-")
        try {
            fun chapter(fileName: String, title: String, modified: Long): MangaBook {
                val file = File(folder, fileName).apply {
                    writeText("cbz")
                    setLastModified(modified)
                }
                return MangaBook(
                    file = file,
                    title = title,
                    chapter = fileName,
                    pageEntries = listOf("page.jpg"),
                    lastPageIndex = 0
                )
            }

            val alpha = listOf(
                chapter("alpha-1.cbz", "Alpha", 100L),
                chapter("alpha-2.cbz", "Alpha", 500L)
            )
            val beta = listOf(
                chapter("beta-1.cbz", "Beta", 200L),
                chapter("beta-2.cbz", "Beta", 300L),
                chapter("beta-3.cbz", "Beta", 400L)
            )
            val zeta = listOf(chapter("zeta.cbz", "Zeta", 3_000L))
            val series = groupMangaBooks(alpha + beta + zeta)

            assertEquals(listOf("Zeta", "Alpha", "Beta"), sortAndFilterMangaSeries(series).map { it.title })
            assertEquals(listOf("Alpha", "Beta", "Zeta"), sortAndFilterMangaSeries(series, MangaSeriesSort.OldestImport).map { it.title })
            assertEquals(listOf("Alpha", "Beta", "Zeta"), sortAndFilterMangaSeries(series, MangaSeriesSort.TitleAscending).map { it.title })
            assertEquals(listOf("Zeta", "Beta", "Alpha"), sortAndFilterMangaSeries(series, MangaSeriesSort.TitleDescending).map { it.title })
            assertEquals(listOf("Beta", "Alpha", "Zeta"), sortAndFilterMangaSeries(series, MangaSeriesSort.MostChapters).map { it.title })
            assertEquals(listOf("Zeta", "Alpha", "Beta"), sortAndFilterMangaSeries(series, MangaSeriesSort.FewestChapters).map { it.title })
            assertEquals(3, series.first { it.title == "Beta" }.chapterCount)
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun lastOpenedSortUsesNewestHistoryAndKeepsNeverOpenedTitlesLast() {
        val titles = groupMangaBooks(
            listOf(
                book("alpha.cbz", "Alpha", "Chapter 1"),
                book("beta.cbz", "Beta", "Chapter 1"),
                book("zeta.cbz", "Zeta", "Chapter 1"),
                book("unopened.cbz", "Unopened", "Chapter 1")
            )
        )
        val timestamps = mapOf(
            titles.single { it.title == "Alpha" }.identity to 100L,
            titles.single { it.title == "Beta" }.identity to 300L,
            titles.single { it.title == "Zeta" }.identity to 300L
        )

        assertEquals(
            listOf("Beta", "Zeta", "Alpha", "Unopened"),
            sortAndFilterMangaSeries(titles, MangaSeriesSort.LastOpened, timestamps).map { it.title }
        )
    }

    @Test
    fun searchMatchesTitlesProvidersAndPhysicalChapterNumbers() {
        val titleBook = book("title.cbz", "Star Manga", "Chapter 7").copy(
            sourceProvider = "Provider Alpha",
            sourceMangaFolder = "Star Manga",
            sourceFolderUri = "content://alpha"
        )
        val other = book("other.cbz", "Other", "Chapter 12").copy(
            sourceProvider = "Provider Beta",
            sourceMangaFolder = "Other",
            sourceFolderUri = "content://beta"
        )
        val series = groupMangaBooks(listOf(titleBook, other))

        assertTrue(matchesMangaSeriesSearch(series.single { it.title == "Star Manga" }, "star manga"))
        assertTrue(matchesMangaSeriesSearch(series.single { it.title == "Star Manga" }, "provider alpha"))
        assertTrue(matchesMangaSeriesSearch(series.single { it.title == "Other" }, "12"))
        assertFalse(matchesMangaSeriesSearch(series.single { it.title == "Other" }, "99"))
        val merged = groupMangaBooks(listOf(titleBook.copy(displayTitleOverride = "Combined"), other.copy(displayTitleOverride = "Combined"))).single()
        assertTrue(matchesMangaSeriesSearch(merged, "Star Manga"))
    }

    @Test
    fun chapterListDefaultsToParsedNumberAscendingWithSpecialsLast() {
        val chapters = listOf(
            book("ten.cbz", "Series", "Chapter 10"),
            book("special.cbz", "Series", "Bonus"),
            book("decimal.cbz", "Series", "Chapter 2.5"),
            book("two.cbz", "Series", "Chapter 2"),
            book("one.cbz", "Series", "Chapter 1")
        )

        assertEquals(
            listOf("Chapter 1", "Chapter 2", "Chapter 2.5", "Chapter 10", "Bonus"),
            sortChapterList(chapters).map { it.chapter }
        )
    }

    @Test
    fun chapterImportDateSortIsNewestFirstAndBreaksTiesByChapterNumber() {
        val folder = createTempDir(prefix = "manga-chapter-sort-")
        try {
            fun imported(name: String, label: String, timestamp: Long) = MangaBook(
                file = File(folder, name).apply { writeText("archive"); setLastModified(timestamp) },
                title = "Series",
                chapter = label,
                pageEntries = listOf("1.jpg"),
                lastPageIndex = 0
            )
            val chapters = listOf(
                imported("one.cbz", "Chapter 1", 100L),
                imported("two.cbz", "Chapter 2", 100L),
                imported("ten.cbz", "Chapter 10", 300L),
                imported("bonus.cbz", "Bonus", 500L)
            )

            assertEquals(
                listOf("Bonus", "Chapter 10", "Chapter 1", "Chapter 2"),
                sortChapterList(chapters, ChapterListSort.ImportDate).map { it.chapter }
            )
            // 1.9.0: descending puts the newest chapter first; unparseable
            // chapters stay last, same as ascending.
            assertEquals(
                listOf("Chapter 10", "Chapter 2", "Chapter 1", "Bonus"),
                sortChapterList(chapters, ChapterListSort.ChapterNumberDescending).map { it.chapter }
            )
        } finally {
            folder.deleteRecursively()
        }
    }

    @Test
    fun recentImportPreviewReturnsFiveNewestTitlesWithStableTies() {
        val folder = createTempDir(prefix = "manga-recent-import-preview-")
        try {
            val books = (1..7).map { index ->
                val title = "Title $index"
                val timestamp = if (index >= 6) 6_000L else index * 1_000L
                MangaBook(
                    file = File(folder, "title-$index.cbz").apply {
                        writeText("archive")
                        setLastModified(timestamp)
                    },
                    title = title,
                    chapter = "Chapter 1",
                    pageEntries = listOf("1.jpg"),
                    lastPageIndex = 0
                )
            }
            val series = groupMangaBooks(books)

            assertEquals(
                listOf("Title 6", "Title 7", "Title 5", "Title 4", "Title 3"),
                recentImportPreview(series).map { it.title }
            )
            assertTrue(recentImportPreview(series, limit = 0).isEmpty())
        } finally {
            folder.deleteRecursively()
        }
    }

    private fun book(fileName: String, title: String, chapter: String) = MangaBook(
        file = File(fileName),
        title = title,
        chapter = chapter,
        pageEntries = listOf("1.jpg"),
        lastPageIndex = 0
    )

    private fun clueSeries(title: String, fileName: String, sourceFolder: String? = null): MangaSeries {
        val chapter = book(fileName, title, "Chapter 1").copy(sourceMangaFolder = sourceFolder)
        return MangaSeries(
            title = title,
            chapters = listOf(chapter),
            mangaFolderName = sourceFolder,
            allChapters = listOf(chapter)
        )
    }
}

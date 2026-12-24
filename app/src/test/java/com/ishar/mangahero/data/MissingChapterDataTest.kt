package com.ishar.mangahero.data

import java.io.File
import java.math.BigInteger
import org.junit.Assert.assertEquals
import org.junit.Test

class MissingChapterDataTest {
    @Test
    fun reportsOnlyWholeChaptersStrictlyInsideImportedRange() {
        val books = listOf(
            book("Chapter 1"), book("Chapter 2.5"), book("Chapter 4"), book("Chapter 7"),
            book("Chapter 7"), book("Bonus"), book("Chapter 9")
        )

        assertEquals(
            listOf(
                MissingChapterRange(BigInteger("2"), BigInteger("3")),
                MissingChapterRange(BigInteger("5"), BigInteger("6")),
                MissingChapterRange(BigInteger("8"), BigInteger("8"))
            ),
            missingChapterRanges(books)
        )
    }

    @Test
    fun usesAllPhysicalCopiesEvenWhenLogicalRepresentativeIsADuplicate() {
        val first = book("Chapter 1").copy(sourceProvider = "A")
        val providerWithUnknownRepresentative = book("Arrival").copy(
            chapterName = "Arrival", sourceProvider = "B"
        )
        val providerWithKnownNumber = book("Chapter 2").copy(
            chapterName = "Arrival", sourceProvider = "C"
        )
        val last = book("Chapter 4").copy(sourceProvider = "A")
        val series = groupMangaBooks(listOf(first, providerWithUnknownRepresentative, providerWithKnownNumber, last)).single()

        assertEquals("Arrival", series.chapters.first { it.chapterName == "Arrival" }.chapter)
        // The assertion is against physical inputs, not the representative list.
        assertEquals(listOf(MissingChapterRange(BigInteger("3"), BigInteger("3"))), missingChapterRanges(series.allChapters))
    }

    @Test
    fun doesNotClaimLeadingOrTrailingGapsAndBoundsDisplayWithoutExpandingRanges() {
        val ranges = missingChapterRanges(listOf(book("Chapter 100000000000000000000"), book("Chapter 100000000000000000010")))
        assertEquals(listOf(MissingChapterRange(BigInteger("100000000000000000001"), BigInteger("100000000000000000009"))), ranges)
        assertEquals("100000000000000000001–100000000000000000009", formatMissingChapterRanges(ranges))

        val many = (1..14).map { MissingChapterRange(BigInteger.valueOf((it * 2).toLong()), BigInteger.valueOf((it * 2).toLong())) }
        assertEquals("2, 4, 6, 8, 10, 12, 14, 16, 18, 20, 22, 24, +2 more gaps", formatMissingChapterRanges(many))
    }

    private fun book(label: String) = MangaBook(
        file = File("${label.replace(' ', '-')}.cbz"),
        title = "Series",
        chapter = label,
        pageEntries = listOf("page.jpg"),
        lastPageIndex = 0
    )
}

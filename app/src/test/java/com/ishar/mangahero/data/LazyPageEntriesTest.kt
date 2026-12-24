package com.ishar.mangahero.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LazyPageEntriesTest {
    @Test
    fun loadsNamesOnlyWhenRequestedAndMatchesPlainList() {
        var loads = 0
        val pages = LazyPageEntries(3) { loads++; listOf("a.jpg", "b.jpg", "c.jpg") }
        assertEquals(3, pages.size)
        assertEquals(0, loads)
        assertEquals(listOf("a.jpg", "b.jpg", "c.jpg"), pages.toList())
        assertTrue(loads > 0)
    }

    @Test
    fun staleListIsSafeThroughBookLookup() {
        val book = MangaBook(
            file = java.io.File("x.cbz"), title = "t", chapter = "c",
            pageEntries = LazyPageEntries(5) { listOf("only-one.jpg") },
            lastPageIndex = 0
        )
        assertEquals("only-one.jpg", book.pageEntryOrNull(0))
        assertNull(book.pageEntryOrNull(3))
    }

    @Test
    fun equalityAndHashCodeFollowTheListContract() {
        val contents = listOf("a.jpg", "b.jpg")
        val lazy = LazyPageEntries(contents.size) { contents }
        val sameContents = LazyPageEntries(contents.size) { contents.toList() }
        val differentContents = LazyPageEntries(contents.size) { listOf("x.jpg", "y.jpg") }

        assertEquals(contents, lazy)
        assertEquals(lazy, contents)
        assertEquals(contents.hashCode(), lazy.hashCode())
        assertEquals(lazy, sameContents)
        assertEquals(sameContents, lazy)
        assertEquals(lazy.hashCode(), sameContents.hashCode())
        assertFalse(lazy == differentContents)
    }

    @Test
    fun sameSourceEqualityAndHashCodeFollowPageContents() {
        var loads = 0
        val contents = List(200) { "p$it.jpg" }
        val first = LazyPageEntries(contents.size, "/library/a.cbz") { loads++; contents }
        val second = LazyPageEntries(contents.size, "/library/a.cbz") { loads++; contents.toList() }
        assertEquals(first, second)
        assertEquals(contents.hashCode(), first.hashCode())
        assertEquals(first.hashCode(), second.hashCode())
        assertFalse(first == LazyPageEntries(contents.size, "/library/a.cbz") { List(200) { "x$it.jpg" } })
        assertTrue(loads > 0)
    }

    @Test
    fun equalContentsFromDifferentSourcesAndPlainListsHaveMatchingHashes() {
        val contents = listOf("a.jpg", "b.jpg")
        val first = LazyPageEntries(contents.size, "/library/a.cbz") { contents }
        val otherSource = LazyPageEntries(contents.size, "/library/b.cbz") { contents.toList() }

        assertEquals(first, otherSource)
        assertEquals(otherSource, first)
        assertEquals(contents, first)
        assertEquals(first, contents)
        assertEquals(contents.hashCode(), first.hashCode())
        assertEquals(first.hashCode(), otherSource.hashCode())
    }
}

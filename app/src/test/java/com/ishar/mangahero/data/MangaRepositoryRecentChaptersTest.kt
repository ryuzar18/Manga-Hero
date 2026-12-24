package com.ishar.mangahero.data

import android.content.Context
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class MangaRepositoryRecentChaptersTest {
    private val context = RuntimeEnvironment.getApplication()
    private lateinit var repository: MangaRepository

    @Before
    fun setUp() {
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
        repository = MangaRepository(context)
    }

    @After
    fun tearDown() {
        context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE).edit().clear().commit()
    }

    @Test
    fun recentChaptersReturnsNewestChapterPerTitleAndRetainsOlderHistory() {
        val alphaOlder = book("alpha-1.cbz", "Alpha", "Chapter 1")
        val alphaNewer = book("alpha-2.cbz", "Alpha", "Chapter 2")
        val betaOlder = book("beta-1.cbz", "Beta", "Chapter 1")
        val betaNewer = book("beta-2.cbz", "Beta", "Chapter 2")
        val books = listOf(alphaOlder, alphaNewer, betaOlder, betaNewer)
        repository.recordChapterRead(alphaOlder, 100L)
        repository.recordChapterRead(alphaNewer, 400L)
        repository.recordChapterRead(betaOlder, 200L)
        repository.recordChapterRead(betaNewer, 300L)

        val recent = repository.recentChapters(books)

        assertEquals(listOf("alpha-2.cbz", "beta-2.cbz"), recent.map { it.book.file.name })
        assertEquals(listOf(400L, 300L), recent.map { it.lastReadAt })
        val preferences = context.getSharedPreferences("manga-reader", Context.MODE_PRIVATE)
        assertEquals(100L, preferences.getLong("history:alpha-1.cbz", 0L))
        assertEquals(400L, preferences.getLong("history:alpha-2.cbz", 0L))
        assertEquals(200L, preferences.getLong("history:beta-1.cbz", 0L))
        assertEquals(300L, preferences.getLong("history:beta-2.cbz", 0L))
    }

    @Test
    fun recentChaptersIsEmptyWhenNoChapterHasBeenRead() {
        assertTrue(repository.recentChapters(listOf(book("unread.cbz", "Unread", "Chapter 1"))).isEmpty())
    }

    private fun book(name: String, title: String, chapter: String) = MangaBook(
        file = File(context.filesDir, name),
        title = title,
        chapter = chapter,
        pageEntries = listOf("page.png"),
        lastPageIndex = 0
    )
}

package com.ishar.mangahero.data

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class PageEntriesCacheTest {
    @Test
    fun weightedLruStaysWithinBudgetAndEvictsLeastRecentlyUsed() {
        val directory = Files.createTempDirectory("page-entry-cache-").toFile()
        try {
            val first = File(directory, "first.cbz").apply { writeText("first") }
            val second = File(directory, "second.cbz").apply { writeText("second") }
            val third = File(directory, "third.cbz").apply { writeText("third") }
            val cache = PageEntriesCache(maxBytes = 260)

            cache.put(PageEntriesCacheKey.forFile(first), listOf("a.jpg"))
            cache.put(PageEntriesCacheKey.forFile(second), listOf("b.jpg"))
            assertEquals(listOf("a.jpg"), cache.get(PageEntriesCacheKey.forFile(first)))
            cache.put(PageEntriesCacheKey.forFile(third), listOf("c.jpg"))

            assertTrue(cache.sizeBytes() <= 260)
            assertEquals(listOf("a.jpg"), cache.get(PageEntriesCacheKey.forFile(first)))
            assertNull(cache.get(PageEntriesCacheKey.forFile(second)))
            assertEquals(listOf("c.jpg"), cache.get(PageEntriesCacheKey.forFile(third)))

            cache.invalidate(first)
            assertNull(cache.get(PageEntriesCacheKey.forFile(first)))
            assertTrue(cache.sizeBytes() <= 260)
        } finally {
            directory.deleteRecursively()
        }
    }

    @Test
    fun fileSizeAndModifiedTimeArePartOfCacheKey() {
        val directory = Files.createTempDirectory("page-entry-cache-key-").toFile()
        try {
            val file = File(directory, "chapter.cbz").apply { writeText("one") }
            val oldKey = PageEntriesCacheKey.forFile(file)
            file.writeText("two-two")
            assertTrue(file.setLastModified(oldKey.modified + 5_000L))

            val newKey = PageEntriesCacheKey.forFile(file)
            assertNotEquals(oldKey, newKey)
            val cache = PageEntriesCache(maxBytes = 260)
            cache.put(oldKey, listOf("old.jpg"))
            assertNull(cache.get(newKey))
        } finally {
            directory.deleteRecursively()
        }
    }
}

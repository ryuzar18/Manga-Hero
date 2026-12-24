package com.ishar.mangahero.data

import android.util.LruCache
import java.io.File

internal const val MAX_PAGE_ENTRIES_CACHE_BYTES = 16 * 1024 * 1024

internal data class PageEntriesCacheKey(
    val identityPath: String,
    val size: Long,
    val modified: Long
) {
    companion object {
        fun forFile(file: File): PageEntriesCacheKey = PageEntriesCacheKey(
            identityPath = runCatching { file.canonicalPath }.getOrDefault(file.absolutePath),
            size = file.length(),
            modified = file.lastModified()
        )
    }
}

/** LRU for recently used page-name lists with a conservative byte estimate, not a book-count cap. */
internal class PageEntriesCache(maxBytes: Int = MAX_PAGE_ENTRIES_CACHE_BYTES) {
    private val cache = object : LruCache<PageEntriesCacheKey, List<String>>(maxBytes) {
        override fun sizeOf(key: PageEntriesCacheKey, value: List<String>): Int = estimateBytes(value)
    }

    init {
        require(maxBytes > 0) { "Page-entry cache budget must be positive." }
    }

    fun get(key: PageEntriesCacheKey): List<String>? = cache.get(key)

    fun put(key: PageEntriesCacheKey, entries: List<String>) {
        cache.put(key, entries)
    }

    fun invalidate(file: File) {
        val identityPath = PageEntriesCacheKey.forFile(file).identityPath
        cache.snapshot().keys
            .filter { it.identityPath == identityPath }
            .forEach(cache::remove)
    }

    fun clear() = cache.evictAll()

    fun sizeBytes(): Int = cache.size()

    private fun estimateBytes(entries: List<String>): Int {
        val estimatedBytes = 64L + entries.size * 8L + entries.sumOf { 40L + it.length * 2L }
        return estimatedBytes.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}

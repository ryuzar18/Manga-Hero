package com.ishar.mangahero.data

import android.graphics.Bitmap
import android.util.LruCache

/**
 * Small byte-budgeted cache of decoded vertical-reader pages so scrolling back does not
 * re-read and re-decode the archive. Bitmaps are never recycled here: Compose may still be
 * drawing an evicted one, so eviction just drops the reference and the GC reclaims it.
 */
internal object VerticalPageCache {
    private val budgetBytes: Int =
        minOf(48L * 1024 * 1024, Runtime.getRuntime().maxMemory() / 8).toInt()

    private val cache = object : LruCache<String, Bitmap>(budgetBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            value.allocationByteCount.coerceAtLeast(1)
    }

    fun key(path: String, pageIndex: Int, targetWidth: Int): String = "$path|$pageIndex|$targetWidth"

    fun get(key: String): Bitmap? = cache.get(key)

    fun put(key: String, bitmap: Bitmap) {
        cache.put(key, bitmap)
    }

    fun clear() = cache.evictAll()
}

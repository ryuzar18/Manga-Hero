package com.ishar.mangahero.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.coroutines.coroutineContext
import kotlin.math.min
import kotlin.math.sqrt

/**
 * Shared page-decode budget (1.8.0, adopted from the open-source reader research:
 * Mihon caps decoder parallelism at 3). Prefetch bursts on phone + TV paths share
 * this one limiter so concurrent region decodes cannot thrash memory.
 */
internal object PageDecodeLimiter {
    private val permits = Semaphore(3)
    suspend fun <T> withPermit(block: suspend () -> T): T = permits.withPermit { block() }
}

/** Untrusted-image guard: a single page claiming more pixels than this is rejected
 *  before any full decode (decompression-bomb sanity bound, ~10x real page sizes). */
internal const val MAX_PAGE_PIXELS = 200_000_000L

/** Conservative GPU texture side limit (SSIV's SAFE_TEXTURE_LIMIT rule): the rendered
 *  composite never exceeds this on either side, so old TV GPUs cannot fail the upload. */
internal const val MAX_BITMAP_SIDE = 2048.0

/** The unchanged v2.0.5 reflow rule, applied before any display resizing. */
fun planReflowPage(width: Int, height: Int, viewportWidth: Int, viewportHeight: Int): AdaptivePagePlan {
    require(viewportWidth > 0 && viewportHeight > 0)
    val count = MangaReflowLayout.bandCount(width, height, viewportWidth.toFloat() / viewportHeight)
    return AdaptivePagePlan(width, height, count == 1,
        MangaReflowLayout.bands(height, count).map { PageSlice(it.top, it.bottom) })
}

/**
 * Paged-reading plans (1.8.1): one plan per SCREEN. Bands are sized so three of
 * them side by side exactly fill the viewport width (band height =
 * pageWidth * 3 / viewportAspect); the page gets as many bands as that size
 * requires, and the bands are grouped into screens of 2–3 (never 1, never 4+).
 * Shorter tall pages that fit the band budget whole fall back to the legacy
 * single composite. Used by the phone and TV paged views and, since 1.10.5,
 * by horizontal auto-scroll, so auto-scroll screens match manual exactly.
 */
fun planReflowScreens(width: Int, height: Int, viewportWidth: Int, viewportHeight: Int): List<AdaptivePagePlan> {
    require(viewportWidth > 0 && viewportHeight > 0)
    if (!MangaReflowLayout.isTallPortrait(width, height)) {
        return listOf(planReflowPage(width, height, viewportWidth, viewportHeight))
    }
    val totalBands = MangaReflowLayout.screenBandCount(width, height, viewportWidth, viewportHeight)
    if (totalBands <= 1) return listOf(planReflowPage(width, height, viewportWidth, viewportHeight))
    return MangaReflowLayout.screenPlans(width, height, totalBands)
}

/**
 * Reproduces v2.0.5's single horizontal composite: contiguous bands, equal-width
 * slots, shorter bands vertically centered, no gutter adjustment or overlap.
 * Unlike v2.0.5, never downsamples the source to 2400px first. Native-resolution
 * 1024px tiles feed the final screen-fit raster directly, with a one-pixel filter
 * halo clipped to each tile's core. Memory is bounded without rejecting long pages
 * or allocating a giant source/composite bitmap. Only the final display fit scales
 * pixels; original archive bytes remain untouched. Not a zoomable/lossless export.
 */
suspend fun decodeReflowPage(bytes: ByteArray, plan: AdaptivePagePlan, displayWidth: Int, displayHeight: Int): Bitmap =
    PageDecodeLimiter.withPermit { decodeReflowPageImpl(bytes, plan, displayWidth, displayHeight) }

private suspend fun decodeReflowPageImpl(bytes: ByteArray, plan: AdaptivePagePlan, displayWidth: Int, displayHeight: Int): Bitmap {
    require(displayWidth > 0 && displayHeight > 0)
    require(plan.pageWidth.toLong() * plan.pageHeight <= MAX_PAGE_PIXELS) {
        "Page image is implausibly large (${plan.pageWidth}x${plan.pageHeight}); refusing to decode."
    }
    coroutineContext.ensureActive()
    val bandHeight = plan.slices.maxOf { it.height }
    val compositeWidth = plan.pageWidth.toDouble() * plan.slices.size
    val budgetScale = min(1.0, sqrt(8_000_000.0 / (displayWidth.toDouble() * displayHeight)))
    val scale = min(1.0, min(displayWidth * budgetScale / compositeWidth,
        displayHeight * budgetScale / bandHeight))
        // Texture-side guard: never render a composite wider/taller than the safe limit.
        .let { min(it, min(MAX_BITMAP_SIDE / compositeWidth, MAX_BITMAP_SIDE / bandHeight)) }
    val outputWidth = (compositeWidth * scale).toInt().coerceAtLeast(1)
    val outputHeight = (bandHeight * scale).toInt().coerceAtLeast(1)
    val result = Bitmap.createBitmap(outputWidth, outputHeight, Bitmap.Config.ARGB_8888)
    try {
        val decoder = BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
            ?: error("This image cannot be region decoded.")
        try {
            require(decoder.width >= plan.pageWidth && decoder.height >= plan.pageHeight)
            val canvas = Canvas(result)
            val paint = Paint(Paint.FILTER_BITMAP_FLAG)
            val sx = outputWidth / compositeWidth
            val sy = outputHeight.toDouble() / bandHeight
            val options = BitmapFactory.Options().apply {
                inSampleSize = 1
                inScaled = false
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            plan.slices.forEachIndexed { index, band ->
                val left = index.toDouble() * plan.pageWidth
                val top = (bandHeight - band.height) / 2 // v2.0.5 integer centering
                fun destination(rect: Rect) = RectF(
                    ((left + rect.left) * sx).toFloat(),
                    ((top + rect.top - band.top) * sy).toFloat(),
                    ((left + rect.right) * sx).toFloat(),
                    ((top + rect.bottom - band.top) * sy).toFloat())
                var y = band.top
                while (y < band.bottom) {
                    var x = 0
                    while (x < plan.pageWidth) {
                        coroutineContext.ensureActive()
                        val core = Rect(x, y, min(x + 1024, plan.pageWidth), min(y + 1024, band.bottom))
                        val region = Rect(
                            (core.left - 1).coerceAtLeast(0),
                            (core.top - 1).coerceAtLeast(band.top),
                            (core.right + 1).coerceAtMost(plan.pageWidth),
                            (core.bottom + 1).coerceAtMost(band.bottom))
                        val tile = decoder.decodeRegion(region, options) ?: error("Unable to decode page tile.")
                        try {
                            canvas.save()
                            canvas.clipRect(destination(core))
                            canvas.drawBitmap(tile, null, destination(region), paint)
                            canvas.restore()
                        } finally { tile.recycle() }
                        x = core.right
                    }
                    y = min(y + 1024, band.bottom)
                }
            }
        } finally { decoder.recycle() }
        coroutineContext.ensureActive()
        return result
    } catch (failure: Throwable) {
        result.recycle()
        throw failure
    }
}

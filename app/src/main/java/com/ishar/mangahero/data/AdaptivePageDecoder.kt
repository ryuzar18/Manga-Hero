package com.ishar.mangahero.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.min

/** One decoder owns one page; callers may safely close it in a finally block. */
class AdaptivePageDecoder(private val bytes: ByteArray) : AutoCloseable {
    private var decoder: BitmapRegionDecoder?
    val width: Int
    val height: Int

    init {
        val bounds = BitmapFactory.Options().also { it.inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0) { "Image has no decodable bounds." }
        width = bounds.outWidth; height = bounds.outHeight
        decoder = BitmapRegionDecoder.newInstance(bytes, 0, bytes.size, false)
    }

    fun preview(maxDimension: Int = 640): Bitmap? = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply {
        inSampleSize = sampleFor(max(width, height), maxDimension)
        inPreferredConfig = Bitmap.Config.ARGB_8888
    })

    suspend fun plan(viewportWidthPx: Int, viewportHeightPx: Int): AdaptivePagePlan {
        coroutineContext.ensureActive()
        val preview = preview()
        val gutters = try {
            preview?.let { bitmap ->
                val white = FloatArray(bitmap.height); val dark = FloatArray(bitmap.height); val variance = FloatArray(bitmap.height)
                val pixels = IntArray(bitmap.width)
                for (y in 0 until bitmap.height) {
                    coroutineContext.ensureActive(); bitmap.getPixels(pixels, 0, bitmap.width, 0, y, bitmap.width, 1)
                    var sum = 0f; for (p in pixels) sum += luminance(p)
                    val mean = sum / bitmap.width; var varianceSum = 0f
                    for (p in pixels) { val d = luminance(p) - mean; varianceSum += d * d }
                    white[y] = pixels.count { luminance(it) > .93f }.toFloat() / bitmap.width
                    dark[y] = pixels.count { luminance(it) < .07f }.toFloat() / bitmap.width
                    variance[y] = kotlin.math.sqrt(varianceSum / bitmap.width)
                }
                selectGutterRows(white, variance, height, width, rowDarkness = dark)
            }.orEmpty()
        } finally { preview?.recycle() }
        coroutineContext.ensureActive()
        return planAdaptivePage(width, height, viewportWidthPx, viewportHeightPx, gutters)
    }

    /** Decode one sequential crop. A small overlap conceals resampling seams at cuts. */
    suspend fun decode(slice: PageSlice, viewportWidthPx: Int, viewportHeightPx: Int, overlapFraction: Float = .03f): Bitmap =
        PageDecodeLimiter.withPermit { decodeRegion(expandedRect(slice, overlapFraction), viewportWidthPx, viewportHeightPx) }

    suspend fun decodeRegion(region: Rect, desiredWidthPx: Int, desiredHeightPx: Int): Bitmap {
        coroutineContext.ensureActive()
        val safe = Rect(region)
        require(safe.intersect(0, 0, width, height) && !safe.isEmpty) { "Empty page region" }
        val pixels = safe.width().toLong() * safe.height().toLong()
        if (pixels > MAX_CROP_PIXELS) {
            throw IllegalStateException("Crop too large to decode safely ($pixels pixels); skip this page.")
        }
        // Crops are intentionally decoded at source resolution. Downsampling here
        // loses the detail the reader is meant to preserve; the bounded guard above
        // rejects unsafe crops instead of falling back to a whole-page decode.
        val result = decoder?.decodeRegion(safe, BitmapFactory.Options().apply {
            inSampleSize = 1; inPreferredConfig = Bitmap.Config.ARGB_8888
        }) ?: throw IllegalStateException("Page decoder is closed")
        return try { coroutineContext.ensureActive(); result } catch (cancelled: kotlinx.coroutines.CancellationException) { result.recycle(); throw cancelled }
    }

    private fun expandedRect(slice: PageSlice, fraction: Float): Rect {
        require(slice.top >= 0 && slice.bottom <= height && slice.top < slice.bottom)
        val overlap = if (fraction <= 0f) 0 else max(1, (slice.height * fraction.coerceAtMost(.12f)).toInt())
        return Rect(0, (slice.top - overlap).coerceAtLeast(0), width, (slice.bottom + overlap).coerceAtMost(height))
    }
    override fun close() { decoder?.recycle(); decoder = null }
    private companion object { const val MAX_CROP_PIXELS = 16_000_000L }

    private fun sampleFor(longEdge: Int, maxDimension: Int): Int { var s = 1; while (longEdge / (s * 2) >= maxDimension) s *= 2; return s }
    private fun luminance(p: Int): Float = (.299f * ((p shr 16) and 255) + .587f * ((p shr 8) and 255) + .114f * (p and 255)) / 255f
}

package com.ishar.mangahero.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.ishar.mangahero.data.AdaptivePageDecoder
import com.ishar.mangahero.data.AdaptivePagePlan
import kotlinx.coroutines.ensureActive
import kotlin.coroutines.coroutineContext
import kotlin.math.min
import kotlin.math.sqrt


/**
 * Decodes one whole page for the continuous TV view at [targetWidth]. Unlike the phone decoder it
 * keeps at least that many pixels across (then scales DOWN with filtering), so the TV is never
 * asked to enlarge a half-resolution decode and look soft. Capped at [maxPixels] for memory.
 */
internal fun decodeExternalVerticalPage(bytes: ByteArray, targetWidth: Int, maxPixels: Int = 6_000_000): Bitmap {
    require(targetWidth > 0)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "This page is not a readable image." }
    var sample = 1
    while (bounds.outWidth / (sample * 2) >= targetWidth) sample *= 2
    while (bounds.outWidth.toDouble() * bounds.outHeight / (sample.toDouble() * sample) > maxPixels) sample *= 2
    val decoded = BitmapFactory.decodeByteArray(
        bytes, 0, bytes.size,
        BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inScaled = false
        }
    ) ?: error("This page could not be decoded.")
    if (decoded.width <= targetWidth) return decoded
    val height = (decoded.height.toLong() * targetWidth / decoded.width).toInt().coerceAtLeast(1)
    val scaled = Bitmap.createScaledBitmap(decoded, targetWidth, height, true)
    if (scaled !== decoded) decoded.recycle()
    return scaled
}

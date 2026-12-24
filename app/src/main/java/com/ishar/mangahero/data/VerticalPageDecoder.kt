package com.ishar.mangahero.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory

/** Decode one original page for a width-fit continuous reader, capped at eight million pixels. */
fun decodeVerticalPage(
    bytes: ByteArray,
    targetWidth: Int,
    maxPixels: Int = 8_000_000,
    config: Bitmap.Config = Bitmap.Config.ARGB_8888
): Bitmap {
    require(targetWidth > 0)
    require(maxPixels > 0)
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    require(bounds.outWidth > 0 && bounds.outHeight > 0) { "This page is not a readable image." }

    var sample = 1
    while (bounds.outWidth.toDouble() / sample > targetWidth ||
        bounds.outWidth.toDouble() * bounds.outHeight / (sample.toDouble() * sample) > maxPixels
    ) {
        sample *= 2
    }
    return BitmapFactory.decodeByteArray(
        bytes,
        0,
        bytes.size,
        BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = config
            inScaled = false
        }
    ) ?: error("This page could not be decoded.")
}

/**
 * Decode for on-screen display. Prefers a HARDWARE bitmap, which lives in graphics memory
 * instead of the Java heap (far less OOM risk) and needs no texture upload on first draw.
 * Falls back to a normal ARGB_8888 bitmap if the device or image can't do that.
 */
fun decodeVerticalPageForDisplay(bytes: ByteArray, targetWidth: Int, maxPixels: Int = 8_000_000): Bitmap =
    try {
        decodeVerticalPage(bytes, targetWidth, maxPixels, Bitmap.Config.HARDWARE)
    } catch (_: Exception) {
        decodeVerticalPage(bytes, targetWidth, maxPixels, Bitmap.Config.ARGB_8888)
    }

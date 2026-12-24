package com.ishar.mangahero.data

import android.graphics.Bitmap
import java.io.ByteArrayOutputStream
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class VerticalPageDecoderTest {
    @Test
    fun tallPageIsDownsampledToReaderWidth() {
        val source = Bitmap.createBitmap(1600, 3200, Bitmap.Config.ARGB_8888)
        val bytes = source.toPngBytes()

        val decoded = decodeVerticalPage(bytes, targetWidth = 400)

        assertTrue(decoded.width <= 400)
        assertTrue(decoded.height > decoded.width)
        decoded.recycle()
        source.recycle()
    }

    @Test
    fun pagePixelCountIsCappedEvenWhenTargetWidthIsLarge() {
        val source = Bitmap.createBitmap(2000, 2000, Bitmap.Config.ARGB_8888)
        val bytes = source.toPngBytes()

        val decoded = decodeVerticalPage(bytes, targetWidth = 2000, maxPixels = 250_000)

        assertTrue(decoded.width.toLong() * decoded.height <= 250_000L)
        decoded.recycle()
        source.recycle()
    }

    private fun Bitmap.toPngBytes(): ByteArray = ByteArrayOutputStream().use { output ->
        check(compress(Bitmap.CompressFormat.PNG, 100, output))
        output.toByteArray()
    }
}

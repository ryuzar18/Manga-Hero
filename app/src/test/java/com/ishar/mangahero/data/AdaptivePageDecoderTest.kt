package com.ishar.mangahero.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Rect
import androidx.test.core.app.ApplicationProvider
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Region-decoder tests use PixelRegionDecoderShadow: Robolectric's native
 * BitmapRegionDecoder shadow returns a blank bitmap and does not honor crops/sampling.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [PixelRegionDecoderShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdaptivePageDecoderTest {
    @Test fun decode_preserves_original_crop_content_and_bounds() = runBlocking {
        val source = Bitmap.createBitmap(64, 96, Bitmap.Config.ARGB_8888)
        Canvas(source).apply {
            drawColor(Color.RED)
            drawRect(0f, 32f, 64f, 64f, android.graphics.Paint().apply { color = Color.GREEN })
            drawRect(0f, 64f, 64f, 96f, android.graphics.Paint().apply { color = Color.BLUE })
        }
        AdaptivePageDecoder(source.encode()).use { decoder ->
            val result = decoder.decodeRegion(Rect(0, 32, 64, 64), 64, 32)
            assertEquals(64, result.width)
            assertEquals(32, result.height)
            assertEquals(Color.GREEN, result.getPixel(8, 8))
            result.recycle()
        }
    }

    @Test fun sequential_crops_preserve_source_order_and_bounds() = runBlocking {
        val source = Bitmap.createBitmap(8, 16, Bitmap.Config.ARGB_8888)
        Canvas(source).apply {
            drawColor(Color.RED)
            drawRect(0f, 8f, 8f, 16f, android.graphics.Paint().apply { color = Color.BLUE })
        }
        AdaptivePageDecoder(source.encode()).use { decoder ->
            val first = decoder.decode(PageSlice(0, 8), 8, 8, overlapFraction = 0f)
            val second = decoder.decode(PageSlice(8, 16), 8, 8, overlapFraction = 0f)
            assertEquals(Color.RED, first.getPixel(2, 2))
            assertEquals(Color.BLUE, second.getPixel(2, 2))
            first.recycle(); second.recycle()
        }
    }

    @Test fun full_tall_page_is_downsampled_to_fit_scale() = runBlocking {
        val source = Bitmap.createBitmap(100, 30000, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.MAGENTA)
        AdaptivePageDecoder(source.encode()).use { decoder ->
            val result = decoder.decodeRegion(Rect(0, 0, 100, 30000), 3840, 2160)
            assertEquals(100, result.width)
            assertEquals(30000, result.height)
            result.recycle()
        }
    }

    @Test fun zoom_decode_region_retains_detail_demand() = runBlocking {
        val source = Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.YELLOW)
        AdaptivePageDecoder(source.encode()).use { decoder ->
            val result = decoder.decodeRegion(Rect(64, 64, 192, 192), 512, 512)
            assertEquals(128, result.width)
            assertEquals(128, result.height)
            result.recycle()
        }
    }

    private fun Bitmap.encode(): ByteArray = ByteArrayOutputStream().also {
        compress(Bitmap.CompressFormat.PNG, 100, it)
        recycle()
    }.toByteArray()
}

package com.ishar.mangahero.data

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], shadows = [PixelRegionDecoderShadow::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReflowPageDecoderTest {
    @Test fun plan_matches_original_reflow_formula_for_varied_aspects_and_sizes() {
        listOf(
            Triple(800, 2500, 1.3f),
            Triple(800, 2500, 2.0f),
            Triple(800, 6400, 2.0f),
            Triple(1600, 900, 2.0f),
            Triple(997, 3333, 1.777f),
        ).forEach { (width, height, aspect) ->
            val plan = planReflowPage(width, height, (aspect * 1000).toInt(), 1000)
            val count = MangaReflowLayout.bandCount(width, height, aspect)
            assertEquals(count, plan.slices.size)
            assertEquals(List(count) { PageSlice(it * height / count, (it + 1) * height / count) }, plan.slices)
            assertEquals(count == 1, plan.wholePage)
        }
    }

    @Test fun tall_page_threshold_is_any_portrait_page() {
        assertEquals(1, planReflowPage(100, 100, 1000, 1000).slices.size)
        assertTrue(planReflowPage(100, 101, 1000, 1000).slices.size >= 2)
    }

    @Test fun composite_matches_reference_canvas_with_integer_vertical_centering() = runBlocking {
        val source = Bitmap.createBitmap(8, 10, Bitmap.Config.ARGB_8888)
        for (y in 0 until source.height) for (x in 0 until source.width) {
            source.setPixel(x, y, Color.rgb(y * 17, x * 19, (x + y) * 11))
        }
        val plan = AdaptivePagePlan(8, 10, false, listOf(PageSlice(0, 3), PageSlice(3, 7), PageSlice(7, 10)))
        val expected = Bitmap.createBitmap(24, 4, Bitmap.Config.ARGB_8888)
        val reference = Canvas(expected)
        plan.slices.forEachIndexed { index, band ->
            val top = (4 - band.height) / 2
            reference.drawBitmap(source, Rect(0, band.top, 8, band.bottom),
                Rect(index * 8, top, (index + 1) * 8, top + band.height), Paint())
        }
        val actual = decodeReflowPage(source.png(), plan, 24, 4)
        assertBitmapEquals(expected, actual)
        source.recycle(); expected.recycle(); actual.recycle()
    }

    @Test fun native_resolution_detail_survives_without_old_2400_downsample() = runBlocking {
        val source = Bitmap.createBitmap(3000, 1000, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.WHITE)
        // A one-pixel native stripe beyond the old 2400px source ceiling.
        source.setPixel(2501, 500, Color.BLACK)
        val plan = AdaptivePagePlan(3000, 1000, true, listOf(PageSlice(0, 1000)))
        val actual = decodeReflowPage(source.png(), plan, 3000, 1000)
        assertEquals(Color.BLACK, actual.getPixel(2501, 500))
        assertEquals(Color.WHITE, actual.getPixel(2500, 500))
        source.recycle(); actual.recycle()
    }

    @Test fun tile_boundaries_at_1024_have_no_missing_rows_or_columns() = runBlocking {
        val source = Bitmap.createBitmap(2050, 2050, Bitmap.Config.ARGB_8888)
        for (y in 0 until source.height) for (x in 0 until source.width) {
            source.setPixel(x, y, Color.rgb(x and 255, y and 255, (x xor y) and 255))
        }
        val plan = AdaptivePagePlan(2050, 2050, false, listOf(PageSlice(0, 1025), PageSlice(1025, 2050)))
        val actual = decodeReflowPage(source.png(), plan, 4100, 1025)
        listOf(1023, 1024, 1025, 2047, 2048, 2049, 3071, 3072, 4095, 4096, 4099).forEach { x ->
            listOf(0, 1, 511, 512, 1023, 1024).forEach { y ->
                val sourceX = x % 2050
                val sourceY = if (x < 2050) y else y + 1025
                if (sourceX < source.width && sourceY < source.height) {
                    assertEquals("seam at $x,$y", source.getPixel(sourceX, sourceY), actual.getPixel(x, y))
                }
            }
        }
        source.recycle(); actual.recycle()
    }

    @Test fun source_region_over_16m_pixels_is_decoded_when_display_fit_is_small() = runBlocking {
        val source = Bitmap.createBitmap(4096, 4096, Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.rgb(12, 34, 56))
        val plan = AdaptivePagePlan(4096, 4096, true, listOf(PageSlice(0, 4096)))
        val actual = decodeReflowPage(source.png(), plan, 64, 64)
        assertEquals(64, actual.width)
        assertEquals(64, actual.height)
        assertEquals(Color.rgb(12, 34, 56), actual.getPixel(32, 32))
        source.recycle(); actual.recycle()
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalid_viewport_is_rejected() {
        planReflowPage(100, 100, 0, 100)
    }

    private fun Bitmap.png(): ByteArray = ByteArrayOutputStream().also {
        compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()

    private fun assertBitmapEquals(expected: Bitmap, actual: Bitmap) {
        assertEquals(expected.width, actual.width)
        assertEquals(expected.height, actual.height)
        for (y in 0 until expected.height) for (x in 0 until expected.width) {
            assertEquals("pixel $x,$y", expected.getPixel(x, y), actual.getPixel(x, y))
        }
    }
}

package com.ishar.mangahero.ui

import android.graphics.Bitmap
import android.graphics.Color
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.runBlocking
import com.ishar.mangahero.data.PixelRegionDecoderShadow
import com.ishar.mangahero.data.decodeReflowPage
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
class ExternalCompositeTest {
    @Test
    fun tv_plan_preserves_every_source_row_and_edge_in_reading_order() = runBlocking {
        // 24x4 makes the TV planner choose three 8px-wide slots at scale 1.
        val source = fixture(width = 8, height = 10)
        val plan = planExternalPage(8, 10, 24, 4)
        assertEquals(listOf(0, 3, 6), plan.slices.map { it.top })
        assertEquals(listOf(3, 3, 4), plan.slices.map { it.height })
        assertContiguous(plan)

        val actual = decodeReflowPage(source.png(), plan, 24, 4)
        assertEquals(24, actual.width)
        assertEquals(4, actual.height)
        plan.slices.forEachIndexed { slot, band ->
            val verticalOffset = (4 - band.height) / 2
            for (sourceY in band.top until band.bottom) {
                val outputY = verticalOffset + sourceY - band.top
                for (sourceX in 0 until source.width) {
                    assertEquals(
                        "source ($sourceX,$sourceY) moved/cropped at output (${slot * source.width + sourceX},$outputY)",
                        source.getPixel(sourceX, sourceY),
                        actual.getPixel(slot * source.width + sourceX, outputY),
                    )
                }
            }
        }
        source.recycle()
        actual.recycle()
    }

    @Test
    fun external_composites_cover_different_tv_counts_and_wide_whole_page() = runBlocking {
        val source = fixture(width = 8, height = 10)
        listOf(
            Triple(24, 4, 3), // split TV layout
            Triple(16, 16, 1), // whole page on a squarer TV viewport
        ).forEach { (displayWidth, displayHeight, expectedCount) ->
            val plan = planExternalPage(source.width, source.height, displayWidth, displayHeight)
            assertEquals(expectedCount, plan.slices.size)
            assertContiguous(plan)
            val actual = decodeReflowPage(source.png(), plan, displayWidth, displayHeight)
            assertTrue("retained output must be non-empty", actual.width > 0 && actual.height > 0)
            assertTrue("retained output exceeds 8 million pixels", actual.width.toLong() * actual.height <= 8_000_000L)
            val scaleX = actual.width.toDouble() / (source.width * plan.slices.size)
            val scaleY = actual.height.toDouble() / plan.slices.maxOf { it.height }
            val roundingTolerance = 1.0 / minOf(source.width * plan.slices.size, plan.slices.maxOf { it.height }) + 1e-9
            assertTrue("source/output scale mismatch: $scaleX vs $scaleY", kotlin.math.abs(scaleX - scaleY) <= roundingTolerance)
            actual.recycle()
        }
        source.recycle()

        // A genuinely wide source page remains whole on a wide TV viewport.
        val wideSource = fixture(width = 16, height = 4)
        val widePlan = planExternalPage(16, 4, 40, 5)
        assertEquals(1, widePlan.slices.size)
        assertTrue(widePlan.wholePage)
        assertContiguous(widePlan)
        val wideActual = decodeReflowPage(wideSource.png(), widePlan, 40, 5)
        assertTrue(wideActual.width.toLong() * wideActual.height <= 8_000_000L)
        wideActual.recycle()
        wideSource.recycle()
    }

    @Test
    fun four_k_tv_plan_retains_output_under_budget_without_source_region_loss() = runBlocking {
        val source = fixture(width = 32, height = 128)
        val plan = planExternalPage(source.width, source.height, 3840, 2160)
        assertContiguous(plan)
        val actual = decodeReflowPage(source.png(), plan, 3840, 2160)
        assertTrue(actual.width.toLong() * actual.height <= 8_000_000L)
        assertTrue(actual.width.toDouble() / (source.width * plan.slices.size) > 0.0)
        assertTrue(actual.height.toDouble() / plan.slices.maxOf { it.height } > 0.0)
        actual.recycle()
        source.recycle()
    }

    private fun assertContiguous(plan: com.ishar.mangahero.data.AdaptivePagePlan) {
        assertEquals(0, plan.slices.first().top)
        assertEquals(plan.pageHeight, plan.slices.last().bottom)
        assertTrue(plan.slices.all { it.top < it.bottom })
        assertTrue(plan.slices.zipWithNext().all { (left, right) -> left.bottom == right.top })
    }

    private fun fixture(width: Int, height: Int): Bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
        for (y in 0 until height) for (x in 0 until width) {
            bitmap.setPixel(x, y, when (x) {
                0 -> Color.rgb(240, y * 17 % 256, 20) // left edge marker
                width - 1 -> Color.rgb(20, y * 17 % 256, 240) // right edge marker
                else -> Color.rgb(y * 17 % 256, x * 23 % 256, (x + y) * 11 % 256)
            })
        }
    }

    private fun Bitmap.png(): ByteArray = ByteArrayOutputStream().also {
        compress(Bitmap.CompressFormat.PNG, 100, it)
    }.toByteArray()
}

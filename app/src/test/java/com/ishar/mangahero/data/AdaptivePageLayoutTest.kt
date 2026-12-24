package com.ishar.mangahero.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdaptivePageLayoutTest {
    @Test fun readable_page_stays_whole() {
        val plan = planAdaptivePage(3840, 2160, 3840, 2160)
        assertTrue(plan.wholePage)
        assertEquals(listOf(PageSlice(0, 2160)), plan.slices)
    }

    @Test fun readability_decision_changes_with_viewport_proportion() {
        val portraitViewport = planAdaptivePage(1200, 2400, 1000, 1000)
        val wideViewport = planAdaptivePage(1200, 2400, 2000, 1000)
        assertTrue(portraitViewport.wholePage)
        assertFalse(wideViewport.wholePage)
        assertTrue(wideViewport.slices.size > 1)
    }

    @Test fun wide_page_stays_whole_even_when_it_is_not_readable_enough() {
        val plan = planAdaptivePage(500, 300, 1920, 1080)
        assertTrue(plan.wholePage)
        assertEquals(listOf(PageSlice(0, 300)), plan.slices)
    }

    @Test fun slices_are_monotonic_and_cover_every_row() {
        val plan = planAdaptivePage(2160, 11000, 3840, 2160)
        assertFalse(plan.wholePage)
        assertTrue(plan.slices.size > 1)
        assertEquals((0 until plan.slices.size - 1).map { plan.slices[it].bottom }, plan.slices.drop(1).map { it.top })
    }

    @Test fun gutter_cuts_are_exact_and_remain_gap_free() {
        val plan = planAdaptivePage(2160, 9000, 3840, 2160, gutterRows = listOf(1150, 2200, 3000))
        assertEquals(listOf(0, 1150, 2200, 3375, 4500, 5625, 6750, 7875, 9000),
            listOf(plan.slices.first().top) + plan.slices.map { it.bottom })
    }

    @Test fun slice_count_targets_viewport_aspect_and_varies_with_height() {
        assertEquals(1, planAdaptivePage(3840, 2160, 3840, 2160).slices.size)
        assertTrue(planAdaptivePage(1200, 6000, 1920, 1080).slices.size >
            planAdaptivePage(1200, 3000, 1920, 1080).slices.size)
        assertEquals(8, planAdaptivePage(1200, 6000, 1280, 800).slices.size)
        assertEquals(9, planAdaptivePage(1200, 6000, 1920, 1080).slices.size)
    }

    @Test fun tall_pages_have_more_than_four_slices() {
        val plan = planAdaptivePage(2160, 30000, 3840, 2160)
        assertFalse(plan.wholePage)
        assertTrue(plan.slices.size > 4)
    }

    @Test fun wide_short_high_resolution_page_stays_whole_without_upscale() {
        val plan = planAdaptivePage(10000, 3000, 3840, 2160)
        assertTrue(plan.wholePage)
        assertEquals(listOf(PageSlice(0, 3000)), plan.slices)
    }

    @Test fun one_slice_boundary_can_be_not_whole_page() {
        val plan = planAdaptivePage(1, 1, 11, 10)
        assertFalse(plan.wholePage)
        assertEquals(listOf(PageSlice(0, 1)), plan.slices)
    }

    @Test fun one_row_page_never_forces_two_invalid_slices() {
        val plan = planAdaptivePage(100, 1, 3840, 2160)
        assertEquals(listOf(PageSlice(0, 1)), plan.slices)
    }

    @Test fun dark_and_light_uniform_rows_are_gutters() {
        val whitespace = floatArrayOf(0f, .01f, .5f, .99f, 1f)
        val variance = floatArrayOf(.3f, .01f, .3f, .01f, .3f)
        val darkness = floatArrayOf(0f, .99f, 0f, 0f, 0f)
        assertEquals(listOf(1500, 3500), selectGutterRows(whitespace, variance, 5000, 1000, rowDarkness = darkness))
        assertTrue(selectGutterRows(floatArrayOf(0f), floatArrayOf(0f), 1000, 1000).isEmpty())
    }

    @Test fun gutter_cap_is_distributed_across_page() {
        val whitespace = FloatArray(10) { .99f }
        val variance = FloatArray(10) { .01f }
        val rows = selectGutterRows(whitespace, variance, 10000, 1000, maxRows = 3)
        assertEquals(3, rows.size)
        assertTrue(rows.first() < 3000)
        assertTrue(rows.last() > 7000)
    }
}

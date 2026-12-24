package com.ishar.mangahero.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Ishar's on-screen slice rule (2026-12-07, corrected): at most 3 slices visible
 * per screen, never a screen with only 1 slice, groups balanced across screens.
 * These are pure-function tests; no Android runtime needed.
 */
class ReflowScreensTest {

    @Test fun band_groups_match_the_spec_examples() {
        assertEquals(listOf(2), MangaReflowLayout.screenBandGroups(2))
        assertEquals(listOf(3), MangaReflowLayout.screenBandGroups(3))
        assertEquals(listOf(2, 2), MangaReflowLayout.screenBandGroups(4))
        assertEquals(listOf(3, 2), MangaReflowLayout.screenBandGroups(5))
        assertEquals(listOf(3, 3), MangaReflowLayout.screenBandGroups(6))
        assertEquals(listOf(3, 2, 2), MangaReflowLayout.screenBandGroups(7))
        assertEquals(listOf(3, 3, 2), MangaReflowLayout.screenBandGroups(8))
        assertEquals(listOf(3, 3, 3), MangaReflowLayout.screenBandGroups(9))
        assertEquals(listOf(3, 3, 2, 2), MangaReflowLayout.screenBandGroups(10))
        assertEquals(listOf(3, 3, 3, 2), MangaReflowLayout.screenBandGroups(11))
    }

    @Test fun band_groups_never_produce_a_lone_or_overfull_screen() {
        for (total in 2..30) {
            val groups = MangaReflowLayout.screenBandGroups(total)
            assertEquals("sum for total $total", total, groups.sum())
            assertTrue("every group in 2..3 for total $total", groups.all { it in 2..3 })
            assertTrue("balanced for total $total", (groups.maxOrNull() ?: 0) - (groups.minOrNull() ?: 0) <= 1)
            assertEquals("larger groups first for total $total", groups.sortedDescending(), groups)
        }
        assertEquals(listOf(1), MangaReflowLayout.screenBandGroups(1))
    }

    @Test fun band_count_sizes_three_across_to_fill_the_viewport() {
        // Phone landscape 2400x1080: band target height = 800 * 3 * 1080 / 2400 = 1080.
        assertEquals(10, MangaReflowLayout.screenBandCount(800, 10400, 2400, 1080))
        assertEquals(4, MangaReflowLayout.screenBandCount(800, 3400, 2400, 1080))
        assertEquals(2, MangaReflowLayout.screenBandCount(800, 2000, 2400, 1080))
        assertEquals(1, MangaReflowLayout.screenBandCount(800, 1000, 2400, 1080))
        // TV 1920x1080: band target height = 800 * 3 * 1080 / 1920 = 1350.
        assertEquals(8, MangaReflowLayout.screenBandCount(800, 10400, 1920, 1080))
    }

    @Test fun very_tall_page_spans_balanced_full_coverage_screens() {
        val plans = planReflowScreens(800, 10400, 2400, 1080)
        assertEquals(listOf(3, 3, 2, 2), plans.map { it.slices.size })
        // The screens together cover the page exactly once, in order.
        val all = plans.flatMap { it.slices }
        assertEquals(0, all.first().top)
        assertEquals(10400, all.last().bottom)
        assertTrue(all.zipWithNext().all { (a, b) -> a.bottom == b.top })
        assertTrue(plans.none { it.wholePage })
        assertTrue(plans.all { plan -> plan.slices.zipWithNext().all { (a, b) -> a.bottom == b.top } })
    }

    @Test fun moderately_tall_page_lands_on_one_or_two_screens() {
        val twoScreens = planReflowScreens(800, 3400, 2400, 1080)
        assertEquals(listOf(2, 2), twoScreens.map { it.slices.size })
        val oneScreen = planReflowScreens(800, 2000, 2400, 1080)
        assertEquals(1, oneScreen.size)
        assertEquals(2, oneScreen.single().slices.size)
    }

    @Test fun ordinary_manga_page_is_banded_into_two_on_one_screen() {
        // The 2026-12-08 field case: ratio ≈1.11 (1000x1111). Under the old 1.2
        // gate it stayed one small whole page; now it is 2 bands on one screen.
        val plans = planReflowScreens(1000, 1111, 2400, 1080)
        assertEquals(1, plans.size)
        assertEquals(2, plans.single().slices.size)
        assertFalse(plans.single().wholePage)
        val mild = planReflowScreens(800, 900, 2400, 1080)
        assertEquals(1, mild.size)
        assertEquals(2, mild.single().slices.size)
    }

    @Test fun square_page_stays_whole() {
        val plans = planReflowScreens(1000, 1000, 2400, 1080)
        assertEquals(1, plans.size)
        assertTrue(plans.single().wholePage)
        assertEquals(1, plans.single().slices.size)
    }

    @Test fun short_and_landscape_pages_stay_whole() {
        val barelyTall = planReflowScreens(800, 1000, 2400, 1080)
        assertEquals(1, barelyTall.size)
        val landscape = planReflowScreens(1600, 900, 2400, 1080)
        assertEquals(1, landscape.size)
        assertTrue(landscape.single().wholePage)
        assertFalse(landscape.single().slices.isEmpty())
    }

    @Test fun screen_plans_cover_the_page_for_any_band_total() {
        for (total in 2..12) {
            val plans = MangaReflowLayout.screenPlans(800, 7000, total)
            assertEquals(MangaReflowLayout.screenBandGroups(total), plans.map { it.slices.size })
            val all = plans.flatMap { it.slices }
            assertEquals(total, all.size)
            assertEquals(0, all.first().top)
            assertEquals(7000, all.last().bottom)
        }
    }
}

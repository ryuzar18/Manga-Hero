package com.ishar.mangahero.ui

import com.ishar.mangahero.data.PageSlice
import com.ishar.mangahero.data.planReflowPage
import kotlin.math.ceil
import kotlin.math.min
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Pure tests for the TV-specific external-page planner. */
class ExternalPageLayoutTest {
    @Test
    fun chooses_the_brute_force_optimum_for_small_dimensions() {
        for (pageWidth in 1..12) for (pageHeight in 1..18) {
            for (displayWidth in listOf(1, 3, 8, 16)) for (displayHeight in listOf(1, 4, 9)) {
                val plan = planExternalPage(pageWidth, pageHeight, displayWidth, displayHeight)
                assertEquals(
                    "${pageWidth}x$pageHeight on ${displayWidth}x$displayHeight",
                    bruteForceBestCount(pageWidth, pageHeight, displayWidth, displayHeight),
                    plan.slices.size,
                )
            }
        }
    }

    @Test
    fun exhaustive_optimum_handles_a_late_ceil_plateau_crossing() {
        // n=34 beats n=32: ceil(H/n) falls from 4 to 3 after the
        // width/height crossing estimate, so a square-root bound is unsafe.
        val w = 1
        val h = 100
        val dw = 10
        val dh = 1
        val expected = bruteForceBestCount(w, h, dw, dh)
        assertEquals(34, expected)
        assertEquals(expected, planExternalPage(w, h, dw, dh).slices.size)
    }

    @Test
    fun tie_scores_choose_the_fewer_slices() {
        // ceil(H / n) produces score plateaus; the first (smallest) n must win.
        val cases = listOf(
            intArrayOf(7, 13, 31, 9),
            intArrayOf(11, 17, 100, 6),
            intArrayOf(3, 8, 5, 5),
        )
        cases.forEach { (w, h, dw, dh) ->
            val expected = bruteForceBestCount(w, h, dw, dh)
            assertEquals(expected, planExternalPage(w, h, dw, dh).slices.size)
        }
    }

    @Test
    fun bands_are_uniform_contiguous_and_preserve_source_order() {
        val plan = planExternalPage(997, 3333, 3840, 2160)
        assertEquals(0, plan.slices.first().top)
        assertEquals(3333, plan.slices.last().bottom)
        assertTrue(plan.slices.zipWithNext().all { (a, b) -> a.bottom == b.top })
        assertTrue(plan.slices.all { it.top < it.bottom })
        assertTrue(plan.slices.zipWithNext().all { (a, b) -> a.height <= b.height + 1 && b.height <= a.height + 1 })
        assertEquals(
            (0 until plan.slices.size - 1).map { it + 1 },
            plan.slices.drop(1).map { slice -> plan.slices.indexOf(slice) },
        )
        assertTrue(plan.slices.size <= 3333)
    }

    @Test
    fun portrait_ultrawide_and_4k_viewports_match_exact_optimum() {
        listOf(
            intArrayOf(1200, 5000, 800, 1600),   // portrait
            intArrayOf(2400, 1200, 3440, 900),   // ultrawide
            intArrayOf(2160, 12000, 3840, 2160), // 4K-class TV viewport
        ).forEach { (w, h, dw, dh) ->
            val plan = planExternalPage(w, h, dw, dh)
            assertEquals(bruteForceBestCount(w, h, dw, dh), plan.slices.size)
        }
    }

    @Test
    fun tv_planning_is_intentionally_different_from_phone_reflow_planning() {
        val w = 1200
        val h = 6000
        val tv = planExternalPage(w, h, 1920, 1080)
        val phone = planReflowPage(w, h, 800, 1280)
        assertTrue(tv.slices.size != phone.slices.size)
        assertEquals(bruteForceBestCount(w, h, 1920, 1080), tv.slices.size)
    }

    @Test
    fun one_slice_plan_is_whole_page_and_multi_slice_plan_is_not() {
        val whole = planExternalPage(1920, 1080, 3840, 2160)
        assertTrue(whole.wholePage)
        assertEquals(listOf(PageSlice(0, 1080)), whole.slices)

        val split = planExternalPage(1200, 6000, 1920, 1080)
        assertFalse(split.wholePage)
        assertTrue(split.slices.size > 1)
    }

    @Test
    fun upright_mode_fits_and_centers_the_complete_phone_viewport() {
        val plan = planPhoneVisibleSegment(
            phoneWidth = 1000,
            phoneHeight = 1800,
            displayWidth = 1920,
            displayHeight = 1080,
            pages = listOf(PhoneVisiblePage(index = 7, top = -240, height = 4000)),
            rotated = false
        )!!

        assertEquals(0.6f, plan.scale, 0.0001f)
        assertEquals(600f, plan.width, 0.01f)
        assertEquals(1080f, plan.height, 0.01f)
        assertEquals(660f, plan.left, 0.01f)
        assertEquals(0f, plan.top, 0.01f)
        assertEquals(960f, plan.left + plan.width / 2f, 0.01f)
        assertEquals(540f, plan.top + plan.height / 2f, 0.01f)
        assertEquals(-144f, plan.pages.single().top, 0.01f)
        assertEquals(7, plan.pages.single().index)
    }

    @Test
    fun rotated_mode_maximizes_scale_and_centers_the_same_complete_phone_segment() {
        val phonePages = listOf(
            PhoneVisiblePage(index = 12, top = -300, height = 900),
            PhoneVisiblePage(index = 13, top = 600, height = 1300)
        )
        val upright = planPhoneVisibleSegment(1080, 1920, 1920, 1080, phonePages, rotated = false)!!
        val rotated = planPhoneVisibleSegment(1080, 1920, 1920, 1080, phonePages, rotated = true)!!

        assertEquals(0.5625f, upright.scale, 0.0001f)
        assertEquals(1f, rotated.scale, 0.0001f)
        assertEquals(phonePages.map { it.index }, rotated.pages.map { it.index })
        assertEquals(1920f, rotated.height, 0.01f)
        assertEquals(1080f, rotated.width, 0.01f)
        assertEquals(960f, rotated.left + rotated.width / 2f, 0.01f)
        assertEquals(540f, rotated.top + rotated.height / 2f, 0.01f)

        listOf(upright, rotated).forEach { plan ->
            val first = plan.pages[0]
            val second = plan.pages[1]
            assertEquals(first.top + first.height, second.top, 0.01f)
            assertEquals(first.left, second.left, 0.01f)
        }
    }

    @Test
    fun scrolling_within_a_page_moves_tv_content_by_the_same_visible_phone_distance() {
        val atTop = planPhoneVisibleSegment(
            1000, 1800, 1920, 1080,
            listOf(PhoneVisiblePage(2, -100, 3600)),
            rotated = false
        )!!
        val afterScroll = planPhoneVisibleSegment(
            1000, 1800, 1920, 1080,
            listOf(PhoneVisiblePage(2, -200, 3600)),
            rotated = false
        )!!

        assertEquals(-60f, afterScroll.pages.single().top - atTop.pages.single().top, 0.01f)
    }

    @Test
    fun screen_slot_layout_maps_slots_pages_and_units() {
        // Pages cut into 3, 1 and 2 band screens.
        val layout = ScreenSlotLayout(listOf(3, 1, 2))
        assertEquals(6, layout.totalSlots)
        assertEquals(0, layout.slotOf(0, 0))
        assertEquals(2, layout.slotOf(0, 2))
        assertEquals(3, layout.slotOf(1, 0))
        assertEquals(5, layout.slotOf(2, 1))
        assertEquals(0, layout.pageOf(2))
        assertEquals(1, layout.pageOf(3))
        assertEquals(2, layout.pageOf(5))
        assertEquals(2, layout.screenOf(2))
        assertEquals(1, layout.screenOf(5))
        // Units: page + fraction through the page, exact at boundaries.
        assertEquals(0f, layout.positionUnits(0, 0f), 0.0001f)
        assertEquals(1f, layout.positionUnits(3, 0f), 0.0001f)
        assertEquals(2f, layout.positionUnits(4, 0f), 0.0001f)
        assertEquals(3f, layout.positionUnits(5, 1f), 0.0001f)
        // Inverse mapping lands on the same slot position.
        assertEquals(2.5f, layout.slotPositionFromUnits(layout.positionUnits(2, 0.5f)), 0.0001f)
        assertEquals(5f, layout.slotPositionFromUnits(2.5f), 0.0001f)
        assertEquals(6f, layout.slotPositionFromUnits(3f), 0.0001f)
    }

    @Test
    fun same_page_units_land_on_the_same_page_across_phone_and_tv_cuts() {
        // Phone aspect cuts tall pages into more screens than the TV aspect;
        // page units keep both on the same page at the same fraction.
        val phone = ScreenSlotLayout(listOf(4, 4, 1, 4))
        val tv = ScreenSlotLayout(listOf(3, 3, 1, 3))
        val units = phone.positionUnits(phone.slotOf(1, 2), 0.5f)
        assertEquals(1.625f, units, 0.0001f)
        val tvSlot = tv.slotPositionFromUnits(units)
        assertEquals(1, tv.pageOf(tvSlot.toInt()))
        assertEquals(4.875f, tvSlot, 0.0001f)
    }

    @Test
    fun tv_slot_plan_places_current_and_next_screen() {
        val plan = planHorizontalTvAutoScroll(2.5f, 8, 1920, 1080, rtl = false)!!
        assertEquals(1920, plan.viewportWidth)
        assertEquals(1080, plan.viewportHeight)
        assertEquals(2, plan.currentIndex)
        assertEquals(0.5f, plan.fraction, 0.0001f)
        assertEquals(listOf(2, 3), plan.pages.map { it.index })
        assertEquals(-960f, plan.pages[0].left, 0.01f)
        assertEquals(960f, plan.pages[1].left, 0.01f)
    }

    @Test
    fun rtl_changes_physical_tv_motion_but_not_logical_slot_or_size() {
        val ltr = planHorizontalTvAutoScroll(3.5f, 8, 1920, 1080, rtl = false)!!
        val rtl = planHorizontalTvAutoScroll(3.5f, 8, 1920, 1080, rtl = true)!!
        assertEquals(ltr.currentIndex, rtl.currentIndex)
        assertEquals(ltr.pages.map { it.index }, rtl.pages.map { it.index })
        assertEquals(-960f, ltr.pages[0].left, 0.01f)
        assertEquals(960f, ltr.pages[1].left, 0.01f)
        assertEquals(960f, rtl.pages[0].left, 0.01f)
        assertEquals(-960f, rtl.pages[1].left, 0.01f)
        assertEquals(1920, rtl.viewportWidth)
    }

    @Test
    fun tv_scroll_plan_clamps_position_and_rejects_invalid_geometry() {
        val atStart = planHorizontalTvAutoScroll(-1f, 3, 1280, 720, rtl = false)!!
        val atEnd = planHorizontalTvAutoScroll(9f, 3, 1280, 720, rtl = false)!!
        assertEquals(0, atStart.currentIndex)
        assertEquals(2, atEnd.currentIndex)
        assertEquals(listOf(2), atEnd.pages.map { it.index })
        assertEquals(null, planHorizontalTvAutoScroll(0.5f, 3, 0, 720, rtl = false))
        assertEquals(null, planHorizontalTvAutoScroll(0.5f, 0, 1280, 720, rtl = false))
    }

    @Test
    fun visible_segment_planner_rejects_empty_or_invalid_phone_geometry() {
        assertEquals(null, planPhoneVisibleSegment(1080, 1920, 1920, 1080, emptyList(), rotated = false))
        assertEquals(null, planPhoneVisibleSegment(0, 1920, 1920, 1080, listOf(PhoneVisiblePage(0, 0, 1)), rotated = true))
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalid_page_width_is_rejected() {
        planExternalPage(0, 100, 100, 100)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalid_page_height_is_rejected() {
        planExternalPage(100, -1, 100, 100)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalid_display_width_is_rejected() {
        planExternalPage(100, 100, 0, 100)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalid_display_height_is_rejected() {
        planExternalPage(100, 100, 100, 0)
    }

    @Test
    fun mirroredNavScreenCountFollowsTvWhileMirroring() {
        // Phone 4 screens, TV 3: navigation stops at the TV's last screen so
        // no swipe repeats it. Equal counts and phone-only stay unchanged.
        assertEquals(3, mirroredNavScreenCount(4, 3))
        assertEquals(3, mirroredNavScreenCount(3, 3))
        assertEquals(4, mirroredNavScreenCount(4, 0))
        assertEquals(1, mirroredNavScreenCount(1, 1))
    }

    private fun bruteForceBestCount(w: Int, h: Int, dw: Int, dh: Int): Int {
        var bestCount = 1
        var bestScore = score(w, h, dw, dh, 1)
        for (count in 2..h) {
            val candidate = score(w, h, dw, dh, count)
            // Deliberately retain the earlier count on a tie.
            if (candidate > bestScore + 1e-12) {
                bestScore = candidate
                bestCount = count
            }
        }
        return bestCount
    }

    private fun score(w: Int, h: Int, dw: Int, dh: Int, count: Int): Double {
        val maxBand = ceil(h.toDouble() / count).toInt()
        val scale = min(dw.toDouble() / (w * count), dh.toDouble() / maxBand)
        return w.toDouble() * h * scale * scale
    }
}

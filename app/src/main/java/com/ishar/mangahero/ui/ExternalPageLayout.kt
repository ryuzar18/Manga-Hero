package com.ishar.mangahero.ui

import com.ishar.mangahero.data.AdaptivePagePlan
import com.ishar.mangahero.data.PageSlice

/**
 * Plans the TV independently of the unchanged phone reflow rule. For n balanced
 * bands the complete row is W*n by ceil(H/n). Maximize its uniform fit scale;
 * this also maximizes actual artwork area, not the blank area of short bands.
 * The height-limited scale increases and the width-limited scale decreases, so
 * only the crossing and its predecessor can win. Check plateau starts too, to
 * prefer fewer cuts when several counts have exactly the same fit.
 */
internal fun planExternalPage(
    pageWidth: Int,
    pageHeight: Int,
    displayWidth: Int,
    displayHeight: Int
): AdaptivePagePlan {
    require(pageWidth > 0 && pageHeight > 0 && displayWidth > 0 && displayHeight > 0)
    fun bandHeight(count: Int): Int = ((pageHeight.toLong() + count - 1) / count).toInt()
    fun widthScale(count: Int): Double = displayWidth.toDouble() / (pageWidth.toDouble() * count)
    fun heightScale(count: Int): Double = displayHeight.toDouble() / bandHeight(count)
    var low = 1
    var high = pageHeight
    while (low < high) {
        val middle = low + (high - low) / 2
        if (widthScale(middle) <= heightScale(middle)) high = middle
        else low = middle + 1
    }
    val neighbors = listOf(low, (low - 1).coerceAtLeast(1))
    val candidates = (neighbors + neighbors.map {
        val height = bandHeight(it)
        ((pageHeight.toLong() + height - 1) / height).toInt()
    } + 1).distinct().sorted()
    var count = 1
    var bestScale = 0.0
    for (candidate in candidates) {
        val scale = minOf(widthScale(candidate), heightScale(candidate))
        if (scale > bestScale) {
            count = candidate
            bestScale = scale
        }
    }
    val slices = (0 until count).map { index ->
        PageSlice((pageHeight.toLong() * index / count).toInt(),
            (pageHeight.toLong() * (index + 1) / count).toInt())
    }
    return AdaptivePagePlan(pageWidth, pageHeight, count == 1, slices)
}

/**
 * TV paged-view screens (1.8.1): same rule as the phone's planReflowScreens —
 * bands sized so three side by side fill the TV frame, grouped 2–3 per screen —
 * but sized from the TV viewport. Screen ordinals line up with the phone's for
 * typical landscape viewports; the reader clamps the index when counts differ.
 */
internal fun planExternalScreens(
    pageWidth: Int,
    pageHeight: Int,
    displayWidth: Int,
    displayHeight: Int
): List<AdaptivePagePlan> {
    require(pageWidth > 0 && pageHeight > 0 && displayWidth > 0 && displayHeight > 0)
    if (!com.ishar.mangahero.data.MangaReflowLayout.isTallPortrait(pageWidth, pageHeight)) {
        return listOf(planExternalPage(pageWidth, pageHeight, displayWidth, displayHeight))
    }
    val totalBands = com.ishar.mangahero.data.MangaReflowLayout
        .screenBandCount(pageWidth, pageHeight, displayWidth, displayHeight)
    if (totalBands <= 1) {
        return listOf(planExternalPage(pageWidth, pageHeight, displayWidth, displayHeight))
    }
    return com.ishar.mangahero.data.MangaReflowLayout.screenPlans(pageWidth, pageHeight, totalBands)
}

/** A phone page's exact position inside the visible scroll viewport, in screen pixels. */
internal data class PhoneVisiblePage(val index: Int, val top: Int, val height: Int, val left: Int = 0)

/** The bitmap destination rectangle after uniformly fitting the complete phone viewport. */
internal data class TvVisiblePagePlacement(
    val index: Int,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
)

/** Complete phone viewport bounds and per-page destinations, all in TV pixels. */
internal data class TvVisibleSegmentPlan(
    val scale: Float,
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float,
    val rotated: Boolean,
    val pages: List<TvVisiblePagePlacement>
)

/** A TV-sized band-screen slot positioned from the phone reading position. */
internal data class HorizontalTvPagePlacement(val index: Int, val left: Float)

internal data class HorizontalTvScrollPlan(
    val viewportWidth: Int,
    val viewportHeight: Int,
    val slotPosition: Float,
    val currentIndex: Int,
    val fraction: Float,
    val rtl: Boolean,
    val pages: List<HorizontalTvPagePlacement>
)

/**
 * 1.10.5: horizontal auto-scroll renders the same band screens as manual
 * paged reading (Ishar: the whole-page auto-scroll strip was taller than
 * manual). One slot = one manual screen. Phone and TV cut a page into
 * different screen counts (different aspects), so positions cross between
 * them in page units — page index plus the fraction through that page —
 * which keeps page boundaries exact on both sides.
 */
internal class ScreenSlotLayout(val screensPerPage: List<Int>) {
    val pageCount: Int get() = screensPerPage.size
    private val offsets: IntArray = IntArray(screensPerPage.size + 1).also { result ->
        screensPerPage.forEachIndexed { index, count ->
            result[index + 1] = result[index] + count.coerceAtLeast(1)
        }
    }
    val totalSlots: Int get() = offsets.last()

    fun screensInPage(page: Int): Int =
        screensPerPage.getOrElse(page.coerceIn(0, maxOf(pageCount - 1, 0))) { 1 }.coerceAtLeast(1)

    fun slotOf(page: Int, screen: Int): Int {
        if (pageCount == 0) return 0
        val clampedPage = page.coerceIn(0, pageCount - 1)
        return offsets[clampedPage] + screen.coerceIn(0, screensInPage(clampedPage) - 1)
    }

    fun pageOf(slot: Int): Int {
        if (pageCount == 0) return 0
        val clamped = slot.coerceIn(0, totalSlots - 1)
        var low = 0
        var high = pageCount - 1
        while (low < high) {
            val middle = (low + high + 1) / 2
            if (offsets[middle] <= clamped) low = middle else high = middle - 1
        }
        return low
    }

    fun screenOf(slot: Int): Int = slot.coerceIn(0, maxOf(totalSlots - 1, 0)) - offsets[pageOf(slot)]

    /** Page units for a slot position: page + fraction through that page. */
    fun positionUnits(slot: Int, fractionWithinSlot: Float): Float {
        if (pageCount == 0) return 0f
        val clampedSlot = slot.coerceIn(0, totalSlots - 1)
        val page = pageOf(clampedSlot)
        val within = (screenOf(clampedSlot) + fractionWithinSlot.coerceIn(0f, 1f)) / screensInPage(page)
        return (page + within).coerceIn(0f, pageCount.toFloat())
    }

    /** Inverse of [positionUnits]: slot index plus fraction, as one float. */
    fun slotPositionFromUnits(units: Float): Float {
        if (pageCount == 0) return 0f
        val clamped = units.coerceIn(0f, pageCount.toFloat())
        val page = clamped.toInt().coerceIn(0, pageCount - 1)
        val within = (clamped - page).coerceIn(0f, 1f)
        return offsets[page] + within * screensInPage(page)
    }
}

/**
 * Places TV-rendered band screens in TV-sized slots. [slotPosition] is the
 * TV's own slot index plus fraction (converted from phone page units by
 * [ScreenSlotLayout]); phone geometry never scales TV artwork.
 */
internal fun planHorizontalTvAutoScroll(
    slotPosition: Float,
    slotCount: Int,
    displayWidth: Int,
    displayHeight: Int,
    rtl: Boolean
): HorizontalTvScrollPlan? {
    if (slotCount <= 0 || displayWidth <= 0 || displayHeight <= 0) return null
    val position = slotPosition.coerceIn(0f, slotCount.toFloat())
    val current = position.toInt().coerceIn(0, slotCount - 1)
    val fraction = if (current == slotCount - 1) 0f else (position - current).coerceIn(0f, 1f)
    val currentLeft = if (rtl) fraction * displayWidth else -fraction * displayWidth
    val pages = buildList {
        add(HorizontalTvPagePlacement(current, currentLeft))
        if (current < slotCount - 1) {
            val nextLeft = if (rtl) -(1f - fraction) * displayWidth else (1f - fraction) * displayWidth
            add(HorizontalTvPagePlacement(current + 1, nextLeft))
        }
    }
    return HorizontalTvScrollPlan(displayWidth, displayHeight, position, current, fraction, rtl, pages)
}

/**
 * Fits the exact visible phone viewport onto the TV. The phone's visible pages retain their
 * screen-pixel positions, so movement inside a page and across page boundaries maps identically.
 * A single uniform scale is chosen for the whole viewport; content is centered and never cropped.
 */
internal fun planPhoneVisibleSegment(
    phoneWidth: Int,
    phoneHeight: Int,
    displayWidth: Int,
    displayHeight: Int,
    pages: List<PhoneVisiblePage>,
    rotated: Boolean
): TvVisibleSegmentPlan? {
    if (phoneWidth <= 0 || phoneHeight <= 0 || displayWidth <= 0 || displayHeight <= 0 || pages.isEmpty()) {
        return null
    }
    if (pages.any { it.height <= 0 }) return null

    val scale = if (rotated) {
        minOf(displayWidth.toFloat() / phoneHeight, displayHeight.toFloat() / phoneWidth)
    } else {
        minOf(displayWidth.toFloat() / phoneWidth, displayHeight.toFloat() / phoneHeight)
    }
    val width = phoneWidth * scale
    val height = phoneHeight * scale
    val left = (displayWidth - width) / 2f
    val top = (displayHeight - height) / 2f
    return TvVisibleSegmentPlan(
        scale = scale,
        left = left,
        top = top,
        width = width,
        height = height,
        rotated = rotated,
        pages = pages.map { page ->
            TvVisiblePagePlacement(
                index = page.index,
                left = left + page.left * scale,
                top = top + page.top * scale,
                width = width,
                height = page.height * scale
            )
        }
    )
}

/**
 * 1.9.0 TV tail-repeat fix: while mirroring, the phone cuts a tall page into
 * more screens than the TV (wider aspect), so navigation and the Band chip
 * follow the TV's screen count; every swipe then advances the TV. A
 * tvScreenCount of 0 (not mirroring / TV size unknown) keeps the phone count.
 */
internal fun mirroredNavScreenCount(phoneScreenCount: Int, tvScreenCount: Int): Int =
    if (tvScreenCount > 0) minOf(phoneScreenCount, tvScreenCount) else phoneScreenCount

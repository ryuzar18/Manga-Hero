package com.ishar.mangahero.data

import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** A source-pixel crop. End coordinates are exclusive. Planned slices are contiguous. */
data class PageSlice(val top: Int, val bottom: Int) { val height: Int get() = bottom - top }

data class AdaptivePagePlan(
    val pageWidth: Int,
    val pageHeight: Int,
    val wholePage: Boolean,
    val slices: List<PageSlice>
) {
    init {
        require(pageWidth > 0 && pageHeight > 0)
        // Slices are contiguous and inside the page, but need not cover it fully:
        // a reflow screen plan (1.8.1) holds only its own group of the page's bands.
        require(slices.isNotEmpty() && slices.first().top >= 0 && slices.last().bottom <= pageHeight)
        require(slices.zipWithNext().all { it.first.bottom == it.second.top })
        require(slices.all { it.top < it.bottom })
    }
}

/**
 * Plans source-resolution crops. The target crop aspect is the actual viewport aspect, not 16:9.
 * A plan remains gap-free; the decoder adds a small overlap around each cut to hide resampling
 * seams. A whole page is selected when it is readable at its fitted (never upscaled) size, or
 * when it is a wide/short page whose complete composition is more useful than slicing.
 */
fun planAdaptivePage(
    pageWidth: Int,
    pageHeight: Int,
    viewportWidthPx: Int,
    viewportHeightPx: Int,
    gutterRows: List<Int> = emptyList(),
    readableWidthFraction: Float = 0.72f,
): AdaptivePagePlan {
    require(pageWidth > 0 && pageHeight > 0)
    val vw = viewportWidthPx.coerceAtLeast(1)
    val vh = viewportHeightPx.coerceAtLeast(1)
    val fit = min(vw.toFloat() / pageWidth, vh.toFloat() / pageHeight)
    val displayFit = min(fit, 1f)
    val physicalWidth = pageWidth * displayFit
    val wideEnough = physicalWidth >= min(1200f, vw * .35f) &&
        pageWidth * readableWidthFraction * displayFit >= vw * .25f
    val widePage = pageWidth.toFloat() / pageHeight >= vw.toFloat() / vh * .92f
    // Wide high-resolution pages may have fit < .85 but are still intentionally shown whole.
    if (wideEnough || widePage) {
        return AdaptivePagePlan(pageWidth, pageHeight, true, listOf(PageSlice(0, pageHeight)))
    }

    val idealHeight = max(1, (pageWidth.toDouble() * vh / vw).roundToInt())
    val count = max(1, min(pageHeight, ceil(pageHeight.toDouble() / idealHeight).toInt()))
    if (count == 1) return AdaptivePagePlan(pageWidth, pageHeight, false, listOf(PageSlice(0, pageHeight)))
    val cuts = ArrayList<Int>(count + 1)
    cuts += 0
    for (i in 1 until count) {
        val target = (pageHeight.toDouble() * i / count).roundToInt()
        val tolerance = max(12, idealHeight / 7)
        val candidate = gutterRows.asSequence()
            .filter { it > cuts.last() + 8 && it < pageHeight - 8 && kotlin.math.abs(it - target) <= tolerance }
            .minByOrNull { kotlin.math.abs(it - target) }
        cuts += (candidate ?: target).coerceIn(cuts.last() + 1, pageHeight - (count - i))
    }
    cuts += pageHeight
    return AdaptivePagePlan(pageWidth, pageHeight, false, cuts.zipWithNext(::PageSlice))
}

/** Selects conservative, uniform near-full-width light or dark horizontal gutters. */
fun selectGutterRows(
    rowWhitespace: FloatArray,
    rowVariance: FloatArray,
    sourceHeight: Int,
    sourceWidth: Int,
    maxRows: Int = Int.MAX_VALUE,
    rowDarkness: FloatArray = floatArrayOf(),
): List<Int> {
    if (rowWhitespace.isEmpty() || rowVariance.isEmpty() || sourceHeight <= 0 || sourceWidth <= 0) return emptyList()
    val candidates = rowWhitespace.indices.filter {
        val white = rowWhitespace[it]
        val variance = rowVariance.getOrElse(it) { 1f }
        variance <= .10f && (white >= .94f || rowDarkness.getOrElse(it) { 0f } >= .94f)
    }
    val selected = mutableListOf<Int>()
    for (i in candidates.sorted()) {
        val y = ((i + .5f) / rowWhitespace.size * sourceHeight).toInt()
        if (selected.none { kotlin.math.abs(it - y) < max(8, sourceHeight / 180) }) selected += y
    }
    if (maxRows <= 0 || selected.size <= maxRows) return selected
    // If a caller supplies a cap, distribute it through the page rather than preferring its top.
    if (maxRows == 1) return listOf(selected[selected.size / 2])
    return (0 until maxRows).map {
        selected[((it.toLong() * (selected.size - 1)) / (maxRows - 1)).toInt()]
    }.distinct()
}


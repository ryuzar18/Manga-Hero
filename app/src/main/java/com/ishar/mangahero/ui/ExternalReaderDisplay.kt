package com.ishar.mangahero.ui

import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Display
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat

internal enum class ExternalPresentationMode { HORIZONTAL, HORIZONTAL_AUTO_SCROLL, VERTICAL_ROTATED_90, VERTICAL_UPRIGHT }

/** Clean page-wide output where Android exposes a presentation display.
 * Clone-only connections keep mirroring the unchanged phone navigation surface.
 * All methods run on the main thread; displayed bitmaps are never recycled here.
 */
internal class ExternalReaderDisplay(
    context: Context,
    private val onMirroringChanged: (Boolean) -> Unit = {},
    private val onSurfaceSize: (Int, Int) -> Unit = { _, _ -> }
) : AutoCloseable {
    private val displayManager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
    private val presentationContext = context
    private var presentation: SlicePresentation? = null
    private var bitmaps: List<Bitmap> = emptyList()
    private var message: String = "Loading page…"
    private var mode: ExternalPresentationMode = ExternalPresentationMode.HORIZONTAL
    private var stripAnchor: Int = 0
    private var phoneVisiblePages: List<PhoneVisiblePage> = emptyList()
    private var phoneViewportWidth: Int = 0
    private var phoneViewportHeight: Int = 0
    private var horizontalProgress: Float = 0f
    private var horizontalPageCount: Int = 0
    private var horizontalRtl: Boolean = false
    private var horizontalVelocityPerMs: Float = 0f
    private var pageIndicator: String? = null
    private var screenLayout: ScreenSlotLayout? = null
    private var zoomScale = 1f
    private var zoomTx = 0f
    private var zoomTy = 0f
    private var started = false
    private val listener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = connect()
        override fun onDisplayRemoved(displayId: Int) = connect()
        override fun onDisplayChanged(displayId: Int) = connect()
    }

    fun start() {
        if (started) return
        started = true
        runCatching {
            displayManager.registerDisplayListener(listener, Handler(Looper.getMainLooper()))
        }
        connect()
    }

    fun update(
        images: List<Bitmap>,
        status: String?,
        presentationMode: ExternalPresentationMode = ExternalPresentationMode.HORIZONTAL,
        verticalStripAnchor: Int = 0,
        screensPerPage: List<Int> = emptyList()
    ) {
        bitmaps = images.toList()
        message = status ?: "Loading page…"
        mode = presentationMode
        stripAnchor = verticalStripAnchor.coerceAtLeast(0)
        if (screensPerPage != screenLayout?.screensPerPage) {
            screenLayout = if (screensPerPage.isEmpty()) null else ScreenSlotLayout(screensPerPage)
            presentation?.setScreenLayout(screenLayout)
        }
        presentation?.update(bitmaps, message, mode, stripAnchor)
        // Do NOT re-send the horizontal scroll state here: update() runs on every
        // recomposition, and re-sending an unchanged progress value poisons the
        // TV layout's velocity estimate with zero-delta samples (round-3 shake fix).
        // connect() already replays the stored values to a fresh presentation.
    }

    fun updateVisibleScroll(pages: List<PhoneVisiblePage>, viewportWidth: Int, viewportHeight: Int) {
        phoneVisiblePages = pages.toList()
        phoneViewportWidth = viewportWidth.coerceAtLeast(0)
        phoneViewportHeight = viewportHeight.coerceAtLeast(0)
        presentation?.setVerticalScroll(phoneVisiblePages, phoneViewportWidth, phoneViewportHeight)
    }

    /** Small "page X / Y" label for the TV corner; null hides it. */
    fun updatePageIndicator(text: String?) {
        pageIndicator = text?.takeIf { it.isNotBlank() }
        presentation?.setPageIndicator(pageIndicator)
    }

    /** 1.10.0: reader zoom mirrored to the TV horizontal page. */
    fun updateZoom(scale: Float, translationX: Float, translationY: Float) {
        if (scale == zoomScale && translationX == zoomTx && translationY == zoomTy) return
        zoomScale = scale; zoomTx = translationX; zoomTy = translationY
        presentation?.setZoom(zoomScale, zoomTx, zoomTy)
    }

    /** Phone selects reading position; the TV renderer keeps its own display geometry. */
    fun updateHorizontalAutoScroll(progress: Float, pageCount: Int, rtl: Boolean, velocityPerMs: Float) {
        // Progress is in page units (page + fraction through that page), not normalized.
        val nextCount = pageCount.coerceAtLeast(0)
        val nextProgress = progress.coerceIn(0f, maxOf(nextCount, 1).toFloat())
        // Forward only genuine changes; a duplicate sample carries no new information.
        if (nextProgress == horizontalProgress && nextCount == horizontalPageCount &&
            rtl == horizontalRtl && velocityPerMs == horizontalVelocityPerMs
        ) return
        horizontalProgress = nextProgress
        horizontalPageCount = nextCount
        horizontalRtl = rtl
        horizontalVelocityPerMs = velocityPerMs
        presentation?.setHorizontalScroll(horizontalProgress, horizontalPageCount, horizontalRtl, horizontalVelocityPerMs)
    }

    private fun connect() {
        if (!started) return
        // Any display-stack failure leaves the phone reader usable.
        runCatching { connectInternal() }
    }

    private fun connectInternal() {
        // Clone-only displays may not permit a Presentation, but the phone must
        // still retain its navigation controls. Ignore private recorder/utility
        // surfaces that cannot clone the phone.
        val displays = displayManager.getDisplays(DisplayManager.DISPLAY_CATEGORY_PRESENTATION)
        onMirroringChanged(displays.any { it.isValid } || displayManager.displays.any {
            it.displayId != Display.DEFAULT_DISPLAY && it.isValid &&
                it.flags and Display.FLAG_PRIVATE == 0
        })
        val existing = presentation
        if (existing != null && displays.any { it.displayId == existing.display.displayId } && existing.isShowing) {
            reportSize(existing)
            return
        }
        runCatching { existing?.dismiss() }
        presentation = null
        for (display in displays) {
            try {
                val next = SlicePresentation(presentationContext, display)
                next.show()
                next.setVerticalScroll(phoneVisiblePages, phoneViewportWidth, phoneViewportHeight)
                next.update(bitmaps, message, mode, stripAnchor)
                next.setHorizontalScroll(horizontalProgress, horizontalPageCount, horizontalRtl, horizontalVelocityPerMs)
                next.setPageIndicator(pageIndicator)
                next.setScreenLayout(screenLayout)
                next.setZoom(zoomScale, zoomTx, zoomTy)
                presentation = next
                reportSize(next)
                return
            } catch (_: WindowManager.InvalidDisplayException) {
                // The display can disconnect between enumeration and showing its window.
            } catch (_: WindowManager.BadTokenException) {
                // Clone-only vendors may advertise a display but deny presentation windows.
            } catch (_: SecurityException) {
                // A vendor/access restriction must not crash the phone reader.
            }
        }
        onSurfaceSize(0, 0)
    }

    private fun reportSize(surface: SlicePresentation) {
        val metrics = surface.context.resources.displayMetrics
        onSurfaceSize(metrics.widthPixels, metrics.heightPixels)
    }

    override fun close() {
        if (started) runCatching { displayManager.unregisterDisplayListener(listener) }
        started = false
        runCatching { presentation?.dismiss() }
        presentation = null
        bitmaps = emptyList()
        onSurfaceSize(0, 0)
        onMirroringChanged(false)
    }
}

private class SlicePresentation(context: Context, display: Display) : Presentation(context, display) {
    private lateinit var row: LinearLayout
    private lateinit var verticalPage: VerticalPageLayout
    private lateinit var horizontalPage: HorizontalAutoScrollTvLayout
    private lateinit var status: TextView
    private lateinit var pageLabel: TextView
    private var shown: List<Bitmap> = emptyList()
    private var shownMode: ExternalPresentationMode = ExternalPresentationMode.HORIZONTAL

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window?.let { outputWindow ->
            outputWindow.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            WindowCompat.setDecorFitsSystemWindows(outputWindow, false)
            WindowCompat.getInsetsController(outputWindow, outputWindow.decorView).apply {
                systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                hide(WindowInsetsCompat.Type.systemBars())
            }
        }
        val root = FrameLayout(context).apply { setBackgroundColor(Color.BLACK) }
        row = CompositeRowLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            // Slice order is source top-to-bottom, presented left-to-right even in RTL locales.
            layoutDirection = View.LAYOUT_DIRECTION_LTR
        }
        verticalPage = VerticalPageLayout(context).apply { visibility = View.GONE }
        horizontalPage = HorizontalAutoScrollTvLayout(context).apply {
            visibility = View.GONE
        }
        status = TextView(context).apply {
            setTextColor(Color.WHITE)
            gravity = android.view.Gravity.CENTER
        }
        pageLabel = TextView(context).apply {
            setTextColor(Color.WHITE)
            setShadowLayer(3f, 0f, 0f, Color.BLACK)
            textSize = 13f
            visibility = View.GONE
        }
        root.addView(row, FrameLayout.LayoutParams(-1, -1))
        root.addView(verticalPage, FrameLayout.LayoutParams(-1, -1))
        root.addView(horizontalPage, FrameLayout.LayoutParams(-1, -1))
        root.addView(status, FrameLayout.LayoutParams(-1, -1))
        root.addView(pageLabel, FrameLayout.LayoutParams(-2, -2, android.view.Gravity.BOTTOM or android.view.Gravity.END).apply {
            val margin = (16 * context.resources.displayMetrics.density).toInt()
            setMargins(0, 0, margin, margin)
        })
        setContentView(root)
    }

    private var zoomScale = 1f
    private var zoomTx = 0f
    private var zoomTy = 0f

    fun setZoom(scale: Float, translationX: Float, translationY: Float) {
        zoomScale = scale; zoomTx = translationX; zoomTy = translationY
        if (::row.isInitialized) applyZoom()
    }

    private fun applyZoom() {
        row.pivotX = row.width / 2f
        row.pivotY = row.height / 2f
        row.scaleX = zoomScale
        row.scaleY = zoomScale
        row.translationX = zoomTx
        row.translationY = zoomTy
    }

    fun setPageIndicator(text: String?) {
        if (!::pageLabel.isInitialized) return
        pageLabel.text = text.orEmpty()
        pageLabel.visibility = if (text.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    fun setVerticalScroll(pages: List<PhoneVisiblePage>, viewportWidth: Int, viewportHeight: Int) {
        verticalPage.setScroll(pages, viewportWidth, viewportHeight)
    }

    fun setHorizontalScroll(progress: Float, pageCount: Int, rtl: Boolean, velocityPerMs: Float) {
        horizontalPage.setScroll(progress, pageCount, rtl, velocityPerMs)
    }

    fun setScreenLayout(layout: ScreenSlotLayout?) {
        if (::horizontalPage.isInitialized) horizontalPage.setScreenLayout(layout)
    }

    fun update(
        bitmaps: List<Bitmap>,
        message: String,
        mode: ExternalPresentationMode,
        stripAnchor: Int = 0
    ) {
        val needsUpdate = shown != bitmaps || shownMode != mode
        if (mode == ExternalPresentationMode.HORIZONTAL) {
            row.visibility = View.VISIBLE
            verticalPage.visibility = View.GONE
            horizontalPage.visibility = View.GONE
            if (needsUpdate) {
                row.removeAllViews()
                bitmaps.forEachIndexed { index, bitmap ->
                    row.addView(ImageView(context).apply {
                        scaleType = ImageView.ScaleType.FIT_CENTER
                        contentDescription = "Page slice ${index + 1} of ${bitmaps.size}"
                        setImageBitmap(bitmap)
                    }, LinearLayout.LayoutParams(0, 0))
                }
            }
        } else if (mode == ExternalPresentationMode.HORIZONTAL_AUTO_SCROLL) {
            // Rolled back at Ishar's order (1.1.1): the round-5 segment routing
            // shrank the TV image to the fitted portrait viewport. The 1.0.3
            // full-size slot renderer is restored for this mode.
            row.visibility = View.GONE
            verticalPage.visibility = View.GONE
            horizontalPage.visibility = View.VISIBLE
            horizontalPage.setPages(stripAnchor, bitmaps)
        } else {
            row.visibility = View.GONE
            verticalPage.visibility = View.VISIBLE
            horizontalPage.visibility = View.GONE
            verticalPage.setPages(stripAnchor, bitmaps)
            verticalPage.configure(mode)
        }
        shown = bitmaps.toList()
        shownMode = mode
        applyZoom()
        status.text = message
        status.visibility = if (bitmaps.isEmpty()) View.VISIBLE else View.GONE
    }
}

/** Displays phone-selected reading progress in slots sized and fitted for the TV itself. */
private class HorizontalAutoScrollTvLayout(context: Context) : View(context) {
    private var firstPageIndex = 0
    private var bitmaps: List<Bitmap> = emptyList()
    private var progress = 0f
    private var pageCount = 0
    private var rtl = false
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val bitmapRect = RectF()
    private var plan: HorizontalTvScrollPlan? = null

    private var screenLayout: ScreenSlotLayout? = null

    fun setScreenLayout(layout: ScreenSlotLayout?) {
        screenLayout = layout
        updatePlan()
    }

    fun setPages(anchor: Int, images: List<Bitmap>) {
        firstPageIndex = anchor.coerceAtLeast(0)
        bitmaps = images.toList()
        updatePlan()
    }

    // Manga Hero shake fix, round 4 (exact velocity, no estimation): rounds 2-3
    // estimated the scroll velocity from the phone's progress samples (EMA) and
    // dead-reckoned between them. The estimate lagged the true motion, and the
    // prediction cap froze the picture whenever samples arrived late, so the
    // freeze-and-lurch cycle grew linearly with scroll speed. Now the phone
    // sends its exact velocity (the user's own speed setting converted to
    // progress per millisecond) and this view advances on its own frame clock
    // at that velocity. Samples act only as anchors: while moving, each one
    // blends the running prediction 20% toward the phone's true position, so
    // corrections never appear as steps; while stopped (velocity 0), the view
    // eases the remaining distance to the latest anchor and holds it.
    private var targetProgress = 0f
    private var displayedProgress = 0f
    private var anchorProgress = 0f
    private var anchorTimeMs = 0L
    private var lastSampleTimeMs = 0L
    private var velocityPerMs = 0f
    private var smoothingActive = false

    private fun predictedProgress(nowMs: Long): Float {
        if (anchorTimeMs == 0L || velocityPerMs == 0f) return anchorProgress
        // Never predict more than 500 ms past the newest sample: if the phone
        // stops sending (pause, chapter end, background), the picture settles
        // near the phone's position instead of running away.
        val maxElapsed = (lastSampleTimeMs - anchorTimeMs) + 500L
        val elapsed = (nowMs - anchorTimeMs).coerceIn(0L, maxOf(maxElapsed, 0L))
        return (anchorProgress + velocityPerMs * elapsed).coerceIn(0f, maxOf(pageCount, 1).toFloat())
    }

    private val smoothingCallback = object : android.view.Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            val now = SystemClock.uptimeMillis()
            if (velocityPerMs != 0f) {
                // I-2 (1.7.5): never snap the picture to a corrected anchor. The
                // displayed position chases the prediction with a capped catch-up
                // rate (3x the scroll velocity), so a large correction after a
                // phone stall is spread over many frames instead of landing as
                // a visible step.
                val target = predictedProgress(now)
                val delta = target - displayedProgress
                val maxStep = maxOf(kotlin.math.abs(velocityPerMs) * 3f, 0.00002f) * 16f
                displayedProgress += delta.coerceIn(-maxStep, maxStep)
            } else {
                val remaining = targetProgress - displayedProgress
                displayedProgress = if (kotlin.math.abs(remaining) < 0.00005f) targetProgress
                else displayedProgress + remaining * 0.25f
                // Keep the anchor on the picture so a later velocity resumes
                // from what is actually on screen.
                anchorProgress = displayedProgress
                anchorTimeMs = now
            }
            updatePlan()
            val moving = velocityPerMs != 0f && now - lastSampleTimeMs < 600L
            val settling = velocityPerMs == 0f && displayedProgress != targetProgress
            if (moving || settling) {
                android.view.Choreographer.getInstance().postFrameCallback(this)
            } else {
                smoothingActive = false
            }
        }
    }

    fun setScroll(progress: Float, pageCount: Int, rtl: Boolean, velocityPerMs: Float) {
        // Progress is in page units (page + fraction through the page).
        val sample = progress.coerceIn(0f, maxOf(pageCount, 1).toFloat())
        val now = SystemClock.uptimeMillis()
        // I-1 (1.7.5): a sample landing more than half a page away from the
        // running prediction is not a correction — it is a different position
        // altogether (chapter change into a chapter with the same page count,
        // a seek, a resume). Snap to it structurally instead of blending the
        // picture backward over the gap. The error is measured against the
        // prediction BEFORE this sample's fields are applied.
        val jumpError = if (lastSampleTimeMs != 0L) {
            kotlin.math.abs(sample - predictedProgress(now))
        } else 0f
        val structureChanged = pageCount != this.pageCount || rtl != this.rtl || lastSampleTimeMs == 0L ||
            jumpError > 0.5f
        this.targetProgress = sample
        this.pageCount = pageCount.coerceAtLeast(0)
        this.rtl = rtl
        this.velocityPerMs = velocityPerMs
        if (structureChanged) {
            anchorProgress = sample
            displayedProgress = sample
            anchorTimeMs = now
        } else if (velocityPerMs != 0f) {
            // Blend only the anchor; the frame loop moves the displayed
            // position toward the prediction with a capped catch-up (I-2).
            val predicted = predictedProgress(now)
            anchorProgress = predicted + (sample - predicted) * 0.2f
            anchorTimeMs = now
        } else {
            // Stopped: freeze the anchor where the picture is; the frame loop
            // eases the remainder toward the sample and holds it.
            anchorProgress = displayedProgress
            anchorTimeMs = now
        }
        lastSampleTimeMs = now
        if (!smoothingActive) {
            smoothingActive = true
            android.view.Choreographer.getInstance().postFrameCallback(smoothingCallback)
        }
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        updatePlan()
    }

    private fun updatePlan() {
        val layout = screenLayout
        plan = if (layout == null) null else planHorizontalTvAutoScroll(
            layout.slotPositionFromUnits(displayedProgress), layout.totalSlots, width, height, rtl
        )
        contentDescription = "TV band-screen slots follow phone reading position"
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val currentPlan = plan ?: return
        if (bitmaps.isEmpty()) return
        val save = canvas.save()
        canvas.clipRect(0f, 0f, width.toFloat(), height.toFloat())
        currentPlan.pages.forEach { placement ->
            val bitmap = bitmaps.getOrNull(placement.index - firstPageIndex) ?: return@forEach
            val scale = minOf(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height)
            val fittedWidth = bitmap.width * scale
            val fittedHeight = bitmap.height * scale
            // Snap the origin to whole device pixels: a fractional origin makes the
            // bilinear resample crawl/shimmer even when the motion itself is smooth.
            val left = kotlin.math.round(placement.left + (width - fittedWidth) / 2f)
            val top = kotlin.math.round((height - fittedHeight) / 2f)
            bitmapRect.set(left, top, left + fittedWidth, top + fittedHeight)
            canvas.drawBitmap(bitmap, null, bitmapRect, bitmapPaint)
        }
        canvas.restoreToCount(save)
    }
}

/** Draws the exact phone-visible segment as one centered, uniformly scaled TV composition. */
private class VerticalPageLayout(context: Context) : View(context) {
    private var firstPageIndex = 0
    private var bitmaps: List<Bitmap> = emptyList()
    private var visiblePages: List<PhoneVisiblePage> = emptyList()
    private var phoneViewportWidth = 0
    private var phoneViewportHeight = 0
    private var rotated = false
    private val bitmapPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val bitmapRect = RectF()
    private var segmentPlan: TvVisibleSegmentPlan? = null

    fun setPages(anchor: Int, images: List<Bitmap>) {
        firstPageIndex = anchor.coerceAtLeast(0)
        bitmaps = images.toList()
        invalidate()
    }

    fun setScroll(pages: List<PhoneVisiblePage>, viewportWidth: Int, viewportHeight: Int) {
        visiblePages = pages.toList()
        phoneViewportWidth = viewportWidth.coerceAtLeast(0)
        phoneViewportHeight = viewportHeight.coerceAtLeast(0)
        updatePlan()
    }

    fun configure(mode: ExternalPresentationMode) {
        rotated = mode == ExternalPresentationMode.VERTICAL_ROTATED_90
        contentDescription = when (mode) {
            ExternalPresentationMode.HORIZONTAL_AUTO_SCROLL -> "TV visible segment follows horizontal auto-scroll"
            ExternalPresentationMode.VERTICAL_ROTATED_90 -> "TV visible segment rotated 90 degrees"
            else -> "TV visible segment upright"
        }
        updatePlan()
    }

    override fun onSizeChanged(width: Int, height: Int, oldWidth: Int, oldHeight: Int) {
        super.onSizeChanged(width, height, oldWidth, oldHeight)
        updatePlan()
    }

    private fun updatePlan() {
        segmentPlan = planPhoneVisibleSegment(
            phoneViewportWidth,
            phoneViewportHeight,
            width,
            height,
            visiblePages,
            rotated
        )
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (bitmaps.isEmpty()) return
        val plan = segmentPlan ?: return
        val save = canvas.save()
        val centerX = width / 2f
        val centerY = height / 2f
        if (rotated) canvas.rotate(90f, centerX, centerY)
        canvas.clipRect(plan.left, plan.top, plan.left + plan.width, plan.top + plan.height)
        bitmaps.forEachIndexed { offset, bitmap ->
            val placement = plan.pages.firstOrNull { it.index == firstPageIndex + offset } ?: return@forEachIndexed
            bitmapRect.set(placement.left, placement.top, placement.left + placement.width, placement.top + placement.height)
            canvas.drawBitmap(bitmap, null, bitmapRect, bitmapPaint)
        }
        canvas.restoreToCount(save)
    }
}

/** Uses one scale for the complete row, so unequal slices cannot crop or grow independently. */
private class CompositeRowLayout(context: Context) : LinearLayout(context) {
    private var compositeWidth = 0
    private var compositeHeight = 0
    private var scale = 0f

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        compositeWidth = 0
        compositeHeight = 0
        for (index in 0 until childCount) {
            val bitmap = (getChildAt(index) as? ImageView)?.drawable as? android.graphics.drawable.BitmapDrawable
            bitmap?.bitmap?.let {
                compositeWidth += it.width
                compositeHeight = maxOf(compositeHeight, it.height)
            }
        }
        val availableWidth = MeasureSpec.getSize(widthMeasureSpec)
        val availableHeight = MeasureSpec.getSize(heightMeasureSpec)
        scale = if (compositeWidth > 0 && compositeHeight > 0) {
            minOf(availableWidth.toFloat() / compositeWidth, availableHeight.toFloat() / compositeHeight)
        } else 0f
        val rowWidth = (compositeWidth * scale).toInt()
        val rowHeight = (compositeHeight * scale).toInt()
        setMeasuredDimension(resolveSize(rowWidth, widthMeasureSpec), resolveSize(rowHeight, heightMeasureSpec))
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            val bitmap = (child as? ImageView)?.drawable as? android.graphics.drawable.BitmapDrawable
            val width = bitmap?.bitmap?.width?.times(scale)?.toInt() ?: 0
            val height = bitmap?.bitmap?.height?.times(scale)?.toInt() ?: 0
            child.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY))
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        var x = (width - (compositeWidth * scale).toInt()) / 2
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            val y = (height - child.measuredHeight) / 2
            child.layout(x, y, x + child.measuredWidth, y + child.measuredHeight)
            x += child.measuredWidth
        }
    }
}

package com.ishar.mangahero.ui

import android.app.Activity
import android.app.Presentation
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.hardware.display.DisplayManager
import android.os.Looper
import android.view.Display
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowDisplayManager

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExternalReaderDisplayTest {
    @Test
    fun rendersEverySliceInOrderWithEqualFitCenterLtrRowAndNoPhoneControls() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        var surfaceWidth = 0
        var surfaceHeight = 0
        val controller = ExternalReaderDisplay(activity, onSurfaceSize = { width, height ->
            surfaceWidth = width
            surfaceHeight = height
        })
        val displayId = addPresentationDisplay(activity, "w1920dp-h1080dp-land")
        try {
            controller.start()
            idle()
            val presentation = currentPresentation()
            val first = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888)
            val second = Bitmap.createBitmap(32, 18, Bitmap.Config.ARGB_8888)
            val third = Bitmap.createBitmap(8, 12, Bitmap.Config.ARGB_8888)
            controller.update(listOf(first, second, third), null)

            val root = presentation.window!!.decorView
            assertTrue(findViews(root, FrameLayout::class.java).any { it.hasBackgroundColor(Color.BLACK) })
            val row = findHorizontalLinearLayout(root)
            assertNotNull(row)
            assertEquals(View.LAYOUT_DIRECTION_LTR, row.layoutDirection)
            assertEquals(ViewGroup.LayoutParams.MATCH_PARENT, row.layoutParams.width)
            assertTrue(findViews(root, ScrollView::class.java).isEmpty())
            assertEquals(3, row.childCount)
            row.children().forEach { child ->
                assertTrue(child is ImageView)
                val image = child as ImageView
                assertEquals(ImageView.ScaleType.FIT_CENTER, image.scaleType)
                assertEquals(0, image.layoutParams.width)
            }
            assertTrue(surfaceWidth > 0)
            assertTrue(surfaceHeight > 0)
            assertEquals(presentation.context.resources.displayMetrics.widthPixels, surfaceWidth)
            assertEquals(presentation.context.resources.displayMetrics.heightPixels, surfaceHeight)
            // All slices share one composite scale; the portrait slice is not enlarged independently.
            layoutRow(row, 1920, 1080)
            assertTrue(row.imageAt(0).measuredWidth > 0)
            assertEquals(row.imageAt(0).measuredWidth * 2.0, row.imageAt(1).measuredWidth.toDouble(), 2.0)
            assertEquals(row.imageAt(0).measuredWidth / 2.0, row.imageAt(2).measuredWidth.toDouble(), 2.0)
            assertTrue(row.imageAt(2).measuredHeight < row.imageAt(0).measuredHeight * 2)
            assertSame(first, row.imageAt(0).bitmap())
            assertSame(second, row.imageAt(1).bitmap())
            assertSame(third, row.imageAt(2).bitmap())
            assertTrue(findViews(root, Button::class.java).isEmpty())
            assertTrue(findViews(root, TextView::class.java).all { it !is Button })
        } finally {
            controller.close()
            ShadowDisplayManager.removeDisplay(displayId)
            activity.finish()
        }
    }

    @Test
    fun completeCompositeFitsExternalViewportWithoutCropStretchOrReservedMargins() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val controller = ExternalReaderDisplay(activity)
        val displayId = addPresentationDisplay(activity, "w1920dp-h1080dp-land")
        try {
            controller.start()
            idle()
            val bitmap = Bitmap.createBitmap(1800, 1000, Bitmap.Config.ARGB_8888)
            controller.update(listOf(bitmap), null)
            val row = findHorizontalLinearLayout(currentPresentation().window!!.decorView)
            val image = row.imageAt(0)
            // Width-limited, height-limited, exact aspect, and portrait display.
            listOf(1920 to 1080, 2560 to 1080, 1800 to 1000, 800 to 1280).forEach { (width, height) ->
                layoutRow(row, width, height)
                val scale = minOf(width.toDouble() / bitmap.width, height.toDouble() / bitmap.height)
                assertEquals((bitmap.width * scale).toInt().toDouble(), image.width.toDouble(), 1.0)
                assertEquals((bitmap.height * scale).toInt().toDouble(), image.height.toDouble(), 1.0)
                assertEquals((width - image.width) / 2, image.left)
                assertEquals((height - image.height) / 2, image.top)
                assertTrue(image.left >= 0 && image.top >= 0)
                assertTrue(image.right <= width && image.bottom <= height)
                assertTrue(image.width == width || image.height == height)
                assertEquals(ImageView.ScaleType.FIT_CENTER, image.scaleType)
                val matrix = FloatArray(9)
                image.imageMatrix.getValues(matrix)
                assertEquals(matrix[android.graphics.Matrix.MSCALE_X], matrix[android.graphics.Matrix.MSCALE_Y], 0.0001f)
                val artwork = android.graphics.RectF(0f, 0f, bitmap.width.toFloat(), bitmap.height.toFloat())
                image.imageMatrix.mapRect(artwork)
                assertTrue(artwork.left >= -1f && artwork.top >= -1f)
                assertTrue(artwork.right <= image.width + 1f && artwork.bottom <= image.height + 1f)
                assertSame(bitmap, image.bitmap())
            }
        } finally {
            controller.close()
            ShadowDisplayManager.removeDisplay(displayId)
            activity.finish()
        }
    }

    @Test
    fun updateReplacesOldRowsAndEmptyLoadingOrErrorClearsStaleContent() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val controller = ExternalReaderDisplay(activity)
        val displayId = addPresentationDisplay(activity, "w1280dp-h720dp-land")
        try {
            controller.start()
            idle()
            val presentation = currentPresentation()
            val old = listOf(
                Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888),
                Bitmap.createBitmap(11, 11, Bitmap.Config.ARGB_8888),
            )
            val replacement = Bitmap.createBitmap(12, 12, Bitmap.Config.ARGB_8888)
            controller.update(old, null)
            assertEquals(2, findHorizontalLinearLayout(presentation.window!!.decorView).childCount)

            controller.update(listOf(replacement), null)
            val root = presentation.window!!.decorView
            val row = findHorizontalLinearLayout(root)
            assertEquals(1, row.childCount)
            assertSame(replacement, row.imageAt(0).bitmap())

            controller.update(emptyList(), "Loading page…")
            assertEquals(0, findHorizontalLinearLayout(root).childCount)
            val status = findStatus(root)
            assertEquals(View.VISIBLE, status.visibility)
            assertEquals("Loading page…", status.text.toString())

            controller.update(emptyList(), "Unable to read this page")
            assertEquals(0, findHorizontalLinearLayout(root).childCount)
            assertEquals(View.VISIBLE, status.visibility)
            assertEquals("Unable to read this page", status.text.toString())
        } finally {
            controller.close()
            ShadowDisplayManager.removeDisplay(displayId)
            activity.finish()
        }
    }

    @Test
    fun preservesFullListAcrossDisconnectAndReconnect() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val controller = ExternalReaderDisplay(activity)
        var displayId = addPresentationDisplay(activity, "w1920dp-h1080dp-land")
        try {
            controller.start()
            idle()
            val slices = listOf(
                Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888),
                Bitmap.createBitmap(20, 11, Bitmap.Config.ARGB_8888),
                Bitmap.createBitmap(9, 20, Bitmap.Config.ARGB_8888),
            )
            controller.update(slices, null)
            val oldPresentation = currentPresentation()
            ShadowDisplayManager.removeDisplay(displayId)
            idle()
            assertFalse(oldPresentation.isShowing)

            displayId = addPresentationDisplay(activity, "w1280dp-h720dp-land")
            idle()
            val row = findHorizontalLinearLayout(currentPresentation().window!!.decorView)
            assertEquals(slices.size, row.childCount)
            slices.forEachIndexed { index, bitmap -> assertSame(bitmap, row.imageAt(index).bitmap()) }
        } finally {
            controller.close()
            ShadowDisplayManager.removeDisplay(displayId)
            activity.finish()
        }
    }

    @Test
    fun cloneOnlyDisplayFallsBackWithoutPresentation() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val displayId = ShadowDisplayManager.addDisplay("w1280dp-h720dp-land", 0)
        val controller = ExternalReaderDisplay(activity)
        try {
            controller.start()
            idle()
            assertNull(currentPresentationOrNull())
            controller.update(emptyList(), "Unable to read this page")
            assertNull(currentPresentationOrNull())
        } finally {
            controller.close()
            ShadowDisplayManager.removeDisplay(displayId)
            activity.finish()
        }
    }

    @Test
    fun closeClearsPresentationAndIsIdempotent() {
        val activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        val controller = ExternalReaderDisplay(activity)
        val displayId = addPresentationDisplay(activity, "w1280dp-h720dp-land")
        try {
            controller.start()
            idle()
            assertNotNull(currentPresentationOrNull())
            controller.close()
            controller.close()
            assertNull(currentPresentationOrNull())

            // A closed controller must not reconnect or retain its prior presentation state.
            ShadowDisplayManager.removeDisplay(displayId)
            val replacementDisplayId = addPresentationDisplay(activity, "w1280dp-h720dp-land")
            idle()
            assertNull(currentPresentationOrNull())
            ShadowDisplayManager.removeDisplay(replacementDisplayId)
        } finally {
            controller.close()
            val manager = activity.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
            if (manager.getDisplay(displayId) != null) ShadowDisplayManager.removeDisplay(displayId)
            activity.finish()
        }
    }

    private fun addPresentationDisplay(context: Context, qualifiers: String): Int {
        val id = ShadowDisplayManager.addDisplay(qualifiers, 2)
        val manager = context.getSystemService(Context.DISPLAY_SERVICE) as DisplayManager
        shadowOf(manager.getDisplay(id)).setFlags(Display.FLAG_PRESENTATION)
        return id
    }

    private fun layoutRow(row: LinearLayout, width: Int, height: Int) {
        row.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        row.layout(0, 0, width, height)
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun currentPresentationOrNull(): Presentation? = ShadowDialog.getShownDialogs()
        .filterIsInstance<Presentation>().lastOrNull { it.isShowing }

    private fun currentPresentation(): Presentation =
        currentPresentationOrNull() ?: error("No active presentation")

    private fun findHorizontalLinearLayout(view: View): LinearLayout {
        if (view is LinearLayout && view.orientation == LinearLayout.HORIZONTAL) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findHorizontalLinearLayoutOrNull(view.getChildAt(index))?.let { return it }
            }
        }
        error("No horizontal slice row found")
    }

    private fun findHorizontalLinearLayoutOrNull(view: View): LinearLayout? = try {
        findHorizontalLinearLayout(view)
    } catch (_: IllegalStateException) {
        null
    }

    private fun findStatus(view: View): TextView = findViews(view, TextView::class.java)
        .firstOrNull { it.visibility == View.VISIBLE }
        ?: error("No visible status message")

    private fun <T : View> findViews(view: View, type: Class<T>): List<T> {
        val result = mutableListOf<T>()
        if (type.isInstance(view)) result += type.cast(view)
        if (view is ViewGroup) for (index in 0 until view.childCount) result += findViews(view.getChildAt(index), type)
        return result
    }

    private fun View.hasBackgroundColor(color: Int): Boolean =
        (background as? android.graphics.drawable.ColorDrawable)?.color == color

    private fun ViewGroup.children(): List<View> = (0 until childCount).map(::getChildAt)
    private fun ImageView.bitmap(): Bitmap = (drawable as BitmapDrawable).bitmap
    private fun ViewGroup.imageAt(index: Int): ImageView = getChildAt(index) as ImageView
}

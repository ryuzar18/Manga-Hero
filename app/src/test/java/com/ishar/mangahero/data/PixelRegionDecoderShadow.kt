package com.ishar.mangahero.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapRegionDecoder
import android.graphics.Rect
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.IOException
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow

/**
 * Robolectric 4.14's built-in region decoder returns blank bitmaps, even with native graphics.
 * This test adapter uses real PNG BitmapFactory decoding, then faithful source crops/sampling.
 * It verifies callers' pixel/count/region logic, not Android's native region codec implementation.
 */
@Implements(BitmapRegionDecoder::class)
class PixelRegionDecoderShadow {
    private var source: Bitmap? = null

    companion object {
        @JvmStatic @Implementation
        fun newInstance(input: InputStream, shareable: Boolean): BitmapRegionDecoder {
            val bitmap = BitmapFactory.decodeStream(input) ?: throw IOException("Invalid image")
            val decoder = Shadow.newInstanceOf(BitmapRegionDecoder::class.java)
            Shadow.extract<PixelRegionDecoderShadow>(decoder).source = bitmap
            return decoder
        }
        @JvmStatic @Implementation
        fun newInstance(bytes: ByteArray, offset: Int, length: Int, shareable: Boolean): BitmapRegionDecoder =
            newInstance(ByteArrayInputStream(bytes, offset, length), shareable)
    }
    @Implementation fun getWidth(): Int = source?.width ?: 0
    @Implementation fun getHeight(): Int = source?.height ?: 0
    @Implementation fun isRecycled(): Boolean = source == null
    @Implementation fun recycle() { source?.recycle(); source = null }
    @Implementation fun decodeRegion(rect: Rect, options: BitmapFactory.Options?): Bitmap {
        val original = source ?: error("Decoder closed")
        val crop = Bitmap.createBitmap(original, rect.left, rect.top, rect.width(), rect.height())
        val sample = options?.inSampleSize?.coerceAtLeast(1) ?: 1
        if (sample == 1) return if (crop === original) original.copy(Bitmap.Config.ARGB_8888, false) else crop
        val resized = Bitmap.createScaledBitmap(crop, (crop.width / sample).coerceAtLeast(1), (crop.height / sample).coerceAtLeast(1), false)
        if (crop !== original && crop !== resized) crop.recycle()
        return resized
    }
}

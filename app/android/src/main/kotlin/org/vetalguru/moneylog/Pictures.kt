package org.vetalguru.moneylog

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException

/** A photo made small, turned the way it was taken, and drawn anew: nothing of its place or time is left in it. */
object Pictures {
    private const val LONGEST = 800
    private const val MOST_BYTES = 140_000
    private const val BEST = 85
    private const val WORST = 40
    private const val STEP = 15
    private const val QUARTER = 90f

    /** Null when it is no picture this phone can read. */
    fun small(photo: ByteArray): ByteArray? {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(photo, 0, photo.size, size)
        val longest = maxOf(size.outWidth, size.outHeight)
        if (longest <= 0) return null
        // Read already smaller: a photo of a camera whole takes a hundred megabytes.
        var sample = 1
        while (longest / (sample * 2) >= LONGEST) sample *= 2
        val read =
            BitmapFactory.decodeByteArray(photo, 0, photo.size, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val scale = minOf(1f, LONGEST.toFloat() / maxOf(read.width, read.height))
        val turn = Matrix().apply {
            postScale(scale, scale)
            postRotate(turned(photo))
        }
        val drawn = Bitmap.createBitmap(read, 0, 0, read.width, read.height, turn, true)
        for (quality in BEST downTo WORST step STEP) {
            val out = ByteArrayOutputStream()
            drawn.compress(Bitmap.CompressFormat.JPEG, quality, out)
            if (out.size() <= MOST_BYTES) return out.toByteArray()
        }
        return null
    }

    private fun turned(photo: ByteArray): Float = try {
        when (ExifInterface(ByteArrayInputStream(photo)).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> QUARTER
            ExifInterface.ORIENTATION_ROTATE_180 -> 2 * QUARTER
            ExifInterface.ORIENTATION_ROTATE_270 -> 3 * QUARTER
            else -> 0f
        }
    } catch (_: IOException) {
        0f
    }
}

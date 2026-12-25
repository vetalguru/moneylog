package org.vetalguru.moneylog

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.ExifInterface
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PicturesTest {
    @Test
    fun `a photo is made small, turned upright and forgets where it was taken`() {
        val file = File.createTempFile("photo", ".jpg")
        val out = ByteArrayOutputStream()
        Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888).compress(Bitmap.CompressFormat.JPEG, 90, out)
        file.writeBytes(out.toByteArray())
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            // The middle of an ocean.
            setAttribute(ExifInterface.TAG_GPS_LATITUDE, "0/1,0/1,0/1")
            setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            saveAttributes()
        }
        val small = Pictures.small(file.readBytes())!!
        val image = BitmapFactory.decodeByteArray(small, 0, small.size)
        assertEquals("lying became standing", 600 to 800, image.width to image.height)
        assertTrue("${small.size}", small.size <= 140_000)
        assertNull(ExifInterface(ByteArrayInputStream(small)).getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        file.delete()
    }

    @Test
    fun `what is no picture is refused`() {
        assertNull(Pictures.small("not a picture".toByteArray()))
    }
}

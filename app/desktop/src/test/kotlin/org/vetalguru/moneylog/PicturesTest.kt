package org.vetalguru.moneylog

import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PicturesTest {
    private fun png(wide: Int, high: Int, dot: (Int, Int) -> Int): ByteArray {
        val image = BufferedImage(wide, high, BufferedImage.TYPE_INT_ARGB)
        for (x in 0 until wide) for (y in 0 until high) image.setRGB(x, y, dot(x, y))
        return ByteArrayOutputStream().also { ImageIO.write(image, "png", it) }.toByteArray()
    }

    @Test
    fun `a large one is made small, and keeps its shape`() {
        val small = Pictures.small(png(2400, 1200) { x, y -> OPAQUE or (x * y) })!!
        val image = ImageIO.read(small.inputStream())
        assertEquals(800 to 400, image.width to image.height)
        assertTrue("${small.size}", small.size <= 140_000)
    }

    @Test
    fun `noise is squeezed until it fits, or refused`() {
        val dots = Random(1)
        val small = Pictures.small(png(1000, 1000) { _, _ -> OPAQUE or dots.nextInt() })
        assertTrue(small == null || small.size <= 140_000)
    }

    @Test
    fun `a small one is not blown up, and what is seen through turns white`() {
        val image = ImageIO.read(Pictures.small(png(60, 40) { _, _ -> 0 })!!.inputStream())
        assertEquals(60 to 40, image.width to image.height)
        assertEquals(OPAQUE or 0xFFFFFF, image.getRGB(5, 5))
    }

    @Test
    fun `what is no picture is refused`() {
        assertNull(Pictures.small("not a picture".toByteArray()))
        assertNull(Pictures.small(ByteArray(0)))
    }

    private companion object {
        const val OPAQUE = 0xFF shl 24
    }
}

package org.vetalguru.moneylog

import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.IIOException
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam

/** A picture made small and drawn anew: nothing of its place or time is left in it. */
object Pictures {
    private const val LONGEST = 800
    private const val MOST_BYTES = 140_000
    private const val BEST = 85
    private const val WORST = 40
    private const val STEP = 15
    private const val PERCENT = 100f

    /** Null when it is no picture this computer can read. */
    fun small(file: ByteArray): ByteArray? {
        val read = try {
            ImageIO.read(ByteArrayInputStream(file)) ?: return null
        } catch (_: IIOException) {
            return null
        }
        val scale = minOf(1.0, LONGEST.toDouble() / maxOf(read.width, read.height))
        val wide = maxOf(1, (read.width * scale).toInt())
        val high = maxOf(1, (read.height * scale).toInt())
        // On white: a JPEG has nothing to see through.
        val drawn = BufferedImage(wide, high, BufferedImage.TYPE_INT_RGB)
        val g = drawn.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
        g.drawImage(read, 0, 0, wide, high, Color.WHITE, null)
        g.dispose()
        return (BEST downTo WORST step STEP).firstNotNullOfOrNull { q -> jpeg(drawn, q / PERCENT).takeIf { it.size <= MOST_BYTES } }
    }

    private fun jpeg(image: BufferedImage, quality: Float): ByteArray {
        val out = ByteArrayOutputStream()
        val writer = ImageIO.getImageWritersByFormatName("jpg").next()
        val how = writer.defaultWriteParam.apply {
            compressionMode = ImageWriteParam.MODE_EXPLICIT
            compressionQuality = quality
        }
        ImageIO.createImageOutputStream(out).use {
            writer.output = it
            writer.write(null, IIOImage(image, null, null), how)
        }
        writer.dispose()
        return out.toByteArray()
    }
}

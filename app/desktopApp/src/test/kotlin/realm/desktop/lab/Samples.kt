// Files of every kind the feed shows, made up on the spot.
package realm.desktop.lab

import realm.ByteReader
import realm.LocalFile
import realm.jvm.StreamReader
import java.awt.Color
import java.awt.GradientPaint
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import kotlin.math.PI
import kotlin.math.sin

internal object Samples {
    /** A sunset, as a PNG. */
    fun sunset(): ByteArray {
        val img = BufferedImage(960, 600, BufferedImage.TYPE_INT_RGB)
        img.createGraphics().apply {
            setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            paint = GradientPaint(0f, 0f, Color(0x2B2350), 0f, 420f, Color(0xF2935C))
            fillRect(0, 0, 960, 600)
            color = Color(0xFFE3A8)
            fillOval(420, 300, 120, 120)
            color = Color(0x1C2A44)
            fillRect(0, 400, 960, 200)
            dispose()
        }
        return ByteArrayOutputStream().also { ImageIO.write(img, "png", it) }.toByteArray()
    }

    /** Two seconds of a tone, as a WAV. */
    fun tone(): ByteArray {
        val rate = 16_000
        val pcm = ByteArray(rate * 4)
        for (i in 0 until rate * 2) {
            val v = (sin(2 * PI * 440 * i / rate) * 8000).toInt()
            pcm[2 * i] = v.toByte()
            pcm[2 * i + 1] = (v shr 8).toByte()
        }
        val sound = AudioInputStream(ByteArrayInputStream(pcm), AudioFormat(rate.toFloat(), 16, 1, true, false), rate * 2L)
        return ByteArrayOutputStream().also { AudioSystem.write(sound, AudioFileFormat.Type.WAVE, it) }.toByteArray()
    }

    /** One blank page, as a PDF. */
    fun page(): ByteArray = (
        "%PDF-1.4\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj\n2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj\n" +
            "3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 595 842]>>endobj\ntrailer<</Root 1 0 R>>\n%%EOF\n"
        ).toByteArray()

    /** Four seconds of a sunset sky, as an MP4. */
    fun video(): ByteArray = checkNotNull(Samples::class.java.getResourceAsStream("/media/sky.mp4")).use { it.readBytes() }
}

/** [bytes] as a file picked on this device. */
internal class SampleFile(override val name: String, override val mime: String, private val bytes: ByteArray) : LocalFile {
    override val size = bytes.size.toLong()
    override fun reader(): ByteReader = StreamReader(bytes.inputStream())
}

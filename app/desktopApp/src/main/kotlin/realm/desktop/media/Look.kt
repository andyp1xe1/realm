// A look inside a sound or film without playing it.
package realm.desktop.media

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.bytedeco.ffmpeg.avcodec.AVPacket
import org.bytedeco.ffmpeg.avformat.AVStream
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Surface
import realm.ApiException
import realm.FileType
import realm.Inside
import realm.Source
import realm.jvm.DiskCache
import realm.jvm.JFile
import realm.jvm.download
import realm.jvm.openedFile
import realm.readAll
import realm.waveform
import java.io.File
import java.io.IOException
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Tells FFmpeg's loader to unpack into [dir], and to leave freeing memory to us. Call it before anything of FFmpeg's. */
internal fun unpackFFmpegInto(dir: File) {
    val set = mapOf("cachedir" to dir.path, "cachedir.nosubdir" to "true", "maxPhysicalBytes" to "0", "nopointergc" to "true")
    set.forEach { (key, value) -> System.setProperty("org.bytedeco.javacpp.$key", value) }
}

/** This source's bytes; what's streamed is kept in [kept], and one that can't be is put whole in [fetched] first, as [name]. Blocking. */
internal fun Source.bytes(name: String, fetched: File, kept: File): Bytes = when (this) {
    is Source.Here -> (file as? JFile)?.let { DiskBytes(it.file) } ?: MemoryBytes(file.reader().use { it.readAll(MOST_IN_MEMORY) })

    is Source.There -> if (streams) {
        KeptBytes(url, DiskCache(kept, MEDIA_KEPT)) { RemoteBytes(url) { header() } }
    } else {
        val whole = openedFile(fetched, url, name)
        if (!whole.exists()) download(url, header(), whole)
        DiskBytes(whole)
    }
}

/** The most sound and film kept on disk, the least recently played going first. */
private const val MEDIA_KEPT = 500L * 1024 * 1024

/** Where sound and film are kept, next to FFmpeg in [natives]. */
internal fun mediaIn(natives: File) = File(natives.absoluteFile.parentFile, "media")

private const val MOST_IN_MEMORY = 64 * 1024 * 1024

private fun Source.There.header(): String? = try {
    runBlocking { auth() }
} catch (e: ApiException) {
    throw IOException(e.message, e)
}

/** As [realm.Platform.lookInside], with FFmpeg unpacked into [natives]. */
internal suspend fun lookInside(source: Source, type: FileType, loudness: Boolean, natives: File): Inside = withContext(Dispatchers.IO) {
    unpackFFmpegInto(natives)
    try {
        source.bytes("", natives, mediaIn(natives)).use { bytes ->
            Demuxer(bytes).use { d ->
                val film = d.film?.takeIf { type == FileType.Film }?.let { firstPicture(d, it) }
                Inside(
                    d.seconds?.let { (it * 1000).toLong() },
                    d.tag("title"),
                    d.tag("artist"),
                    film?.second,
                    film?.first,
                    if (loudness && type == FileType.Sound) d.sound?.let { waveform(levels(d, it)) } else null,
                )
            }
        }
    } catch (_: Unplayable) {
        Inside()
    } catch (e: LinkageError) {
        throw IOException("FFmpeg can't run here", e)
    }
}

/** Feeds a decoder the packets of [stream] alone. */
private fun Demuxer.only(stream: AVStream): () -> Pair<AVPacket?, Boolean> = {
    var p = next()
    while (p != null && p.stream_index() != stream.index()) {
        org.bytedeco.ffmpeg.global.avcodec.av_packet_free(p)
        p = next()
    }
    p to (p == null)
}

/** The first picture that isn't all but black, as a JPEG, and its proportions. */
private fun firstPicture(demuxer: Demuxer, film: AVStream): Pair<ByteArray, Float>? = Decoder(film.codecpar(), DECODING).use { decoder ->
    Painter(LONGEST).use { painter ->
        val packets = demuxer.only(film)
        var still: Still? = null
        var tries = 0
        while (tries++ < DARK_PICTURES && decoder.next(packets) == Decoder.Step.Frame) {
            val next = painter.paint(decoder.frame, 0.0) ?: continue
            still?.image?.close()
            still = next
            if (!next.isDark()) break
        }
        still?.let { upright(it, demuxer.quarterTurns(film)).also { _ -> it.image.close() } }
    }
}

private fun Still.isDark(): Boolean {
    val pixels = image.peekPixels() ?: return false
    val step = maxOf(1, image.width / 16)
    var sum = 0
    var n = 0
    for (x in 0 until image.width step step) {
        for (y in 0 until image.height step step) {
            val c = pixels.getColor(x, y)
            sum += maxOf(c shr 16 and 0xff, c shr 8 and 0xff, c and 0xff)
            n++
        }
    }
    return sum / n < 24
}

private fun upright(still: Still, turns: Int): Pair<ByteArray, Float> {
    val sideways = turns % 2 == 1
    val h = still.image.height.toFloat()
    val w = h * still.ratio
    val canvasW = (if (sideways) h else w).roundToInt()
    val canvasH = (if (sideways) w else h).roundToInt()
    return Surface.makeRasterN32Premul(canvasW, canvasH).use { s ->
        s.canvas.translate(canvasW / 2f, canvasH / 2f).rotate(90f * turns)
        s.canvas.drawImageRect(still.image, org.jetbrains.skia.Rect.makeXYWH(-w / 2, -h / 2, w, h))
        val jpeg = s.makeImageSnapshot().use { image -> checkNotNull(image.encodeToData(EncodedImageFormat.JPEG, 82)).use { it.bytes } }
        jpeg to canvasW.toFloat() / canvasH
    }
}

/** How loud the sound is, a step every [STEP] samples. */
private fun levels(demuxer: Demuxer, sound: AVStream): List<Float> = Decoder(sound.codecpar(), 1).use { decoder ->
    Resampler().use { resampler ->
        val packets = demuxer.only(sound)
        val levels = mutableListOf<Float>()
        var sum = 0L
        var n = 0
        while (decoder.next(packets) == Decoder.Step.Frame) {
            val pcm = resampler.convert(decoder.frame)
            for (i in pcm.indices step Resampler.FRAME_BYTES) {
                sum +=
                    abs((pcm[i].toInt() and 0xff) or (pcm[i + 1].toInt() shl 8)) +
                    abs((pcm[i + 2].toInt() and 0xff) or (pcm[i + 3].toInt() shl 8))
                if (++n == STEP) {
                    levels += sqrt(sum / (2f * n * Short.MAX_VALUE))
                    sum = 0
                    n = 0
                }
            }
        }
        if (n > 0) levels += sqrt(sum / (2f * n * Short.MAX_VALUE))
        levels
    }
}

private const val STEP = Resampler.RATE / 20
private const val DECODING = 2
private const val LONGEST = 960f
private const val DARK_PICTURES = 90

// A look inside a sound or film without playing it, with Android's own readers.
package realm.android

import android.content.Context
import android.graphics.Bitmap
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import realm.FileType
import realm.Inside
import realm.LocalFile
import realm.Source
import realm.waveform
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.sqrt

/** As [realm.Platform.lookInside]; [uriOf] gives a file on this device as Android names it. */
internal suspend fun lookInside(context: Context, source: Source, type: FileType, loudness: Boolean, uriOf: (LocalFile) -> Uri?): Inside {
    val headers = (source as? Source.There)?.auth()?.let { mapOf("Authorization" to it) }.orEmpty()
    return withContext(Dispatchers.IO) {
        val here = (source as? Source.Here)?.let { uriOf(it.file) ?: throw IOException("Can't read ${it.file.name}") }
        val facts = MediaMetadataRetriever()
        try {
            if (here != null) facts.setDataSource(context, here) else facts.setDataSource((source as Source.There).url, headers)
            val frame = if (type == FileType.Film) facts.picture() else null
            Inside(
                facts.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()?.takeIf { it > 0 },
                facts.text(MediaMetadataRetriever.METADATA_KEY_TITLE),
                facts.text(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                frame?.let { it.width.toFloat() / it.height },
                frame?.jpeg(),
                if (loudness && type == FileType.Sound) {
                    runCatching {
                        waveform(
                            levels {
                                if (here !=
                                    null
                                ) {
                                    setDataSource(context, here, null)
                                } else {
                                    setDataSource((source as Source.There).url, headers)
                                }
                            },
                        )
                    }.getOrNull()
                } else {
                    null
                },
            )
        } catch (e: RuntimeException) {
            if (here != null) Inside() else throw IOException("Can't look inside", e)
        } finally {
            facts.release()
        }
    }
}

private fun MediaMetadataRetriever.text(key: Int) = extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }

/** A picture that stands for the film, turned the way up it was held. */
private fun MediaMetadataRetriever.picture(): Bitmap? =
    getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, LONGEST, LONGEST)

private fun Bitmap.jpeg(): ByteArray = ByteArrayOutputStream().also { compress(Bitmap.CompressFormat.JPEG, 82, it) }.toByteArray()

/** How loud a sound is, a step every twentieth of a second, decoded as fast as it goes. */
private fun levels(open: MediaExtractor.() -> Unit): List<Float> {
    val extractor = MediaExtractor()
    try {
        extractor.open()
        val track = (0 until extractor.trackCount).firstOrNull { extractor.mimeOf(it).startsWith("audio/") } ?: return emptyList()
        extractor.selectTrack(track)
        val decoder = MediaCodec.createDecoderByType(extractor.mimeOf(track))
        try {
            decoder.configure(extractor.getTrackFormat(track), null, null, 0)
            decoder.start()
            return decoder.levels(extractor)
        } finally {
            decoder.release()
        }
    } finally {
        extractor.release()
    }
}

private fun MediaExtractor.mimeOf(track: Int) = getTrackFormat(track).getString(MediaFormat.KEY_MIME).orEmpty()

private fun MediaCodec.levels(from: MediaExtractor): List<Float> {
    val meter = Meter()
    val info = MediaCodec.BufferInfo()
    var fed = false
    while (true) {
        val room = if (fed) -1 else dequeueInputBuffer(WAIT_MICROS)
        if (room >= 0) {
            val n = from.readSampleData(checkNotNull(getInputBuffer(room)), 0)
            fed = n < 0
            queueInputBuffer(
                room,
                0,
                n.coerceAtLeast(0),
                from.sampleTime.coerceAtLeast(0),
                if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0,
            )
            from.advance()
        }
        val out = dequeueOutputBuffer(info, WAIT_MICROS)
        if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) meter.format(outputFormat)
        if (out < 0) continue
        if (info.size > 0) meter.hear(checkNotNull(getOutputBuffer(out)).order(ByteOrder.nativeOrder()), info.size)
        releaseOutputBuffer(out, false)
        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return meter.levels
    }
}

private class Meter {
    val levels = mutableListOf<Float>()
    private var step = 44_100 / 20
    private var floats = false
    private var sum = 0.0
    private var n = 0

    fun format(f: MediaFormat) {
        step = f.getInteger(MediaFormat.KEY_SAMPLE_RATE) * f.getInteger(MediaFormat.KEY_CHANNEL_COUNT) / 20
        floats = f.containsKey(MediaFormat.KEY_PCM_ENCODING) && f.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_FLOAT
    }

    fun hear(pcm: ByteBuffer, bytes: Int) {
        val end = pcm.position() + bytes
        while (pcm.position() + (if (floats) 4 else 2) <= end) {
            sum += abs(if (floats) pcm.getFloat().toDouble() else pcm.getShort() / 32768.0)
            if (++n < step) continue
            levels += sqrt(sum / n).toFloat()
            sum = 0.0
            n = 0
        }
    }
}

private const val WAIT_MICROS = 10_000L
private const val LONGEST = 960

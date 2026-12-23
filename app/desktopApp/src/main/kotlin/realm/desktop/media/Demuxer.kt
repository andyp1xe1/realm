// FFmpeg's side of a file: what streams it has, and their packets in order.
package realm.desktop.media

import org.bytedeco.ffmpeg.avcodec.AVCodec
import org.bytedeco.ffmpeg.avcodec.AVPacket
import org.bytedeco.ffmpeg.avcodec.AVPacketSideData
import org.bytedeco.ffmpeg.avformat.AVFormatContext
import org.bytedeco.ffmpeg.avformat.AVInputFormat
import org.bytedeco.ffmpeg.avformat.AVStream
import org.bytedeco.ffmpeg.avformat.Read_packet_Pointer_BytePointer_int
import org.bytedeco.ffmpeg.avformat.Seek_Pointer_long_int
import org.bytedeco.ffmpeg.avformat.Write_packet_Pointer_BytePointer_int
import org.bytedeco.ffmpeg.avutil.AVDictionary
import org.bytedeco.ffmpeg.global.avcodec.AVDISCARD_ALL
import org.bytedeco.ffmpeg.global.avcodec.AV_PKT_DATA_DISPLAYMATRIX
import org.bytedeco.ffmpeg.global.avcodec.av_packet_alloc
import org.bytedeco.ffmpeg.global.avcodec.av_packet_free
import org.bytedeco.ffmpeg.global.avcodec.av_packet_side_data_get
import org.bytedeco.ffmpeg.global.avformat.AVSEEK_FLAG_BACKWARD
import org.bytedeco.ffmpeg.global.avformat.AVSEEK_FORCE
import org.bytedeco.ffmpeg.global.avformat.AVSEEK_SIZE
import org.bytedeco.ffmpeg.global.avformat.AV_DISPOSITION_ATTACHED_PIC
import org.bytedeco.ffmpeg.global.avformat.av_find_best_stream
import org.bytedeco.ffmpeg.global.avformat.av_read_frame
import org.bytedeco.ffmpeg.global.avformat.av_seek_frame
import org.bytedeco.ffmpeg.global.avformat.avformat_alloc_context
import org.bytedeco.ffmpeg.global.avformat.avformat_close_input
import org.bytedeco.ffmpeg.global.avformat.avformat_find_stream_info
import org.bytedeco.ffmpeg.global.avformat.avformat_open_input
import org.bytedeco.ffmpeg.global.avformat.avio_alloc_context
import org.bytedeco.ffmpeg.global.avformat.avio_context_free
import org.bytedeco.ffmpeg.global.avutil.AVERROR_EOF
import org.bytedeco.ffmpeg.global.avutil.AVMEDIA_TYPE_AUDIO
import org.bytedeco.ffmpeg.global.avutil.AVMEDIA_TYPE_VIDEO
import org.bytedeco.ffmpeg.global.avutil.AV_LOG_FATAL
import org.bytedeco.ffmpeg.global.avutil.AV_NOPTS_VALUE
import org.bytedeco.ffmpeg.global.avutil.av_dict_get
import org.bytedeco.ffmpeg.global.avutil.av_display_rotation_get
import org.bytedeco.ffmpeg.global.avutil.av_free
import org.bytedeco.ffmpeg.global.avutil.av_log_set_level
import org.bytedeco.ffmpeg.global.avutil.av_malloc
import org.bytedeco.javacpp.BytePointer
import org.bytedeco.javacpp.IntPointer
import org.bytedeco.javacpp.Pointer
import java.io.IOException
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlin.math.roundToInt

/** Something about the file, or this build of FFmpeg, that keeps it from being played. */
internal class Unplayable(message: String) : IOException(message)

/** Seconds from the start of the file for a timestamp in this stream's units; null when it has none. */
internal class TimeBase(private val unit: Double, private val start: Double) {
    fun seconds(ts: Long): Double? = if (ts == AV_NOPTS_VALUE) null else ts * unit - start
}

/**
 * What FFmpeg calls back into. JavaCPP has ten places for each kind and hands them out without a lock, so two files opened at
 * once could end up reading each other: they're taken one at a time here, and no more than there are.
 */
private object Callbacks {
    val free = Semaphore(8)

    fun <T> make(callback: () -> T): T = synchronized(this, callback)

    fun drop(vararg callbacks: Pointer) {
        synchronized(this) { callbacks.forEach { it.close() } }
        free.release()
    }
}

/** The packets of [bytes]. For one thread; close it once the decoders of its streams are closed. */
internal class Demuxer(private val bytes: Bytes) : AutoCloseable {
    private var at = 0L
    private var failure: IOException? = null

    init {
        if (!Callbacks.free.tryAcquire(20, TimeUnit.SECONDS)) throw IOException("Too many files are open")
    }

    private val reader = Callbacks.make { Reader() }
    private val seeker = Callbacks.make { Seeker() }

    private inner class Reader : Read_packet_Pointer_BytePointer_int() {
        private val chunk = ByteArray(BUFFER)
        override fun call(opaque: Pointer?, buf: BytePointer, size: Int): Int = try {
            val n = bytes.read(at, chunk, min(size, chunk.size))
            if (n > 0) {
                buf.put(chunk, 0, n)
                at += n
                n
            } else {
                AVERROR_EOF
            }
        } catch (e: IOException) {
            failure = e
            FAILED
        }
    }

    private inner class Seeker : Seek_Pointer_long_int() {
        override fun call(opaque: Pointer?, offset: Long, whence: Int): Long {
            at = when (whence and AVSEEK_FORCE.inv()) {
                AVSEEK_SIZE -> return bytes.size
                0 -> offset
                1 -> at + offset
                2 -> bytes.size + offset
                else -> return -1
            }
            return at
        }
    }

    private val io = avio_alloc_context(
        BytePointer(av_malloc(BUFFER.toLong())),
        BUFFER,
        0,
        null,
        reader,
        null as Write_packet_Pointer_BytePointer_int?,
        seeker,
    )
    private val format: AVFormatContext = avformat_alloc_context().apply { pb(io) }
    private var opened = false

    val sound: AVStream?
    val film: AVStream?
    val seconds: Double?

    init {
        try {
            val status = avformat_open_input(format, null as String?, null as AVInputFormat?, null as AVDictionary?)
            if (status < 0) throw failure ?: Unplayable("Can't play this kind of file")
            opened = true
            avformat_find_stream_info(format, null as AVDictionary?)
            failure?.let { throw it }
            sound = best(AVMEDIA_TYPE_AUDIO)
            film = best(AVMEDIA_TYPE_VIDEO)?.takeIf { it.disposition() and AV_DISPOSITION_ATTACHED_PIC == 0 }
            if (sound == null && film == null) throw Unplayable("There's nothing to play in this file")
            for (i in 0 until format.nb_streams()) {
                if (i != sound?.index() && i != film?.index()) format.streams(i).discard(AVDISCARD_ALL)
            }
            seconds = format.duration().takeIf { it > 0 }?.let { it / MICROS }
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    private fun best(type: Int): AVStream? =
        av_find_best_stream(format, type, -1, -1, null as AVCodec?, 0).takeIf { it >= 0 }?.let(format::streams)

    /** What the file says of itself under [name], as in title or artist. */
    fun tag(name: String): String? = listOfNotNull(format.metadata(), sound?.metadata()).firstNotNullOfOrNull { tags ->
        av_dict_get(tags, name, null, 0)?.value()?.getString(Charsets.UTF_8)?.trim()?.takeIf { it.isNotEmpty() }
    }

    fun timeBase(s: AVStream): TimeBase {
        val start = format.start_time().takeIf { it != AV_NOPTS_VALUE } ?: 0
        return TimeBase(s.time_base().num().toDouble() / s.time_base().den(), start / MICROS)
    }

    /** How many quarter turns clockwise the film's pictures need, as phones record them. */
    fun quarterTurns(film: AVStream): Int {
        val c = film.codecpar()
        val matrix: AVPacketSideData = c.coded_side_data()
            ?.let { av_packet_side_data_get(it, c.nb_coded_side_data(), AV_PKT_DATA_DISPLAYMATRIX) } ?: return 0
        val degrees = av_display_rotation_get(IntPointer(matrix.data()))
        return if (degrees.isNaN()) 0 else (-degrees / 90).roundToInt().mod(4)
    }

    /** The next packet of [sound] or [film], for the caller to free; null at the end. */
    fun next(): AVPacket? {
        while (true) {
            val p = av_packet_alloc()
            val status = av_read_frame(format, p)
            if (status >= 0 && (p.stream_index() == sound?.index() || p.stream_index() == film?.index())) return p
            av_packet_free(p)
            if (status >= 0) continue
            failure?.let {
                failure = null
                throw it
            }
            return null
        }
    }

    /** Goes on from the last place at or before [seconds] that decoding can start from. */
    fun seek(seconds: Double) {
        val start = format.start_time().takeIf { it != AV_NOPTS_VALUE } ?: 0
        failure = null
        av_seek_frame(format, -1, (seconds * MICROS).toLong() + start, AVSEEK_FLAG_BACKWARD)
        failure?.let {
            failure = null
            throw it
        }
    }

    override fun close() {
        if (opened) avformat_close_input(format)
        av_free(io.buffer())
        avio_context_free(io)
        Callbacks.drop(reader, seeker)
    }

    private companion object {
        const val BUFFER = 64 * 1024
        const val MICROS = 1_000_000.0

        /** AVERROR(EIO) */
        const val FAILED = -5

        init {
            av_log_set_level(AV_LOG_FATAL)
        }
    }
}

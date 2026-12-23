// From packets to what's heard and seen: 16-bit stereo sound, and pictures ready to draw.
package realm.desktop.media

import org.bytedeco.ffmpeg.avcodec.AVCodecContext
import org.bytedeco.ffmpeg.avcodec.AVCodecParameters
import org.bytedeco.ffmpeg.avcodec.AVPacket
import org.bytedeco.ffmpeg.avutil.AVChannelLayout
import org.bytedeco.ffmpeg.avutil.AVDictionary
import org.bytedeco.ffmpeg.avutil.AVFrame
import org.bytedeco.ffmpeg.global.avcodec.av_packet_free
import org.bytedeco.ffmpeg.global.avcodec.avcodec_alloc_context3
import org.bytedeco.ffmpeg.global.avcodec.avcodec_find_decoder
import org.bytedeco.ffmpeg.global.avcodec.avcodec_flush_buffers
import org.bytedeco.ffmpeg.global.avcodec.avcodec_free_context
import org.bytedeco.ffmpeg.global.avcodec.avcodec_open2
import org.bytedeco.ffmpeg.global.avcodec.avcodec_parameters_to_context
import org.bytedeco.ffmpeg.global.avcodec.avcodec_receive_frame
import org.bytedeco.ffmpeg.global.avcodec.avcodec_send_packet
import org.bytedeco.ffmpeg.global.avutil.AVCOL_PRI_BT709
import org.bytedeco.ffmpeg.global.avutil.AVCOL_RANGE_JPEG
import org.bytedeco.ffmpeg.global.avutil.AVCOL_SPC_RGB
import org.bytedeco.ffmpeg.global.avutil.AVCOL_TRC_IEC61966_2_1
import org.bytedeco.ffmpeg.global.avutil.AV_PIX_FMT_BGRA
import org.bytedeco.ffmpeg.global.avutil.AV_SAMPLE_FMT_S16
import org.bytedeco.ffmpeg.global.avutil.av_channel_layout_default
import org.bytedeco.ffmpeg.global.avutil.av_frame_alloc
import org.bytedeco.ffmpeg.global.avutil.av_frame_free
import org.bytedeco.ffmpeg.global.avutil.av_frame_get_buffer
import org.bytedeco.ffmpeg.global.swresample.swr_alloc_set_opts2
import org.bytedeco.ffmpeg.global.swresample.swr_convert
import org.bytedeco.ffmpeg.global.swresample.swr_free
import org.bytedeco.ffmpeg.global.swresample.swr_get_out_samples
import org.bytedeco.ffmpeg.global.swresample.swr_init
import org.bytedeco.ffmpeg.global.swscale.SWS_BILINEAR
import org.bytedeco.ffmpeg.global.swscale.sws_alloc_context
import org.bytedeco.ffmpeg.global.swscale.sws_freeContext
import org.bytedeco.ffmpeg.global.swscale.sws_scale_frame
import org.bytedeco.ffmpeg.swresample.SwrContext
import org.bytedeco.javacpp.BytePointer
import org.bytedeco.javacpp.Pointer
import org.bytedeco.javacpp.PointerPointer
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.Data
import org.jetbrains.skia.Image
import org.jetbrains.skia.ImageInfo
import kotlin.math.max

/** Turns one stream's packets into frames. For one thread. */
internal class Decoder(parameters: AVCodecParameters, threads: Int) : AutoCloseable {
    private val context: AVCodecContext
    val frame: AVFrame = av_frame_alloc()

    init {
        val codec = avcodec_find_decoder(parameters.codec_id()) ?: throw Unplayable("Can't play this kind of file")
        context = avcodec_alloc_context3(codec)
        avcodec_parameters_to_context(context, parameters)
        context.thread_count(threads)
        if (avcodec_open2(context, codec, null as AVDictionary?) < 0) {
            close()
            throw Unplayable("Can't play this kind of file")
        }
    }

    private var ending = false

    enum class Step { Frame, Starved, Done }

    /**
     * Decodes into [frame], feeding on [packets]: a packet to use up, or null with whether that was the end.
     * [Step.Starved] when it needs one that isn't there yet. Damaged packets are skipped.
     */
    fun next(packets: () -> Pair<AVPacket?, Boolean>): Step {
        while (true) {
            if (avcodec_receive_frame(context, frame) >= 0) return Step.Frame
            if (ending) return Step.Done
            val (packet, last) = packets()
            if (packet == null && !last) return Step.Starved
            avcodec_send_packet(context, packet)
            packet?.let(::av_packet_free)
            ending = last
        }
    }

    /** Forgets what came before, to go on from another place. */
    fun flush() {
        avcodec_flush_buffers(context)
        ending = false
    }

    override fun close() {
        av_frame_free(frame)
        avcodec_free_context(context)
    }
}

/** Resamples decoded sound to [RATE], two channels of 16 bits. For one thread. */
internal class Resampler : AutoCloseable {
    private var context: SwrContext? = null
    private var from: Triple<Int, Int, Int>? = null
    private val stereo = AVChannelLayout().also { av_channel_layout_default(it, 2) }
    private var out = BytePointer(0L)
    private val planes = PointerPointer<Pointer>(1L)

    fun convert(frame: AVFrame): ByteArray {
        val now = Triple(frame.sample_rate(), frame.format(), frame.ch_layout().nb_channels())
        if (context == null || now != from) {
            context?.let(::swr_free)
            val layout = frame.ch_layout()
            if (layout.order() == 0) av_channel_layout_default(layout, layout.nb_channels())
            val c = SwrContext(null as Pointer?)
            swr_alloc_set_opts2(c, stereo, AV_SAMPLE_FMT_S16, RATE, layout, frame.format(), frame.sample_rate(), 0, null)
            if (swr_init(c) < 0) throw Unplayable("Can't play the sound in this file")
            context = c
            from = now
        }
        val room = swr_get_out_samples(context, frame.nb_samples())
        if (out.capacity() < room.toLong() * FRAME_BYTES) {
            out.close()
            out = BytePointer(room.toLong() * FRAME_BYTES)
        }
        planes.put(0, out)
        val n = max(0, swr_convert(context, planes, room, frame.extended_data(), frame.nb_samples()))
        return ByteArray(n * FRAME_BYTES).also { out.position(0).get(it) }
    }

    /** Forgets the sound still held back for the next frame. */
    fun flush() {
        context?.let(::swr_free)
        context = null
    }

    override fun close() {
        flush()
        out.close()
        planes.close()
        stereo.close()
    }

    companion object {
        const val RATE = 48_000
        const val FRAME_BYTES = 4
    }
}

/** A film's picture, due [at] seconds; [ratio] is its width over its height before any turning. */
internal class Still(val at: Double, val image: Image, val ratio: Float)

/** Converts decoded pictures to ones Skia draws, no longer on any side than [longest]. For one thread. */
internal class Painter(private val longest: Float = SCREEN) : AutoCloseable {
    private val context = sws_alloc_context().apply {
        flags(SWS_BILINEAR)
        threads(THREADS)
    }
    private var target: AVFrame? = null

    fun paint(frame: AVFrame, at: Double): Still? {
        val scale = minOf(1f, longest / max(frame.width(), frame.height()))
        val w = max(2, (frame.width() * scale).toInt())
        val h = max(2, (frame.height() * scale).toInt())
        val out = target?.takeIf { it.width() == w && it.height() == h } ?: av_frame_alloc().also {
            target?.let(::av_frame_free)
            target = it
            it.width(w).height(h).format(AV_PIX_FMT_BGRA)
            it.colorspace(AVCOL_SPC_RGB).color_range(AVCOL_RANGE_JPEG).color_primaries(AVCOL_PRI_BT709).color_trc(AVCOL_TRC_IEC61966_2_1)
            av_frame_get_buffer(it, 0)
        }
        if (sws_scale_frame(context, out, frame) < 0) return null
        val row = out.linesize(0)
        val pixels = Data.makeUninitialized(row * h)
        Pointer.memcpy(At(pixels.writableData()), out.data(0), row.toLong() * h)
        val image = Image.makeRaster(ImageInfo(w, h, ColorType.BGRA_8888, ColorAlphaType.OPAQUE), pixels, row)
        pixels.close()
        val pixel = frame.sample_aspect_ratio().let { if (it.num() > 0 && it.den() > 0) it.num().toFloat() / it.den() else 1f }
        return Still(at, image, frame.width() * pixel / frame.height())
    }

    override fun close() {
        target?.let(::av_frame_free)
        sws_freeContext(context)
    }

    private class At(place: Long) : BytePointer(null as Pointer?) {
        init {
            address = place
        }
    }

    private companion object {
        const val THREADS = 4
        const val SCREEN = 1920f
    }
}

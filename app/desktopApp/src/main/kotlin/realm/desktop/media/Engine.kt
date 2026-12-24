// Plays one file: a thread that reads its packets, and one that decodes them and keeps sound and picture in time.
package realm.desktop.media

import org.bytedeco.ffmpeg.avcodec.AVPacket
import org.bytedeco.ffmpeg.global.avcodec.av_packet_free
import java.io.IOException
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Seconds that pass while [running]. For one thread to set; any may ask. */
private class Clock {
    private class Reading(val at: Double, val since: Long?)

    @Volatile private var reading = Reading(0.0, null)

    fun now(): Double = reading.let { r -> r.at + (r.since?.let { System.nanoTime() - it } ?: 0) / 1e9 }

    fun set(at: Double) {
        reading = Reading(at, reading.since?.let { System.nanoTime() })
    }

    fun run(running: Boolean) {
        if (running != (reading.since != null)) reading = Reading(now(), if (running) System.nanoTime() else null)
    }
}

/** What an [Engine] found out about its file once it's open. */
internal class Facts(val seconds: Double?, val film: Boolean, val quarterTurns: Int)

/**
 * Plays what [open] gives, from its start, until it's closed. Its functions return at once, on any thread.
 * [line] gives the sound card, or null when there's none.
 */
internal class Engine(private val open: () -> Bytes, private val line: () -> SourceDataLine? = ::speakers, from: Double = 0.0) :
    AutoCloseable {
    @Volatile var facts: Facts? = null
        private set

    @Volatile var problem: String? = null
        private set

    /** It played to the end. */
    @Volatile var ended = false
        private set

    /** It wants to play, but has nothing yet to play. */
    @Volatile var waiting = true
        private set

    private val lock = Object()
    private var paused = false
    private var closed = false
    private var seekTo: Double? = from.takeIf { it > 0 }
    private var landing: Double? = null
    private var readAll = false
    private val sound = Packets()
    private val film = Packets()
    private var bytes: Bytes? = null
    private var still: Still? = null
    private val clock = Clock()

    private class Packets {
        val list = ArrayDeque<AVPacket>()
        var bytes = 0L
        fun add(p: AVPacket) {
            list.addLast(p)
            bytes += p.size()
        }

        fun take(): AVPacket? = list.removeFirstOrNull()?.also { bytes -= it.size() }
        fun clear() {
            list.forEach(::av_packet_free)
            list.clear()
            bytes = 0
        }
    }

    /** In seconds. */
    val position: Double get() = synchronized(lock) { seekTo ?: landing } ?: clock.now()

    /** The picture due now, once: the caller closes its image. */
    fun takeStill(): Still? = synchronized(lock) { still.also { still = null } }

    fun pause(on: Boolean) = change { paused = on }

    fun seek(seconds: Double) = change {
        seekTo = max(0.0, seconds)
        ended = false
    }

    override fun close() = change {
        closed = true
        thread(isDaemon = true, name = "realm-player-close") { bytes?.close() }
    }

    private fun change(set: () -> Unit) = synchronized(lock) {
        set()
        lock.notifyAll()
    }

    init {
        thread(isDaemon = true, name = "realm-player-read") { read() }
    }

    private fun read() {
        try {
            val source = open()
            synchronized(lock) { bytes = source }
            source.use {
                Demuxer(source).use { demuxer ->
                    val show = show(demuxer)
                    try {
                        feed(demuxer)
                    } finally {
                        show.join()
                        synchronized(lock) { listOf(sound, film).forEach { it.clear() } }
                    }
                }
            }
        } catch (e: IOException) {
            fail(e.message ?: "Can't read the file")
        } catch (e: LinkageError) {
            fail("Can't play this here")
        }
    }

    private fun fail(why: String) = change {
        if (!closed) problem = why
        closed = true
    }

    private fun full() = max(sound.list.size, film.list.size) > 0 &&
        (sound.bytes + film.bytes > MOST || (sound.bytes + film.bytes > ENOUGH && (sound.list.size > MANY || film.list.size > MANY)))

    private fun feed(demuxer: Demuxer) {
        while (true) {
            val target = synchronized(lock) {
                while (!closed && seekTo == null && (readAll || full())) lock.wait()
                if (closed) return
                seekTo
            }
            if (target != null) {
                demuxer.seek(target)
                change {
                    sound.clear()
                    film.clear()
                    readAll = false
                    landing = target
                    if (seekTo == target) seekTo = null
                }
            }
            val packet = demuxer.next()
            change {
                when {
                    packet == null -> readAll = true
                    packet.stream_index() == demuxer.film?.index() -> film.add(packet)
                    else -> sound.add(packet)
                }
            }
        }
    }

    private fun show(demuxer: Demuxer): Thread {
        val voice = demuxer.sound?.let { s -> line()?.let { Sound(it, Decoder(s.codecpar(), 1), demuxer.timeBase(s)) } }
        val picture = demuxer.film?.let { Film(Decoder(it.codecpar(), THREADS), demuxer.timeBase(it)) }
        if (voice == null && picture == null) throw Unplayable("There's no sound output to play it on")
        facts = Facts(demuxer.seconds, picture != null, demuxer.film?.let(demuxer::quarterTurns) ?: 0)
        return thread(isDaemon = true, name = "realm-player-show") {
            try {
                present(voice, picture)
            } catch (e: IOException) {
                fail(e.message ?: "Can't play this file")
            } finally {
                voice?.close()
                picture?.close()
                synchronized(lock) { still.also { still = null } }?.image?.close()
            }
        }
    }

    private fun present(voice: Sound?, picture: Film?) {
        while (true) {
            val jump: Double?
            val playing: Boolean
            synchronized(lock) {
                if (closed) return
                jump = landing.takeIf { seekTo == null }
                playing = !paused && !ended && seekTo == null
            }
            if (jump != null) {
                voice?.flush(jump)
                picture?.flush(jump)
                clock.set(jump)
                synchronized(lock) { if (landing == jump) landing = null }
            }
            voice?.run(playing)
            var busy = false
            if (playing && voice != null) busy = voice.step()
            if (picture != null) busy = picture.step() || busy

            val dry = !(voice?.ready ?: false) && !(picture?.ready ?: false)
            val finished = synchronized(lock) { readAll && landing == null && seekTo == null } &&
                (voice?.finished ?: true) && (picture?.finished ?: true)
            waiting = playing && dry && !finished
            clock.run(playing && !waiting)
            if (playing && finished && clock.now() >= max(voice?.let { it.until + TAIL } ?: 0.0, picture?.until ?: 0.0)) {
                clock.run(false)
                ended = true
            }
            if (!busy) synchronized(lock) { if (!closed) lock.wait(if (playing) STEP_MILLIS else IDLE_MILLIS) }
        }
    }

    private fun takePacket(from: Packets): Pair<AVPacket?, Boolean> = synchronized(lock) {
        if (landing != null || seekTo != null) return null to false
        val p = from.take()
        if (p != null) lock.notifyAll()
        p to (p == null && readAll)
    }

    /** Sound on its way to the [line], which sets the time for the picture. */
    private inner class Sound(private val line: SourceDataLine, private val decoder: Decoder, private val base: TimeBase) {
        private val resampler = Resampler()
        private var pcm = ByteArray(0)
        private var done = 0
        private var pcmAt = 0.0
        private var from = 0.0
        private var drained = false

        /** When the last of what the line was given ends, in seconds. */
        var until = 0.0
            private set

        val ready get() = done < pcm.size || held() > 0
        val finished get() = drained && done >= pcm.size

        private fun held() = (line.bufferSize - line.available()) / BYTES_A_SECOND

        fun run(on: Boolean) {
            if (on && !line.isRunning && !line.isActive) line.start()
            if (!on && (line.isRunning || line.isActive)) line.stop()
        }

        fun flush(to: Double) {
            line.stop()
            line.flush()
            decoder.flush()
            resampler.flush()
            pcm = ByteArray(0)
            done = 0
            from = to
            until = to
            drained = false
        }

        fun step(): Boolean {
            if (done >= pcm.size && !next()) return false
            val held = held()
            if (held > 0 && !drained && abs(until - held - clock.now()) > DRIFT) clock.set(until - held)
            val at = pcmAt + done / BYTES_A_SECOND
            if (held <= 0 && at > clock.now() + LEAD) return false
            val n = min(line.available(), pcm.size - done) / Resampler.FRAME_BYTES * Resampler.FRAME_BYTES
            if (n <= 0) return false
            line.write(pcm, done, n)
            if (held <= 0) clock.set(at)
            done += n
            until = pcmAt + done / BYTES_A_SECOND
            return true
        }

        private fun next(): Boolean {
            while (true) {
                when (decoder.next { takePacket(sound) }) {
                    Decoder.Step.Starved -> return false

                    Decoder.Step.Done -> {
                        drained = true
                        return false
                    }

                    Decoder.Step.Frame -> {
                        val at = base.seconds(decoder.frame.best_effort_timestamp()) ?: until
                        val all = resampler.convert(decoder.frame)
                        val early = ((from - at) * Resampler.RATE).toInt().coerceAtLeast(0) * Resampler.FRAME_BYTES
                        if (early >= all.size) continue
                        pcm = all
                        done = early
                        pcmAt = at
                        return true
                    }
                }
            }
        }

        fun close() {
            line.stop()
            line.flush()
            line.close()
            decoder.close()
            resampler.close()
        }
    }

    private inner class Film(private val decoder: Decoder, private val base: TimeBase) {
        private val painter = Painter()
        private val coming = ArrayDeque<Still>()
        private var from = 0.0
        private var fresh = true
        private var drained = false
        private var shownAt = 0L
        var until = 0.0
            private set

        val ready get() = coming.isNotEmpty()
        val finished get() = drained && coming.isEmpty()

        fun flush(to: Double) {
            decoder.flush()
            coming.forEach { it.image.close() }
            coming.clear()
            from = to
            fresh = true
            drained = false
            until = to
        }

        fun step(): Boolean {
            val decoded = coming.size < AHEAD && next()
            var due: Still? = null
            while (coming.isNotEmpty() && (fresh || coming.first().at <= clock.now())) {
                due?.image?.close()
                due = coming.removeFirst()
                fresh = false
            }
            due?.let(::show)
            return decoded
        }

        private fun show(due: Still) {
            shownAt = System.nanoTime()
            synchronized(lock) { still.also { still = due } }?.image?.close()
        }

        private fun next(): Boolean {
            while (true) {
                when (decoder.next { takePacket(film) }) {
                    Decoder.Step.Starved -> return false

                    Decoder.Step.Done -> {
                        drained = true
                        return false
                    }

                    Decoder.Step.Frame -> {
                        val at = base.seconds(decoder.frame.best_effort_timestamp()) ?: until
                        until = at
                        val late = !fresh && at < clock.now() - LATE && System.nanoTime() - shownAt < LONGEST_FREEZE
                        if (late || at < from - EARLY) continue
                        painter.paint(decoder.frame, at)?.let(coming::addLast)
                        return true
                    }
                }
            }
        }

        fun close() {
            coming.forEach { it.image.close() }
            painter.close()
            decoder.close()
        }
    }

    private companion object {
        const val BYTES_A_SECOND = Resampler.RATE * Resampler.FRAME_BYTES.toDouble()
        const val STEP_MILLIS = 4L
        const val IDLE_MILLIS = 100L
        const val THREADS = 6

        /** Pictures decoded ahead of time. */
        const val AHEAD = 3

        /** Packets held before reading on waits, by bytes and by count. */
        const val ENOUGH = 2L * 1024 * 1024
        const val MANY = 200
        const val MOST = 48L * 1024 * 1024

        /** In seconds: how far the sound may stray from the clock, and how far ahead of time it's handed over. */
        const val DRIFT = 0.04
        const val LEAD = 0.02

        /** In seconds: what the sound card may still be playing once it has taken the last of the sound. */
        const val TAIL = 0.1

        /** In seconds: how early a picture still counts as the one asked for, and how late one is skipped. */
        const val EARLY = 0.02
        const val LATE = 0.1
        const val LONGEST_FREEZE = 300_000_000L
    }
}

/** The default sound output, or null when there's none. */
internal fun speakers(): SourceDataLine? = runCatching {
    val format = AudioFormat(Resampler.RATE.toFloat(), 16, 2, true, false)
    AudioSystem.getSourceDataLine(format).apply { open(format, Resampler.RATE * Resampler.FRAME_BYTES / 4) }
}.getOrNull()

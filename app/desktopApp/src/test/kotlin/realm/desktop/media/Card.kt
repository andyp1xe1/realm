package realm.desktop.media

import java.lang.reflect.Proxy
import javax.sound.sampled.SourceDataLine
import kotlin.math.abs
import kotlin.math.max

/** A sound card that plays in real time into a list. */
internal class Card {
    private val room = 48_000
    private var buffered = 0.0
    private var since = System.nanoTime()
    private var running = false
    var bytes = 0
        private set
    var loudest = 0
        private set

    private fun settle() {
        val now = System.nanoTime()
        if (running) buffered = max(0.0, buffered - (now - since) / 1e9 * Resampler.RATE * Resampler.FRAME_BYTES)
        since = now
    }

    @Synchronized
    private fun call(name: String, args: Array<Any?>?): Any? {
        settle()
        return when (name) {
            "start" -> running = true

            "stop" -> running = false

            "flush" -> buffered = 0.0

            "isRunning", "isActive" -> running

            "getBufferSize" -> room

            "available" -> room - buffered.toInt()

            "write" -> {
                val (data, from, length) = args!!
                data as ByteArray
                for (i in from as Int until from + (length as Int) step 2) {
                    loudest = max(loudest, abs((data[i].toInt() and 0xff) or (data[i + 1].toInt() shl 8)))
                }
                buffered += length
                bytes += length
                length
            }

            else -> null
        }
    }

    val line = Proxy.newProxyInstance(javaClass.classLoader, arrayOf(SourceDataLine::class.java)) { _, m, args ->
        call(m.name, args)
    } as SourceDataLine
}

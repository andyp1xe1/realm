package realm.desktop.media

import com.sun.net.httpserver.HttpServer
import java.lang.reflect.Proxy
import java.net.InetSocketAddress
import java.util.concurrent.CopyOnWriteArrayList
import javax.sound.sampled.SourceDataLine
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/** A sound card that plays in real time into a list. */
private class Card {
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

class EngineTest {
    private val asked = CopyOnWriteArrayList<Pair<String?, String?>>()
    private val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { x ->
            val range = x.requestHeaders.getFirst("Range")
            val auth = x.requestHeaders.getFirst("Authorization")
            asked += range to auth
            val all = EngineTest::class.java.getResourceAsStream("/media${x.requestURI.path}")!!.readBytes()
            val from = range?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
            if (auth == null) {
                val body = """{"error":"link expired"}""".toByteArray()
                x.sendResponseHeaders(403, body.size.toLong())
                x.responseBody.use { it.write(body) }
            } else {
                x.sendResponseHeaders(if (range == null) 200 else 206, all.size.toLong() - from)
                runCatching { x.responseBody.use { it.write(all, from, all.size - from) } }
            }
        }
        start()
    }
    private val card = Card()
    private var engine: Engine? = null

    private fun play(name: String, auth: String? = "Bearer t") =
        Engine({ RemoteBytes("http://127.0.0.1:${server.address.port}/$name") { auth } }, { card.line }).also { engine = it }

    @AfterTest
    fun close() {
        engine?.close()
        server.stop(0)
    }

    private fun until(what: String, done: () -> Boolean) {
        val end = System.nanoTime() + 10_000_000_000
        while (!done()) {
            check(System.nanoTime() < end) { "never $what" }
            Thread.sleep(5)
        }
    }

    @Test
    fun aVoiceNoteStreamsToItsEndWithTheOwnersHeader() {
        val e = play("voice.m4a")
        until("ended") { e.ended }
        assertEquals(null, e.problem)
        assertEquals(2.0, assertNotNull(e.facts?.seconds), 0.1)
        assertEquals(2.0, card.bytes / (Resampler.RATE * 4.0), 0.1)
        assertTrue(card.loudest > 1000, "it's silent: ${card.loudest}")
        assertTrue(asked.all { it.second == "Bearer t" })
    }

    @Test
    fun seekingWhilePausedStaysPausedThenGoesOnFromThere() {
        val e = play("voice.m4a")
        until("opened") { e.facts != null }
        e.pause(true)
        e.seek(1.5)
        until("landed") { !e.waiting && abs(e.position - 1.5) < 0.01 }
        val before = card.bytes
        Thread.sleep(150)
        assertEquals(before, card.bytes)
        assertEquals(1.5, e.position, 0.01)
        e.pause(false)
        until("ended") { e.ended }
        assertEquals(0.5, (card.bytes - before) / (Resampler.RATE * 4.0), 0.1)
    }

    @Test
    fun aFilmShowsItsPicturesInTimeAndTheWayUpItWasHeld() {
        val e = play("turned.mp4")
        val at = mutableListOf<Double>()
        var worst = 0.0
        until("ended") {
            e.takeStill()?.let {
                at += it.at
                worst = max(worst, abs(e.position - it.at))
                assertEquals(16 / 9f, it.ratio, 0.01f)
                it.image.close()
            }
            e.ended
        }
        assertEquals(1, min(e.facts!!.quarterTurns, 4 - e.facts!!.quarterTurns))
        assertTrue(at.size > 40, "only ${at.size} of 50 pictures")
        assertEquals(at.sorted(), at)
        assertTrue(worst < 0.15, "a picture was $worst s off")
    }

    @Test
    fun aSeekWhilePausedShowsThePictureThere() {
        val e = play("turned.mp4")
        until("opened") { e.facts != null }
        e.pause(true)
        e.seek(1.0)
        var last: Still? = null
        until("shown") { e.takeStill()?.also { last = it } != null && abs(last!!.at - 1.0) < 0.05 }
    }

    @Test
    fun aRefusalIsGivenInTheServersWords() {
        val e = play("voice.m4a", auth = null)
        until("refused") { e.problem != null }
        assertEquals("link expired", e.problem)
    }
}

package realm.desktop.media

import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.runBlocking
import realm.FileType
import realm.Source
import realm.desktop.decodeImage
import realm.jvm.DiskCache
import java.io.IOException
import java.net.InetSocketAddress
import java.nio.file.Files
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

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
    fun whatWasPlayedOnceIsReadFromDiskTheNextTime() {
        val store = DiskCache(Files.createTempDirectory("kept").toFile(), 10_000_000)
        val url = "http://127.0.0.1:${server.address.port}/voice.m4a"
        fun all() = KeptBytes(url, store) { RemoteBytes(url) { "Bearer t" } }.use { b ->
            val buf = ByteArray(b.size.toInt())
            var at = 0
            val part = ByteArray(5000)
            while (at < buf.size) at += b.read(at.toLong(), part, part.size).also { part.copyInto(buf, at, 0, it) }
            assertEquals(-1, b.read(b.size, part, 1))
            buf
        }
        val first = all()
        val requests = asked.size
        assertTrue(requests > 0)
        assertContentEquals(EngineTest::class.java.getResourceAsStream("/media/voice.m4a")!!.readBytes(), first)
        assertContentEquals(first, all())
        assertEquals(requests, asked.size)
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

    private fun look(name: String, type: FileType, auth: String? = "Bearer t") = runBlocking {
        val natives = Files.createTempDirectory("natives").toFile()
        lookInside(Source.There("http://127.0.0.1:${server.address.port}/$name", streams = true) { auth }, type, loudness = true, natives)
            .also { natives.deleteRecursively() }
    }

    @Test
    fun aLookInsideASoundFindsItsLengthAndHowLoudItIs() {
        val found = look("voice.m4a", FileType.Sound)
        assertEquals(2_000.0, assertNotNull(found.millis).toDouble(), 100.0)
        assertTrue(assertNotNull(found.loudness).average() > 0.8, "a steady tone is as loud all along: ${found.loudness}")
        assertEquals(null, found.frame)
    }

    @Test
    fun aLookInsideAFilmFindsAPictureTheWayUpItWasHeld() {
        val found = look("turned.mp4", FileType.Film)
        assertEquals(9 / 16f, assertNotNull(found.ratio), 0.02f)
        val picture = assertNotNull(decodeImage(assertNotNull(found.frame), 640))
        assertTrue(picture.height > picture.width)
    }

    @Test
    fun looksAtOnceDontReadEachOthersFiles() = runBlocking {
        val natives = Files.createTempDirectory("natives").toFile()
        fun source(name: String) = Source.There("http://127.0.0.1:${server.address.port}/$name", streams = true) { "Bearer t" }
        val mixed = (1..300).map { i ->
            async(Dispatchers.IO) {
                val film = i % 2 == 0
                val found =
                    lookInside(source(if (film) "turned.mp4" else "voice.m4a"), if (film) FileType.Film else FileType.Sound, true, natives)
                if (film) found.frame == null else (found.loudness?.average() ?: 0.0) < 0.8
            }
        }.awaitAll().count { it }
        natives.deleteRecursively()
        assertEquals(0, mixed, "of 300 looks")
    }

    @Test
    fun aFileThatCantBeReachedIsNotTakenForAnEmptyOne() {
        assertFailsWith<IOException> { look("voice.m4a", FileType.Sound, auth = null) }
    }
}

package realm

import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaTest {
    private class Tape : Recording {
        var stops = 0
        var cancels = 0
        override fun level() = 1f.also { check(stops + cancels == 0) }
        override suspend fun stop(): LocalFile? = null.also { stops++ }
        override fun cancel() {
            cancels++
        }
    }

    private class Kept(override val name: String, override val mime: String) : LocalFile {
        var finished = 0
        override val size = 3L
        override fun reader() = object : ByteReader {
            override fun read(buf: ByteArray, off: Int, len: Int) = -1
            override fun close() {}
        }
        override fun finished() {
            finished++
        }
    }

    private fun TestScope.model(scope: CoroutineScope = this, platform: Platform = TestPlatform(MapPrefs())) =
        Model(platform, scope, Api("https://realm.jo.dev/api", Bearer { "t" }, "test", MockEngine { awaitCancellation() }))

    @Test
    fun aRecordingEndsOnceAndTellsNothingAfter() = runTest {
        val tape = Tape()
        val m = model(
            platform = object : Platform by TestPlatform(MapPrefs()) {
                override suspend fun startRecording() = tape
            },
        )
        m.voice.start()
        m.voice.start()
        runCurrent()
        val take = assertNotNull(m.voice.take)
        val heard = take.levels.size
        assertTrue(heard > 0)
        m.voice.finish {}
        m.voice.finish {}
        m.voice.cancel()
        runCurrent()
        advanceTimeBy(500)
        assertEquals(heard, take.levels.size)
        assertEquals(1 to 0, tape.stops to tape.cancels)
        assertNull(m.voice.take)
        assertEquals("Nothing was recorded", m.message)
    }

    @Test
    fun aRecordingLeftRunningEndsWithItsScope() = runTest {
        val tape = Tape()
        val scope = CoroutineScope(StandardTestDispatcher(testScheduler) + Job())
        val m = model(
            scope,
            object : Platform by TestPlatform(MapPrefs()) {
                override suspend fun startRecording() = tape
            },
        )
        m.voice.start()
        runCurrent()
        scope.cancel()
        runCurrent()
        assertEquals(1, tape.cancels)
    }

    @Test
    fun cancellingAnUploadDropsItsRowAndFile() = runTest {
        val m = model()
        val file = Kept("voice.m4a", "audio/mp4")
        m.sendFiles(listOf(file))
        runCurrent()
        m.dismiss(m.pending.single())
        repeat(200) {
            runCurrent()
            if (file.finished == 0) Thread.sleep(5)
        }
        assertTrue(m.pending.isEmpty())
        assertEquals(1, file.finished)
    }

    @Test
    fun aStagedFileTakenOutStopsPlaying() = runTest {
        val m = model()
        val file = Kept("voice.m4a", "audio/mp4")
        m.stage(listOf(file))
        m.attachments.toggle(Attachment.Waiting(file))
        assertNotNull(m.platform.player.now)
        m.unstage(file)
        assertNull(m.platform.player.now)
        assertEquals(1, file.finished)
    }

    @Test
    fun aTapPlaysPausesAndGoesOnAndAnotherTakesOver() = runTest {
        val m = model()
        val a = Attachment.Posted(Item("a", "audio", name = "a.m4a", created = 1))
        val b = Attachment.Posted(Item("b", "audio", name = "b.m4a", created = 2))
        m.attachments.activate(a)
        assertEquals(true, m.attachments.playback(a)?.playing)
        m.attachments.activate(a)
        assertEquals(false, m.attachments.playback(a)?.playing)
        m.attachments.activate(b)
        assertNull(m.attachments.playback(a))
        assertEquals(true, m.attachments.playback(b)?.playing)
    }

    @Test
    fun aFilesTypeComesFromItsKindAndSize() {
        assertEquals(FileType.Sound, fileTypeOf("audio", 9))
        assertEquals(FileType.Picture, fileTypeOf("image", null))
        assertEquals(FileType.Plain, fileTypeOf("image", Attachments.MAX_PICTURE + 1))
        assertEquals(FileType.Film, fileTypeOf("video", 9))
        assertEquals(FileType.Plain, fileTypeOf("file", 9))
    }

    @Test
    fun aNameADeviceMadeUpIsNoName() {
        listOf(
            "voice_20261223_101500.m4a", "voice-20261223-101500.wav", "IMG_2041.jpg", "Screenshot 2026-12-23 at 10.15.00.png",
            "AUD-20230101-WA0001.mp3",
            "VID_20261222_081200.mp4", "3f2a9c1be04d4d1a.ogg", "Recording (3).m4a", "0001.wav",
        ).forEach { assertNull(givenName(it), it) }
        assertEquals("Kind of Blue", givenName("Kind of Blue.mp3"))
        assertEquals("voice of the beehive", givenName("voice of the beehive.m4a"))
    }

    @Test
    fun aWaveformKeepsItsShapeWhateverItsLengthAndLoudness() {
        val quietThenLoud = List(300) { if (it < 150) 0.1f else 0.4f }
        val wave = assertNotNull(waveform(quietThenLoud))
        assertEquals(wave.size, assertNotNull(waveform(listOf(0.2f, 0.4f))).size)
        assertEquals(1 / 16f, wave.first(), 0.01f)
        assertEquals(1f, wave.last())
        val oneBang = List(400) { if (it in 100..104) 1f else 0.3f }
        assertEquals(1f, assertNotNull(waveform(oneBang)).last(), 0.01f)
        assertTrue(assertNotNull(waveform(List(50) { 0.01f })).all { it == 0f })
        assertNull(waveform(emptyList()))
    }

    private class Shelf(private val looks: () -> Inside, on: Platform = TestPlatform(MapPrefs())) : Platform by on {
        val disk = mutableMapOf<String, ByteArray>()
        var read = 0
        override val insides by lazy { Insides(this) }
        override fun cachedImage(key: String) = disk[key]
        override fun cacheImage(key: String, bytes: ByteArray) {
            disk[key] = bytes
        }
        override suspend fun lookInside(source: Source, type: FileType, loudness: Boolean) = looks().also { read++ }
    }

    private fun TestScope.settle(done: () -> Boolean) = repeat(200) {
        advanceTimeBy(100)
        runCurrent()
        if (done()) return
        Thread.sleep(5)
    }

    @Test
    fun aFileIsLookedIntoOnceThenKnownFromDisk() = runTest {
        val shelf = Shelf({ Inside(61_000, "So What", "Miles", 1.5f, loudness = listOf(0f, 0.5f, 1f)) })
        val sound = Attachment.Posted(Item("s", "audio", name = "a.mp3", size = 9, created = 1))
        repeat(2) {
            val m = model(platform = shelf)
            launch { m.attachments.look(sound) }
            settle { shelf.insides["s"] != null }
        }
        assertEquals(1, shelf.read)
        settle { "s-inside" in shelf.disk }

        val later = Insides(shelf)
        assertEquals(1.5f, later.ratio("s"))
        launch { later.look("s", read = null) }
        settle { later["s"] != null }
        val kept = assertNotNull(later["s"])
        assertEquals(
            listOf<Any?>(61_000L, "So What", "Miles", listOf(0f, 0.5f, 1f)),
            listOf(kept.millis, kept.title, kept.artist, kept.loudness),
        )
        assertEquals(1, shelf.read)
    }

    @Test
    fun aLinkWithLimitedUsesIsNeverLookedThrough() = runTest {
        val shelf = Shelf({ Inside(1_000) })
        val api = Api("https://realm.jo.dev/s/x", null, "test", MockEngine { awaitCancellation() })
        val m = Model(shelf, this, api, loadImages = false)
        launch { m.attachments.look(Attachment.Posted(Item("s", "video", name = "a.mp4", size = 9, created = 1))) }
        advanceTimeBy(2_000)
        Thread.sleep(50)
        runCurrent()
        assertEquals(0, shelf.read)
    }

    @Test
    fun aDownloadStoppedHalfwayOpensNothingAndCanStartAgain() = runTest {
        var opened = 0
        var arrived = 0f
        val m = model(
            platform = object : Platform by TestPlatform(MapPrefs()) {
                override suspend fun open(url: String, auth: String?, name: String, mime: String?, progress: (Float) -> Unit) {
                    for (i in 1..10) {
                        delay(100)
                        progress(i / 10f)
                        arrived = i / 10f
                    }
                    opened++
                }
            },
        )
        val pdf = Attachment.Posted(Item("p", "file", name = "a.pdf", size = 9, created = 1))
        m.attachments.activate(pdf)
        advanceTimeBy(450)
        assertEquals(0.4f, m.attachments.opening(pdf))
        m.attachments.cancelOpening(pdf)
        assertNull(m.attachments.opening(pdf))
        m.attachments.activate(pdf)
        advanceTimeBy(250)
        assertEquals(0.2f, arrived)
        advanceTimeBy(2_000)
        assertEquals(1, opened)
        assertNull(m.attachments.opening(pdf))
    }

    @Test
    fun aFilmGoesOnInTheViewerFromWhereTheFeedHadGotTo() = runTest {
        val m = model()
        val film = Attachment.Posted(Item("f", "video", name = "a.mp4", created = 1))
        val preview = m.platform.preview
        m.attachments.autoplay(film)
        assertNotNull(preview.now).run {
            duration = 60_000
            position = 12_000
        }
        m.attachments.activate(film)
        assertNull(preview.now)
        m.attachments.watch(film)
        assertEquals(12_000, m.platform.player.now?.position)
        m.platform.player.now!!.position = 20_000
        m.platform.player.now!!.duration = 60_000
        m.attachments.stopWatching(film)
        m.attachments.autoplay(film)
        assertEquals(20_000, preview.now?.position)
    }

    @Test
    fun timesReadLikeAClock() = assertEquals(
        listOf("0:07", "12:34", "1:02:03"),
        listOf(7_900L, 754_000L, 3_723_000L).map(::clockTime),
    )
}

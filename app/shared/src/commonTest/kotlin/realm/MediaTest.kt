package realm

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import realm.ui.Zoom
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
        assertEquals(1f, take.level())
        m.voice.finish {}
        m.voice.finish {}
        m.voice.cancel()
        runCurrent()
        assertEquals(0f, take.level())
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
    fun aFilesTypeComesFromItsKindNameAndSize() {
        assertEquals(FileType.VoiceNote, fileTypeOf("audio", "voice_20261223_101500.m4a", 9))
        assertEquals(FileType.VoiceNote, fileTypeOf("audio", "voice-20261223-101500.wav", 9))
        assertEquals(FileType.Sound, fileTypeOf("audio", "voice of the beehive.m4a", 9))
        assertEquals(FileType.Picture, fileTypeOf("image", "a.png", null))
        assertEquals(FileType.Plain, fileTypeOf("image", "a.tiff", Attachments.MAX_PICTURE + 1))
        assertEquals(FileType.Film, fileTypeOf("video", "a.mp4", 9))
        assertEquals(FileType.Plain, fileTypeOf("file", "a.pdf", 9))
    }

    @Test
    fun timesReadLikeAClock() = assertEquals(
        listOf("0:07", "12:34", "1:02:03"),
        listOf(7_900L, 754_000L, 3_723_000L).map(::clockTime),
    )

    @Test
    fun zoomingKeepsThePointUnderTheFingersAndThePictureInItsBox() {
        val z = Zoom().apply {
            box = Size(400f, 800f)
            fitted = Size(400f, 300f)
        }
        z.by(4f, Offset(300f, 400f))
        assertEquals(4f, z.scale)
        assertEquals(Offset(-300f, 0f), z.offset)
        z.by(1f, Offset(0f, 0f), pan = Offset(-9_000f, 9_000f))
        assertEquals(Offset(-600f, 200f), z.offset)
        z.by(0.01f, Offset(10f, 10f))
        assertEquals(1f to 0f, z.scale to z.offset.getDistance())
    }
}

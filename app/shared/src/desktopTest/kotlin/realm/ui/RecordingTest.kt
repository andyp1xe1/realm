package realm.ui

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import realm.Api
import realm.Bearer
import realm.LocalFile
import realm.MapPrefs
import realm.Model
import realm.Platform
import realm.Recording
import realm.TestPlatform
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executor
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals

class RecordingTest {
    /** Like a MediaRecorder: stopping holds up the thread, and asking anything of it afterwards is an error. */
    private class StrictRecording : Recording {
        @Volatile var ends = 0

        @Volatile var asked = 0
        val misuse = mutableListOf<String>()

        override fun level(): Float {
            asked++
            if (ends > 0) misuse += "level after the end"
            return 0.5f
        }

        private fun end(how: String) {
            if (ends++ > 0) misuse += "$how after the end"
            Thread.sleep(200)
        }

        override suspend fun stop(): LocalFile? = null.also { end("stop") }

        override fun cancel() = end("cancel")
    }

    private val made = mutableListOf<StrictRecording>()
    private val platform = object : Platform by TestPlatform(MapPrefs()) {
        override suspend fun startRecording() = StrictRecording().also { made += it }
    }

    /** The thread that draws, which the app's coroutines share with it. */
    private val drawing = ConcurrentLinkedQueue<Runnable>()
    private val scope = CoroutineScope(Executor(drawing::add).asCoroutineDispatcher() + Job())
    private val model = Model(platform, scope, Api("http://realm.test/api", Bearer { "t" }, "test", MockEngine { respond("") }))
    private val scene = ImageComposeScene(400, 300) { RealmTheme { Composer(model) } }

    @AfterTest
    fun close() {
        scene.close()
        scope.cancel()
    }

    private var ms = 0L

    private fun frames(n: Int) = repeat(n) {
        while (true) (drawing.poll() ?: break).run()
        scene.render(ms * 1_000_000)
        ms += 16
        Thread.sleep(16)
    }

    private fun tap(x: Float, y: Float) {
        scene.sendPointerEvent(PointerEventType.Press, Offset(x, y))
        scene.sendPointerEvent(PointerEventType.Release, Offset(x, y))
    }

    private fun record(): StrictRecording {
        frames(5)
        tap(MIC, FIELD_Y)
        frames(20)
        return made.single().also { check(it.asked > 2) { "it isn't recording" } }
    }

    @Test
    fun sendingNeverAsksAnEndedRecordingForItsLevel() {
        val rec = record()
        tap(SEND, PANEL_Y)
        frames(30)
        assertEquals(1, rec.ends)
        assertEquals(emptyList(), rec.misuse)
    }

    @Test
    fun tappingSendTwiceEndsItOnce() {
        val rec = record()
        tap(SEND, PANEL_Y)
        tap(SEND, PANEL_Y)
        frames(30)
        assertEquals(1, rec.ends)
        assertEquals(emptyList(), rec.misuse)
    }

    @Test
    fun cancellingNeverAsksAnEndedRecordingForItsLevel() {
        val rec = record()
        tap(CANCEL, PANEL_Y)
        frames(30)
        assertEquals(1, rec.ends)
        assertEquals(emptyList(), rec.misuse)
    }

    private companion object {
        const val MIC = 364f
        const val SEND = 364f
        const val CANCEL = 36f

        const val FIELD_Y = 34f

        /** The panel's buttons, under its 76 dp waveform. */
        const val PANEL_Y = FIELD_Y + 76f
    }
}

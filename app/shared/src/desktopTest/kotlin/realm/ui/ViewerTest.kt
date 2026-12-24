package realm.ui

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.pointer.PointerEventType
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import realm.Api
import realm.Attachment
import realm.Bearer
import realm.Item
import realm.MapPrefs
import realm.Model
import realm.TestPlatform
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class ViewerTest {
    private val scope = CoroutineScope(Dispatchers.Unconfined + Job())
    private val platform = TestPlatform(MapPrefs())
    private val model = Model(platform, scope, Api("http://realm.test/api", Bearer { "t" }, "test", MockEngine { respond("{}") })).apply {
        startEmpty()
        items.addAll(
            listOf(
                Item("sound", "audio", name = "song.mp3", size = 9, created = 2),
                Item("film", "video", name = "trip.mp4", size = 9, created = 1),
            ),
        )
    }
    private val scene = ImageComposeScene(400, 600) { RealmTheme { Feed(model) } }
    private var ms = 0L

    private fun frames(n: Int = 30) = repeat(n) {
        scene.render(ms * 1_000_000)
        ms += 16
        Thread.sleep(2)
    }

    @OptIn(InternalComposeUiApi::class)
    private fun press(key: Key) {
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyDown))
        scene.sendKeyEvent(KeyEvent(key, KeyEventType.KeyUp))
        frames()
    }

    private fun tap(at: Offset) {
        scene.sendPointerEvent(PointerEventType.Press, at)
        scene.sendPointerEvent(PointerEventType.Release, at)
        frames()
    }

    @AfterTest
    fun close() {
        scene.close()
        scope.cancel()
    }

    @Test
    fun aFilmsPictureIsShownWhereItPlaysInTheFeedAndTheViewer() {
        repeat(40) { if (platform.preview.now?.ratio == null) frames(20) }
        assertNotNull(assertNotNull(platform.preview.now, "nothing plays in the feed").ratio, "no picture in the feed")
        model.attachments.activate(Attachment.Posted(model.items[1]))
        frames()
        assertNotNull(assertNotNull(platform.player.now).ratio, "no picture in the viewer")
    }

    @Test
    fun aFilmPlaysOverTheFeedAnswersTheKeyboardAndStopsWithEscape() {
        frames()
        model.attachments.activate(Attachment.Posted(model.items[1]))
        frames()
        val playing = assertNotNull(platform.player.now)
        assertEquals(true, playing.playing)
        press(Key.Spacebar)
        assertEquals(false, playing.playing)
        playing.duration = 60_000
        press(Key.DirectionRight)
        assertEquals(5_000, playing.position)
        press(Key.Escape)
        assertNull(model.attachments.viewing)
        assertNull(platform.player.now)
    }

    @Test
    fun aSoundPlaysInItsBubbleAndItsLineSeeks() {
        frames()
        tap(Offset(46f, 533f))
        val playing = assertNotNull(platform.player.now)
        assertEquals("song.mp3", playing.track.name)
        assertNull(model.attachments.viewing)
        playing.duration = 100_000
        frames()
        tap(Offset(160f, 547f))
        assertEquals(true, playing.playing)
        assertEquals(true, playing.position in 20_000..80_000, "it's at ${playing.position}")
    }
}

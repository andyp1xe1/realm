package realm.desktop

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import realm.Api
import realm.Bearer
import realm.Item
import realm.Model
import realm.ui.Feed
import realm.ui.RealmTheme
import java.io.File
import java.net.UnknownHostException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@OptIn(ExperimentalComposeUiApi::class)
class OffscreenTest {
    @Test
    fun aLinkTappedOffscreenIsWrittenDownAndNotOpened() {
        val url = "https://example.invalid/a-link"
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val m = Model(FakePlatform(), scope, Api("http://127.0.0.1:9/api", Bearer { "t" }, "desktop"))
        m.startEmpty()
        m.items += Item("l", "link", url, created = 1)
        val desk = Desk()
        val scene = offscreen(400, 200, Density(1f), desk) { RealmTheme { Feed(m) } }
        for (f in 0..30) scene.render(f * 16_000_000L)
        for (y in 0 until 200 step 6) {
            if (desk.did.isNotEmpty()) break
            scene.sendPointerEvent(PointerEventType.Press, Offset(60f, y.toFloat()))
            scene.sendPointerEvent(PointerEventType.Release, Offset(60f, y.toFloat()))
        }
        scene.close()
        assertEquals(listOf("opened $url"), desk.did)
    }

    @Test
    fun aClientWithNoEngineOfItsOwnReachesOnlyThisMachine() {
        val e = assertFailsWith<UnknownHostException> { runBlocking { HttpClient().use { it.get("https://1.1.1.1/") } } }
        assertEquals("1.1.1.1 isn't this machine, and tests stay on it", e.message)
    }

    @Test
    fun everyOffscreenSceneIsMadeHere() {
        val makers = File("src/test/kotlin").walk().filter { it.extension == "kt" && "ImageComposeScene" + "(" in it.readText() }
        assertEquals(listOf("Offscreen.kt"), makers.map { it.name }.toList())
    }
}

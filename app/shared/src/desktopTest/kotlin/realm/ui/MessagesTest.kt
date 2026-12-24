package realm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MessagesTest {
    private var message by mutableStateOf<String?>(null)
    private val host = SnackbarHostState()
    private var ms = 0L

    private fun showing(scene: ImageComposeScene): String? {
        repeat(20) {
            scene.render(ms * 1_000_000)
            ms += 16
        }
        return host.currentSnackbarData?.visuals?.message
    }

    @Test
    fun aMessageStaysUpAfterItsTakenAndTheSameOneCanComeAgain() {
        val scene = ImageComposeScene(200, 100) { Messages(host, { message }) { message = null } }
        assertNull(showing(scene))

        message = "Copied"
        assertEquals("Copied", showing(scene))
        assertNull(message)

        message = "You're offline"
        assertEquals("You're offline", showing(scene))

        host.currentSnackbarData?.dismiss()
        assertNull(showing(scene))
        message = "You're offline"
        assertEquals("You're offline", showing(scene))
        scene.close()
    }

    @Test
    fun whatsUnderAMessageCanStillBeTapped() {
        var taps = 0
        val scene = ImageComposeScene(200, 100) {
            Box(Modifier.fillMaxSize().clickable { taps++ })
            Toast("You're offline")
        }
        scene.render(0)
        val at = Offset(80f, 25f)
        scene.sendPointerEvent(PointerEventType.Press, at)
        scene.sendPointerEvent(PointerEventType.Release, at)
        scene.render(16_000_000)
        assertEquals(1, taps)
        scene.close()
    }
}

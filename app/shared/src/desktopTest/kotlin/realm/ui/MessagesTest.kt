package realm.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.ImageComposeScene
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
}

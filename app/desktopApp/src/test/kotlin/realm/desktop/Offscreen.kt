// Every scene the tests and the lab draw offscreen. What the app would open or copy in one is written down by its
// [Desk] and goes no further: links don't reach a browser, nor copies the clipboard.
package realm.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.Clipboard
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.Dispatchers
import java.awt.GraphicsEnvironment
import kotlin.coroutines.CoroutineContext

/** Stands in for the desktop in an offscreen scene, keeping what was asked of it in [did]. */
internal open class Desk :
    UriHandler,
    Clipboard {
    val did = mutableListOf<String>()
    private var clip: ClipEntry? = null

    override fun openUri(uri: String) {
        did += "opened $uri"
    }

    override suspend fun getClipEntry() = clip

    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
        did += "copied"
        clip = clipEntry
    }
}

/** An offscreen scene of [content] on [desk], in a JVM without a screen, where AWT opens no window, browser or clipboard either. */
@OptIn(ExperimentalComposeUiApi::class)
internal fun offscreen(
    width: Int,
    height: Int,
    density: Density,
    desk: Desk = Desk(),
    context: CoroutineContext = Dispatchers.Unconfined,
    content: @Composable () -> Unit,
): ImageComposeScene {
    System.setProperty("java.awt.headless", "true")
    check(GraphicsEnvironment.isHeadless()) { "this JVM has reached the screen already, so an offscreen scene could too" }
    return ImageComposeScene(width, height, density, coroutineContext = context) {
        CompositionLocalProvider(LocalUriHandler provides desk, LocalClipboard provides desk, content = content)
    }
}

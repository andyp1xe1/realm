// Stand-ins for the device, for tests of what the app holds and shows.
package realm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import io.ktor.http.Url
import kotlinx.coroutines.flow.emptyFlow

/** Prefs, or the cache, kept in a map. */
internal class MapPrefs(vararg entries: Pair<String, String>) : Prefs {
    val map = mutableMapOf(*entries)
    override fun get(key: String) = map[key]
    override fun set(key: String, value: String?) {
        if (value == null) map.remove(key) else map[key] = value
    }
}

/** A player that plays nothing, but says it does. As on Android, a film's shape comes only once its picture is shown. */
internal class SilentPlayer : Player {
    override var now by mutableStateOf<Playback?>(null)
        private set

    override fun play(track: Track, at: Long) {
        now = Playback(track).apply { position = at }
    }

    override fun resume() {
        now?.playing = true
    }

    override fun pause() {
        now?.playing = false
    }

    override fun seek(ms: Long) {
        now?.position = ms
    }

    override fun stop() {
        now = null
    }

    @Composable
    override fun Picture(modifier: Modifier) {
        val playback = now
        LaunchedEffect(playback) { playback?.ratio = 9f / 16 }
    }
}

/** A device with nothing to pick, record or show, whose browser consents to every login: [prefs] and [cache] are all it keeps. */
internal class TestPlatform(override val prefs: Prefs, override val cache: Prefs = MapPrefs(), override val updater: Updater? = null) :
    Platform {
    override val name = "test"
    override val incoming = emptyFlow<Incoming>()
    override val isForeground = false
    override val canTakePhoto = false
    override suspend fun pickFiles() = emptyList<LocalFile>()
    override suspend fun takePhoto(): LocalFile? = null
    override suspend fun startRecording(): Recording? = null
    override fun clipboardFiles() = emptyList<LocalFile>()
    override fun copyText(text: String) {}
    override suspend fun save(url: String, auth: String?, name: String) = ""
    override suspend fun open(url: String, auth: String?, name: String, mime: String?, progress: (Float) -> Unit) {}
    override suspend fun open(file: LocalFile) {}
    override val player: Player = SilentPlayer()
    override val preview: Player = SilentPlayer()
    override val autoplays = true

    override val insides by lazy { Insides(this) }
    override suspend fun lookInside(source: Source, type: FileType, loudness: Boolean) = Inside()

    @Composable
    override fun FullScreen(wide: Boolean) = Unit
    override fun decodeImage(bytes: ByteArray, maxSize: Int): ImageBitmap? = null
    override fun cachedImage(key: String): ByteArray? = null
    override fun cacheImage(key: String, bytes: ByteArray) {}
    override fun formatTime(epochMs: Long) = ""
    override fun formatDay(epochMs: Long) = ""
    override suspend fun authorize(url: String, port: Int, path: String) = mapOf("code" to "c1", "state" to Url(url).parameters["state"]!!)
}

// Fake platform pieces and the screenshot helper for Preview.kt.
package realm.desktop

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.flow.emptyFlow
import org.jetbrains.skia.EncodedImageFormat
import realm.ByteReader
import realm.FileType
import realm.Home
import realm.Insides
import realm.LocalFile
import realm.Model
import realm.Platform
import realm.Player
import realm.Prefs
import realm.Recording
import realm.Source
import realm.Updater
import realm.desktop.media.Card
import realm.desktop.media.lookInside
import realm.jvm.Dates
import realm.ui.Grid
import realm.ui.Main
import realm.ui.RealmTheme
import realm.ui.TopBar
import java.io.File
import kotlin.math.abs
import kotlin.math.sin

/** Prefs, or the cache, kept in [map]: by a [FakePlatform], or handed to the next run's. */
internal class MapPrefs(val map: MutableMap<String, String> = mutableMapOf()) : Prefs {
    override fun get(key: String) = map[key]
    override fun set(key: String, value: String?) {
        if (value == null) map.remove(key) else map[key] = value
    }
}

/** A platform with [prefs] to start from, and [cached], the cache a run before kept, as [kept] and [stored] give them. */
internal open class FakePlatform(
    vararg prefs: Pair<String, String>,
    cached: Map<String, String> = emptyMap(),
    override val updater: Updater? = null,
    override val name: String = "desktop",
) : Platform {
    override val prefs = MapPrefs(mutableMapOf(*prefs))
    override val cache = MapPrefs(cached.toMutableMap())

    /** What's kept in prefs, to start the next run from. */
    fun kept(): List<Pair<String, String>> = prefs.map.toList()

    /** What's kept in the cache, for the next run. */
    fun stored(): Map<String, String> = cache.map.toMap()
    override val incoming = emptyFlow<realm.Incoming>()
    override val isForeground = false
    override val canTakePhoto = true
    override suspend fun pickFiles() = emptyList<LocalFile>()
    override suspend fun takePhoto(): LocalFile? = null
    override suspend fun startRecording(): Recording? = FakeRecording()
    override fun clipboardFiles() = emptyList<LocalFile>()
    override fun copyText(text: String) {}
    override suspend fun save(url: String, auth: String?, name: String) = ""
    override suspend fun open(url: String, auth: String?, name: String, mime: String?, progress: (Float) -> Unit) {}
    override suspend fun open(file: LocalFile) {}
    override val player: Player by lazy { DesktopPlayer(File(scratch, "ffmpeg"), File(scratch, "fetched"), Ui, { Card().line }) }
    override val preview: Player by lazy { DesktopPlayer(File(scratch, "ffmpeg"), File(scratch, "fetched"), Ui, { null }, loops = true) }
    override var autoplays by mutableStateOf(false)

    override val insides by lazy { Insides(this) }
    override suspend fun lookInside(source: Source, type: FileType, loudness: Boolean) =
        lookInside(source, type, loudness, File(scratch, "ffmpeg"))

    @Composable
    override fun FullScreen(wide: Boolean) = Unit

    /** Consents at once, as if the user had clicked through Cloudflare's screen. */
    override suspend fun authorize(url: String, port: Int, path: String) =
        mapOf("code" to "preview", "state" to io.ktor.http.Url(url).parameters["state"].orEmpty())
    override fun decodeImage(bytes: ByteArray, maxSize: Int): ImageBitmap? = realm.desktop.decodeImage(bytes, maxSize)
    override fun cachedImage(key: String): ByteArray? = null
    override fun cacheImage(key: String, bytes: ByteArray) {}
    override fun formatTime(epochMs: Long) = Dates.time(epochMs)
    override fun formatDay(epochMs: Long) = Dates.day(epochMs)
}

internal class FakeFile(override val name: String, override val size: Long, override val mime: String?) : LocalFile {
    override fun reader(): ByteReader = error("preview")
}

internal class FakeRecording(private val recorded: LocalFile? = null) : Recording {
    private val t0 = System.nanoTime()
    override fun level(): Float {
        val t = (System.nanoTime() - t0) / 1e9
        // Speech-ish: syllable bursts with pauses.
        return (abs(sin(t * 7)) * (0.35 + 0.65 * abs(sin(t * 1.3))) * (0.8 + 0.2 * Math.random())).toFloat()
    }
    override suspend fun stop(): LocalFile? = recorded
    override fun cancel() {}
}

internal lateinit var out: File

/** Where players unpack and keep what they need: beside the pictures, when there are any. */
private val scratch get() = if (::out.isInitialized) out else File(System.getProperty("java.io.tmpdir"), "realm-fakes")

internal fun shot(name: String, wDp: Int, hDp: Int, dark: Boolean = true, realtimeMs: Long = 0, content: @Composable () -> Unit) {
    val scene = offscreen(wDp * 2, hDp * 2, Density(2f)) {
        RealmTheme(dark) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { content() } }
    }
    for (f in 0..30) scene.renderOnUi(f * 16_000_000L)
    // Some content (the recording waveform) samples on a real-time clock; let it run.
    val t0 = System.nanoTime()
    while (System.nanoTime() - t0 < realtimeMs * 1_000_000) {
        Ui.pause(16)
        scene.renderOnUi(System.nanoTime() - t0 + 600_000_000L)
    }
    val png = scene.renderOnUi(600_000_000L).encodeToData(EncodedImageFormat.PNG)!!.bytes
    File(out, "$name.png").writeBytes(png)
    scene.close()
    println("${out.path}/$name.png")
}

/** A feed as the app shows it, under the top bar. */
@Composable
internal fun FeedPage(m: Model, title: String, tabs: Int) = Column {
    TopBar(title, m, tabs, onTabs = {}, onSettings = {})
    Main(m, title)
}

/** The overview as the app shows it, under the top bar. */
@Composable
internal fun GridPage(home: Home) = Column {
    TopBar(null, null, home.spaces.size, onTabs = {}, onSettings = {})
    Grid(home)
}

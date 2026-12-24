package realm.desktop

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.awt.ComposeWindow
import androidx.compose.ui.window.WindowPlacement
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.withContext
import realm.FileType
import realm.Incoming
import realm.Insides
import realm.LocalFile
import realm.Platform
import realm.Recording
import realm.Source
import realm.Updater
import realm.desktop.media.lookInside
import realm.jvm.Dates
import realm.jvm.DiskCache
import realm.jvm.FileStore
import realm.jvm.JFile
import realm.jvm.awaitRedirect
import realm.jvm.download
import realm.jvm.fileNameOf
import realm.jvm.openedFile
import realm.jvm.uniqueFile
import java.awt.Desktop
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.StringSelection
import java.awt.datatransfer.Transferable
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.net.URI
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import javax.imageio.ImageIO
import javax.sound.sampled.AudioFileFormat
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioInputStream
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.TargetDataLine
import javax.swing.JFileChooser
import kotlin.concurrent.thread
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

class DesktopPlatform : Platform {
    override val name = "desktop"
    override val canTakePhoto = false
    override val isForeground = true
    override val updater: Updater? = DesktopUpdater.find()
    var window: Frame? = null
        set(value) {
            field = value
            value?.addWindowStateListener { autoplays = it.newState and Frame.ICONIFIED == 0 }
        }

    override val prefs = SettingsFile(File(configHome(), "app.json"))

    private val incomingChannel = Channel<Incoming>(Channel.UNLIMITED)
    override val incoming: Flow<Incoming> = incomingChannel.receiveAsFlow()

    /** Called from the window's AWT drop target. */
    fun drop(t: Transferable): Boolean {
        filesFrom(t).takeIf { it.isNotEmpty() }?.let { return incomingChannel.trySend(Incoming.Files(it)).isSuccess }
        if (t.isDataFlavorSupported(DataFlavor.stringFlavor)) {
            val s = t.getTransferData(DataFlavor.stringFlavor) as String
            if (s.isNotBlank()) return incomingChannel.trySend(Incoming.Text(s)).isSuccess
        }
        return false
    }

    private fun filesFrom(t: Transferable): List<LocalFile> = runCatching {
        when {
            t.isDataFlavorSupported(DataFlavor.javaFileListFlavor) ->
                (t.getTransferData(DataFlavor.javaFileListFlavor) as List<*>).filterIsInstance<File>().filter {
                    it.isFile
                }.map { JFile(it) }

            t.isDataFlavorSupported(DataFlavor.imageFlavor) -> {
                val img = t.getTransferData(DataFlavor.imageFlavor) as java.awt.Image
                val buf = BufferedImage(img.getWidth(null), img.getHeight(null), BufferedImage.TYPE_INT_ARGB)
                buf.createGraphics().apply {
                    drawImage(img, 0, 0, null)
                    dispose()
                }
                val f = File(tmp(), "pasted-${stamp()}.png")
                ImageIO.write(buf, "png", f)
                listOf(JFile(f, "image/png"))
            }

            else -> emptyList()
        }
    }.getOrDefault(emptyList())

    override suspend fun pickFiles(): List<LocalFile> = withContext(Dispatchers.Main) {
        val files = if ("linux" !in System.getProperty("os.name").lowercase()) {
            FileDialog(window, "Add to realm", FileDialog.LOAD).apply {
                isMultipleMode = true
                isVisible = true
            }.files.orEmpty().toList()
        } else {
            val chooser = JFileChooser().apply {
                isMultiSelectionEnabled = true
                dialogTitle = "Add to realm"
            }
            if (chooser.showOpenDialog(window) == JFileChooser.APPROVE_OPTION) chooser.selectedFiles.toList() else emptyList()
        }
        files.filter { it.isFile }.map { JFile(it) }
    }

    override suspend fun takePhoto(): LocalFile? = null

    override suspend fun startRecording(): Recording? = withContext(Dispatchers.IO) {
        runCatching { DesktopRecording(File(tmp(), "voice-${stamp()}.wav")) }.getOrNull()
    }

    override fun clipboardFiles(): List<LocalFile> =
        runCatching { filesFrom(Toolkit.getDefaultToolkit().systemClipboard.getContents(null)) }.getOrDefault(emptyList())

    override fun copyText(text: String) {
        val s = StringSelection(text)
        Toolkit.getDefaultToolkit().systemClipboard.setContents(s, s)
    }

    override suspend fun save(url: String, auth: String?, name: String): String = withContext(Dispatchers.IO) {
        val home = File(System.getProperty("user.home"))
        val dir = File(home, "Downloads").takeIf { it.isDirectory } ?: home
        val dest = uniqueFile(dir, fileNameOf(name))
        download(url, auth, dest)
        "Saved to ${dest.path.replaceFirst(home.path, "~")}"
    }

    override suspend fun authorize(url: String, port: Int, path: String): Map<String, String> {
        val back = awaitRedirect(port, path) {
            val canBrowse = Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)
            if (!canBrowse || runCatching { Desktop.getDesktop().browse(URI(url)) }.isFailure) ProcessBuilder("xdg-open", url).start()
        }
        withContext(Dispatchers.Main) { window?.toFront() }
        return back
    }

    override suspend fun open(url: String, auth: String?, name: String, mime: String?, progress: (Float) -> Unit) =
        withContext(Dispatchers.IO) {
            val file = openedFile(File(tmp(), OPENED), url, name)
            if (!file.exists()) download(url, auth, file, progress)
            show(file)
        }

    override suspend fun open(file: LocalFile) = withContext(Dispatchers.IO) {
        show((file as? JFile)?.file ?: throw IOException("Can't open ${file.name}"))
    }

    private fun show(file: File) {
        val canOpen = Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.OPEN)
        if (!canOpen || runCatching { Desktop.getDesktop().open(file) }.isFailure) ProcessBuilder("xdg-open", file.path).start()
    }

    private val natives = File(cacheHome(), "ffmpeg")
    override val player = DesktopPlayer(natives, fetched = File(tmp(), OPENED))
    override val preview = DesktopPlayer(natives, fetched = File(tmp(), OPENED), line = { null }, loops = true)
    override var autoplays by mutableStateOf(true)
        private set
    override val insides = Insides(this)
    override suspend fun lookInside(source: Source, type: FileType, loudness: Boolean) = lookInside(source, type, loudness, natives)

    @Composable
    override fun FullScreen(wide: Boolean) {
        val window = window as? ComposeWindow ?: return
        DisposableEffect(window) {
            val before = window.placement
            window.placement = WindowPlacement.Fullscreen
            onDispose { window.placement = before }
        }
    }

    private val imageCache = DiskCache(File(cacheHome(), "images"), 300L * 1024 * 1024)
    override val cache = FileStore(File(cacheHome(), "data"))
    override fun cachedImage(key: String) = imageCache.get(key)
    override fun cacheImage(key: String, bytes: ByteArray) = imageCache.put(key, bytes)

    private fun cacheHome(): File {
        val home = System.getProperty("user.home")
        val os = System.getProperty("os.name").lowercase()
        return when {
            "mac" in os -> File(home, "Library/Caches/realm")
            "win" in os -> File(System.getenv("LOCALAPPDATA") ?: home, "realm/cache")
            else -> File(System.getenv("XDG_CACHE_HOME")?.takeIf { it.isNotBlank() } ?: "$home/.cache", "realm")
        }
    }

    override fun decodeImage(bytes: ByteArray, maxSize: Int) = realm.desktop.decodeImage(bytes, maxSize)

    override fun formatTime(epochMs: Long) = Dates.time(epochMs)
    override fun formatDay(epochMs: Long) = Dates.day(epochMs)

    private fun tmp() = File(System.getProperty("java.io.tmpdir"), "realm").apply { mkdirs() }
    private fun stamp() = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
}

/** The temp folder for files downloaded to be opened or played. */
private const val OPENED = "open"

/** Where the desktop app keeps its settings on [osName], given the user's [home] and environment. */
internal fun configHome(
    osName: String = System.getProperty("os.name"),
    env: (String) -> String? = System::getenv,
    home: String = System.getProperty("user.home"),
): File {
    val os = osName.lowercase()
    return when {
        "mac" in os -> File(home, "Library/Application Support/realm")
        "win" in os -> File(env("APPDATA") ?: home, "realm")
        else -> File(env("XDG_CONFIG_HOME")?.takeIf { it.startsWith("/") } ?: "$home/.config", "realm")
    }
}

private class DesktopRecording(private val file: File) : Recording {
    private val format = AudioFormat(16_000f, 16, 1, true, false)
    private val line: TargetDataLine = AudioSystem.getTargetDataLine(format).apply {
        open(format)
        start()
    }
    private val out = ByteArrayOutputStream()

    @Volatile private var running = true

    @Volatile private var peak = 0f

    private val reader = thread(isDaemon = true, name = "realm-mic") {
        val buf = ByteArray(3200)
        while (running) {
            val n = line.read(buf, 0, buf.size)
            if (n <= 0) continue
            synchronized(out) { out.write(buf, 0, n) }
            var p = 0
            for (i in 0 until n - 1 step 2) p = max(p, abs((buf[i].toInt() and 0xff) or (buf[i + 1].toInt() shl 8)))
            peak = max(peak, p / 32768f)
        }
    }

    override fun level(): Float = sqrt(peak).also { peak = 0f }

    private fun halt() {
        running = false
        line.stop()
        line.close()
        reader.join(500)
    }

    override suspend fun stop(): LocalFile? = withContext(Dispatchers.IO) {
        halt()
        val bytes = synchronized(out) { out.toByteArray() }
        if (bytes.isEmpty()) return@withContext null
        AudioSystem.write(AudioInputStream(ByteArrayInputStream(bytes), format, bytes.size / 2L), AudioFileFormat.Type.WAVE, file)
        JFile(file, "audio/wav")
    }

    override fun cancel() = halt()
}

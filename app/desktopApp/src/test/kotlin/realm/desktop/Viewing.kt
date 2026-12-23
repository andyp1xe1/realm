package realm.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.CoroutineScope
import org.jetbrains.skia.EncodedImageFormat
import realm.Api
import realm.Attachment
import realm.Bearer
import realm.Item
import realm.Model
import realm.Pending
import realm.jvm.JFile
import realm.ui.RealmTheme
import java.awt.Color
import java.awt.GradientPaint
import java.awt.image.BufferedImage
import java.io.File
import java.net.InetSocketAddress
import java.util.concurrent.Executors
import javax.imageio.ImageIO

private fun picture(name: String, w: Int, h: Int, a: Color, b: Color) = File(out, name).apply {
    val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
    img.createGraphics().run {
        paint = GradientPaint(0f, 0f, a, w.toFloat(), h.toFloat(), b)
        fillRect(0, 0, w, h)
        color = Color.WHITE
        for (x in 0 until w step 100) drawLine(x, 0, x, h)
        for (y in 0 until h step 100) drawLine(0, y, w, y)
        dispose()
    }
    ImageIO.write(img, "png", this)
}

/**
 * view-*: every kind of item in the feed, then playing, watching, and looking at each, from a stand-in server that
 * serves [files] by item id, in ranges, and fails for the rest. Really decodes and plays them, on the sound card if there is one.
 */
internal fun viewing(files: Map<String, File> = samples()) {
    val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
        createContext("/") { x ->
            val file = files[x.requestURI.path.removeSuffix("/raw").substringAfterLast('/')]
            if (file == null) {
                x.sendResponseHeaders(if (x.requestURI.path.endsWith("/raw")) 404 else 500, -1)
            } else {
                val from = x.requestHeaders.getFirst("Range")?.removePrefix("bytes=")?.removeSuffix("-")?.toInt()
                val all = file.readBytes()
                x.sendResponseHeaders(if (from == null) 200 else 206, all.size.toLong() - (from ?: 0))
                runCatching { x.responseBody.use { it.write(all, from ?: 0, all.size - (from ?: 0)) } }
            }
            x.close()
        }
        start()
    }
    val m = Model(FakePlatform(), CoroutineScope(Ui), Api("http://127.0.0.1:${server.address.port}/api", Bearer { "t" }, "desktop"))
    m.startEmpty()
    val now = System.currentTimeMillis()
    fun item(id: String, i: Int, kind: String, text: String? = null, name: String? = null, mime: String? = null) =
        Item(id, kind, text, name, mime, files[id]?.length() ?: 2_400_000, null, now - i * 60_000L)
    m.items.addAll(
        listOf(
            item("voice", 1, "audio", name = "voice_20261223_101500.m4a", mime = "audio/mp4"),
            item("film", 2, "video", "the whole trip", "trip.mp4", "video/mp4"),
            item("wide", 3, "image", name = "wide.png", mime = "image/png"),
            item("song", 4, "audio", name = "Kind of Blue.mp3", mime = "audio/mpeg"),
            item("pdf", 4, "file", name = "Q3-report-final-v2.pdf", mime = "application/pdf"),
            item("link", 5, "link", "https://developers.cloudflare.com/r2/"),
            item("note", 6, "note", "buy oat milk, coffee beans\nand call the landlord about the heating"),
            item("tall", 7, "image", name = "tall.png", mime = "image/png"),
        ),
    )
    var w = 0
    lateinit var scene: ImageComposeScene
    var t = 0L
    fun frame() = scene.renderOnUi(t).also { t += 16_000_000L }
    fun run(ms: Int) = repeat(ms / 16) {
        frame()
        Ui.pause(14)
    }
    fun save(name: String) {
        File(out, "view-$name.png").writeBytes(frame().encodeToData(EncodedImageFormat.PNG)!!.bytes)
        println("${out.path}/view-$name.png")
    }
    fun show(width: Int, height: Int) {
        w = width
        t = 0
        scene = offscreen(width * 2, height * 2, Density(2f)) {
            RealmTheme { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { FeedPage(m, "Main", 3) } }
        }
        run(1200)
    }
    fun until(what: String, done: () -> Boolean) {
        repeat(600) {
            if (done()) return
            run(16)
        }
        error("view: never $what")
    }
    val files2 = m.attachments
    val player = m.platform.player
    val (voice, film, wide) = m.items.take(3).map(Attachment::Posted)

    val sending = listOf(
        Pending(1, null, JFile(files.getValue("tall")), "on its way").apply { progress = 0.6f },
        Pending(2, null, FakeFile("voice_20261223_101700.m4a", 180_000, "audio/mp4"), null).apply { progress = 0.3f },
        Pending(3, null, FakeFile("trip.mp4", 734_000_000, "video/mp4"), null).apply { error = "link used up" },
    )
    m.pending.addAll(sending)
    show(400, 980)
    save("sending")
    m.pending.clear()
    run(600)
    save("feed")
    files2.activate(voice)
    until("played the voice note") { (player.now?.position ?: 0) > 700 }
    save("voice-playing")
    val before = player.now!!.position
    player.seek(player.now!!.duration!! / 4 * 3)
    run(300)
    check(player.now!!.position > before) { "view: seeking didn't move" }
    until("ended the voice note") { player.now?.playing == false }

    files2.activate(film)
    until("showed the film") { (player.now?.position ?: 0) > 800 && player.now?.ratio != null }
    check(player.now?.track?.name == "trip.mp4") { "view: the voice note still has the player" }
    save("film")
    files2.viewing = null
    run(400)
    check(player.now == null) { "view: the film plays on after it's closed" }

    files2.activate(wide)
    for (n in listOf(1, 6, 12)) {
        repeat(5) { frame() }
        save("picture-in-$n")
    }
    run(600)
    save("picture")
    scene.sendPointerEvent(PointerEventType.Scroll, Offset(w * 1.5f, 700f), scrollDelta = Offset(0f, -8f))
    run(100)
    save("picture-zoomed")
    files2.viewing = null
    run(300)
    m.stage(listOf(JFile(files.getValue("wide")), JFile(files.getValue("voice")), FakeFile("notes.pdf", 80_000, "application/pdf")))
    run(500)
    save("staged")
    files2.activate(Attachment.Waiting(m.staged[1]))
    until("played the staged voice note") { (player.now?.position ?: 0) > 300 }
    save("staged-voice")
    files2.viewing = null
    run(300)
    files2.activate(Attachment.Posted(m.items[0].copy(id = "gone")))
    m.items[0] = m.items[0].copy(id = "gone")
    until("refused a file that's gone") { player.now?.error != null }
    run(400)
    save("voice-failed")
    player.stop()
    scene.close()

    show(880, 640)
    files2.activate(wide)
    run(900)
    save("picture-desktop")
    scene.close()
    server.stop(0)
}

private fun samples(): Map<String, File> {
    fun sample(name: String) =
        File(out, name).apply { writeBytes(FakePlatform::class.java.getResourceAsStream("/media/$name")!!.readBytes()) }
    return mapOf(
        "voice" to sample("voice.m4a"),
        "song" to File(out, "voice.m4a"),
        "film" to sample("turned.mp4"),
        "wide" to picture("wide.png", 2400, 1350, Color(40, 60, 160), Color(230, 130, 90)),
        "tall" to picture("tall.png", 900, 1600, Color(30, 110, 90), Color(220, 200, 90)),
    )
}

/** The same with other files, given as id=path: `ViewingKt out film=/x.mp4`. */
fun main(args: Array<String>) {
    out = File(args[0]).apply { mkdirs() }
    viewing(samples() + args.drop(1).associate { it.substringBefore('=') to File(it.substringAfter('=')) })
    kotlin.system.exitProcess(0)
}

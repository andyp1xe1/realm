package realm.desktop

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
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
import realm.ui.FeedPicture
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
        dispose()
    }
    ImageIO.write(img, "png", this)
}

/** Serves [files] by item id, in ranges, and fails for the rest. */
private fun serve(files: Map<String, File>) = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
    executor = Executors.newCachedThreadPool { Thread(it).apply { isDaemon = true } }
    createContext("/") { x ->
        val path = x.requestURI.path
        val file = files[path.removeSuffix("/raw").substringAfterLast('/')]
        when {
            file != null -> {
                val from = x.requestHeaders.getFirst("Range")?.removePrefix("bytes=")?.removeSuffix("-")?.toInt()
                val all = file.readBytes()
                x.sendResponseHeaders(if (from == null) 200 else 206, all.size.toLong() - (from ?: 0))
                runCatching { x.responseBody.use { it.write(all, from ?: 0, all.size - (from ?: 0)) } }
            }

            path.endsWith("/links") -> """{"links":[]}""".toByteArray().let { body ->
                x.responseHeaders.add("content-type", "application/json")
                x.sendResponseHeaders(200, body.size.toLong())
                x.responseBody.use { it.write(body) }
            }

            else -> x.sendResponseHeaders(if (path.endsWith("/raw")) 404 else 500, -1)
        }
        x.close()
    }
    start()
}

/** The feed on a screen of its own, drawn frame by frame. */
private class Shown(private val model: Model, private val width: Int, height: Int, dark: Boolean = true) : AutoCloseable {
    private var t = 0L
    val scene: ImageComposeScene = offscreen(width * 2, height * 2, Density(2f)) {
        RealmTheme(dark) { Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { FeedPage(model, "Main", 3) } }
    }

    private fun frame() = scene.renderOnUi(t).also { t += 16_000_000L }

    fun run(ms: Int) = repeat(ms / 16) {
        frame().close()
        Ui.pause(14)
    }

    fun save(name: String) {
        File(out, "view-$name.png").writeBytes(frame().encodeToData(EncodedImageFormat.PNG)!!.bytes)
        println("${out.path}/view-$name.png")
    }

    fun until(what: String, done: () -> Boolean) {
        repeat(900) {
            if (done()) return
            run(16)
        }
        save("STUCK")
        error("view: never $what")
    }

    fun point(x: Int, y: Int, type: PointerEventType = PointerEventType.Move, right: Boolean = false) = scene.sendPointerEvent(
        type,
        Offset(x * 2f, y * 2f),
        timeMillis = t / 1_000_000,
        buttons = PointerButtons(type == PointerEventType.Press && !right, type == PointerEventType.Press && right),
        button = if (type == PointerEventType.Move) {
            null
        } else if (right) {
            PointerButton.Secondary
        } else {
            PointerButton.Primary
        },
    )

    /** Draws a finger down from [from] to [to], and lifts it after [last]. */
    fun pull(from: Int, to: Int, last: () -> Unit) {
        fun touch(type: PointerEventType, y: Int) = scene.sendPointerEvent(
            type,
            Offset(400f, y * 2f),
            timeMillis = t / 1_000_000,
            type = PointerType.Touch,
            buttons = PointerButtons(type != PointerEventType.Release),
        )
        touch(PointerEventType.Press, from)
        for (y in from..to step 10) {
            touch(PointerEventType.Move, y)
            run(16)
        }
        last()
        touch(PointerEventType.Release, to)
    }

    override fun close() = scene.close()
}

private fun items(files: Map<String, File>): List<Item> {
    val now = System.currentTimeMillis()
    var i = 0
    fun item(
        id: String,
        kind: String,
        text: String? = null,
        name: String? = null,
        mime: String? = null,
        size: Long = 0,
        src: String? = null,
    ) = Item(id, kind, text, name, mime, files[id]?.length() ?: size.takeIf { it > 0 }, src, now - i++ * 7 * 60_000L)
    return listOf(
        item("voice", "audio", name = "voice_20261223_101500.m4a", mime = "audio/mp4", src = "android"),
        item("song", "audio", name = "07 track.mp3", mime = "audio/mpeg"),
        item("pdf", "file", name = "Q3-report-final-v2.pdf", mime = "application/pdf", size = 2_400_000),
        item("wide", "image", name = "IMG_2041.jpg", mime = "image/jpeg"),
        item("film", "video", "The crossing, about halfway", "ferry.mp4", "video/mp4", src = "android"),
        item("ok", "note", "ok"),
        item("short", "audio", name = "voice_20261223_101700.m4a", mime = "audio/mp4", src = "android"),
        item("note", "note", "Buy oat milk and coffee beans, and call the landlord about the heating before Friday"),
        item("link", "link", "https://developers.cloudflare.com/r2/"),
        item("zip", "file", "All of them, full size", "holiday-photos.zip", "application/zip", 734_000_000),
        item(
            "tall",
            "image",
            "First morning. The light came in over the hills for about ten minutes and then it was gone.",
            "portrait.jpg",
            "image/jpeg",
        ),
        item("code", "file", name = "deploy.kt", mime = "text/plain", size = 4_100, src = "cli"),
        item("walk", "video", name = "VID_20261222_081200.mp4", mime = "video/mp4", src = "android"),
        item(
            "long",
            "note",
            "Things to sort before we go:\n\n1. Tickets are at https://example.com/tickets/8841 and need printing\n" +
                "2. Ask Sam about the spare key\n3. The boiler makes that noise again, so someone has to be in on Tuesday\n\n" +
                "Everything else can wait until we are back.",
        ),
        item("sheet", "file", name = "budget 2027.xlsx", mime = "application/vnd.ms-excel", size = 48_000),
    )
}

/**
 * view-*: every kind of item in the feed as on a phone and on a desktop, dark and light, then sending, playing, watching and
 * looking at them. Really looks inside, decodes and plays [files], without the speakers.
 */
internal fun viewing(files: Map<String, File> = samples()) {
    val server = serve(files)
    fun model(name: String) = Model(
        FakePlatform(name = name),
        CoroutineScope(Ui),
        Api("http://127.0.0.1:${server.address.port}/api", Bearer { "t" }, name),
    ).apply {
        startEmpty()
        items.addAll(items(files))
    }
    phone(model("android"), files)
    desktop(model("desktop"))
    server.stop(0)
}

private fun phone(m: Model, files: Map<String, File>) {
    val attachments = m.attachments
    val player = m.platform.player
    val insides = m.platform.insides
    fun a(id: String) = Attachment.Posted(m.items.first { it.id == id })
    val sounds = listOf("voice", "song", "short", "film", "walk")

    Shown(m, 400, 3400).use { s ->
        s.until("looked inside everything") { sounds.all { insides[it] != null } && listOf("wide", "tall").all { m.image(it) != null } }
        s.run(600)
        s.save("feed")
    }
    Shown(m, 400, 3400, dark = false).use { s ->
        s.run(900)
        s.save("feed-light")
    }
    Shown(m, 400, 820).use { s ->
        s.run(600)
        attachments.activate(a("voice"))
        s.until("played the voice note") { (player.now?.position ?: 0) > 700 }
        s.save("voice-playing")
        player.stop()
        s.point(200, 620, PointerEventType.Press, right = true)
        s.point(200, 620, PointerEventType.Release, right = true)
        s.run(500)
        s.save("menu")
        s.point(20, 100, PointerEventType.Press)
        s.point(20, 100, PointerEventType.Release)
        s.run(400)
        s.save("menu-closed")

        attachments.activate(a("film"))
        s.until("watched the film") { (player.now?.position ?: 0) > 800 && player.now?.ratio != null }
        s.save("film")
        attachments.viewing = null
        s.run(400)
        check(player.now == null) { "view: the film plays on after it's closed" }
        attachments.activate(a("tall"))
        s.run(900)
        s.save("picture")
        s.pull(400, 560) { s.save("picture-pulled") }
        s.until("closed by pulling") { attachments.viewing == null }

        m.stage(listOf("wide", "voice", "film").map { JFile(files.getValue(it)) } + FakeFile("notes.pdf", 80_000, "application/pdf"))
        s.run(1500)
        s.save("staged")
        attachments.activate(Attachment.Waiting(m.staged[1]))
        s.until("played the staged voice note") { (player.now?.position ?: 0) > 300 }
        s.run(300)
        s.save("staged-voice")
        attachments.viewing = null
        m.staged.clear()
        s.run(300)
    }
    Shown(m, 400, 1000).use { s ->
        val device = m.platform as FakePlatform
        device.autoplays = true
        s.until("previewed the film") { m.platform.preview.now?.let { it.position > 1_500 && it.ratio != null } == true }
        s.save("autoplay")
        device.autoplays = false
        s.run(300)
        check(m.platform.preview.now == null) { "view: the preview plays on" }
    }
    fun pending(key: Int, file: File?, name: String, mime: String, caption: String? = null) =
        Pending(key, null, file?.let { JFile(it, mime, name) } ?: FakeFile(name, 48_000_000, mime), caption)
    m.pending.addAll(
        listOf(
            pending(1, files.getValue("wide"), "a.jpg", "image/jpeg").apply { progress = 0.6f },
            pending(2, files.getValue("film"), "b.mp4", "video/mp4", "On its way").apply { error = "This link's space is used up" },
            pending(3, files.getValue("voice"), "voice_20261223_101900.m4a", "audio/mp4").apply { progress = 0.3f },
            pending(4, null, "archive.zip", "application/zip").apply { progress = 0.42f },
            pending(5, files.getValue("short"), "voice_20261223_101950.m4a", "audio/mp4").apply { error = "Can't reach the server" },
            Pending(6, "A note that got nowhere", null, null).apply { error = "Can't reach the server" },
            Pending(7, "And one on its way", null, null),
        ),
    )
    Shown(m, 400, 1000).use { s ->
        s.until("looked inside what's being sent") { m.pending.filter { it.key in setOf(2, 3, 5) }.all { insides[it.file!!] != null } }
        s.run(500)
        s.save("sending")
    }
    m.pending.clear()
    m.items[0] = m.items[0].copy(id = "gone")
    Shown(m, 400, 400).use { s ->
        s.run(500)
        attachments.activate(a("gone"))
        s.until("refused a file that's gone") { player.now?.error != null }
        s.run(400)
        s.save("voice-failed")
        player.stop()
    }
    shot("view-tile", 400, 1100) { FeedPicture(m.items.drop(1).take(6), m.platform, { m.image(it.id) }) }
}

private fun desktop(m: Model) {
    Shown(m, 880, 1500).use { s ->
        s.run(2500)
        s.save("desktop")
        s.point(150, 1150)
        s.run(400)
        s.save("desktop-hover")
    }
    Shown(m, 880, 640).use { s ->
        s.run(400)
        m.attachments.activate(Attachment.Posted(m.items.first { it.id == "wide" }))
        s.run(900)
        s.save("desktop-picture")
        s.scene.sendPointerEvent(PointerEventType.Scroll, Offset(900f, 700f), scrollDelta = Offset(0f, -6f))
        s.run(300)
        s.save("desktop-picture-zoomed")
    }
}

private fun samples(): Map<String, File> {
    fun sample(name: String) =
        File(out, name).apply { writeBytes(FakePlatform::class.java.getResourceAsStream("/media/$name")!!.readBytes()) }
    val voice = sample("voice.m4a")
    val film = sample("turned.mp4")
    return mapOf(
        "voice" to voice,
        "song" to voice,
        "short" to voice,
        "film" to film,
        "walk" to film,
        "wide" to picture("wide.png", 2400, 1350, Color(40, 60, 160), Color(230, 130, 90)),
        "tall" to picture("tall.png", 900, 1600, Color(30, 110, 90), Color(220, 200, 90)),
    )
}

/** The same with other files, given as id=path: `ViewingKt out film=/x.mp4`. */
fun main(args: Array<String>) {
    out = File(args[0]).apply { mkdirs() }
    Thread.setDefaultUncaughtExceptionHandler { _, e ->
        e.printStackTrace()
        kotlin.system.exitProcess(1)
    }
    viewing(samples() + args.drop(1).associate { it.substringBefore('=') to File(it.substringAfter('=')) })
    kotlin.system.exitProcess(0)
}

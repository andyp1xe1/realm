// The desktop's player: FFmpeg decodes, Java Sound plays the sound, and Skia draws the picture.
package realm.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.Image
import org.jetbrains.skia.Rect
import org.jetbrains.skia.SamplingMode
import realm.ApiException
import realm.LocalFile
import realm.Playback
import realm.Player
import realm.Source
import realm.Track
import realm.desktop.media.Bytes
import realm.desktop.media.DiskBytes
import realm.desktop.media.Engine
import realm.desktop.media.RemoteBytes
import realm.desktop.media.Still
import realm.desktop.media.speakers
import realm.jvm.JFile
import realm.jvm.download
import realm.jvm.openedFile
import java.io.File
import java.io.IOException
import kotlin.coroutines.CoroutineContext

/**
 * Unpacks FFmpeg into [natives] the first time it plays, and keeps files it has to fetch whole in [fetched]. When
 * [muted], it plays without the speakers.
 */
class DesktopPlayer(
    private val natives: File,
    private val fetched: File,
    ui: CoroutineContext = Dispatchers.Main,
    private val muted: Boolean = false,
) : Player {
    private class Shown(val still: Still, val quarterTurns: Int)

    private val scope = CoroutineScope(ui + SupervisorJob())
    private var engine: Engine? = null
    private var follow: Job? = null
    private var shown by mutableStateOf<Shown?>(null)
    private val outgoing = ArrayDeque<Image>()

    override var now by mutableStateOf<Playback?>(null)
        private set

    override fun play(track: Track) {
        stop()
        unpackInto(natives)
        val playback = Playback(track)
        val playing = Engine({ bytes(track) }, if (muted) ({ null }) else ::speakers)
        engine = playing
        now = playback
        follow = scope.launch {
            while (true) {
                publish(playing, playback)
                delay(if (playing.facts?.film == true) FRAME_MILLIS else SOUND_MILLIS)
            }
        }
    }

    private fun publish(engine: Engine, to: Playback) {
        val facts = engine.facts
        val length = facts?.seconds?.let { (it * 1000).toLong() }
        to.duration = length
        to.position = (engine.position * 1000).toLong().let { if (length != null) it.coerceAtMost(length) else it }
        to.waiting = engine.waiting
        engine.takeStill()?.let { still ->
            val turns = facts?.quarterTurns ?: 0
            shown?.let { outgoing.addLast(it.still.image) }
            while (outgoing.size > KEPT) outgoing.removeFirst().close()
            shown = Shown(still, turns)
            to.ratio = if (turns % 2 == 0) still.ratio else 1 / still.ratio
        }
        engine.problem?.let {
            to.error = it
            to.playing = false
            to.waiting = false
        }
        if (engine.ended && to.playing) {
            engine.pause(true)
            to.playing = false
            to.position = length ?: to.position
        }
    }

    override fun resume() {
        val engine = engine ?: return
        if (engine.ended) engine.seek(0.0)
        engine.pause(false)
        now?.playing = true
    }

    override fun pause() {
        engine?.pause(true)
        now?.playing = false
    }

    override fun seek(ms: Long) {
        engine?.seek(ms / 1000.0)
        now?.position = ms
    }

    override fun stop() {
        follow?.cancel()
        engine?.close()
        engine?.takeStill()?.image?.close()
        engine = null
        now = null
        shown?.let { outgoing.addLast(it.still.image) }
        shown = null
    }

    private fun bytes(track: Track): Bytes = when (val source = track.source) {
        is Source.Here -> DiskBytes(fileOf(source.file))

        is Source.There -> if (source.streams) {
            RemoteBytes(source.url) { authFor(source) }
        } else {
            val file = openedFile(fetched, source.url, track.name)
            if (!file.exists()) download(source.url, authFor(source), file)
            DiskBytes(file)
        }
    }

    private fun authFor(source: Source.There): String? = try {
        runBlocking { source.auth() }
    } catch (e: ApiException) {
        throw IOException(e.message, e)
    }

    private fun fileOf(file: LocalFile): File = (file as? JFile)?.file ?: throw IOException("Can't read ${file.name}")

    @Composable
    override fun Picture(modifier: Modifier) {
        Canvas(modifier) {
            val s = shown ?: return@Canvas
            val image = s.still.image
            val upright = s.quarterTurns % 2 == 0
            val w = if (upright) size.width else size.height
            val h = if (upright) size.height else size.width
            drawIntoCanvas {
                val canvas = it.nativeCanvas
                val count = canvas.save()
                canvas.translate(size.width / 2, size.height / 2)
                canvas.rotate(90f * s.quarterTurns)
                val from = Rect.makeWH(image.width.toFloat(), image.height.toFloat())
                canvas.drawImageRect(image, from, Rect.makeXYWH(-w / 2, -h / 2, w, h), SamplingMode.LINEAR, null, true)
                canvas.restoreToCount(count)
            }
        }
    }

    private companion object {
        const val FRAME_MILLIS = 8L
        const val SOUND_MILLIS = 50L

        /** Pictures no longer shown that a frame being drawn may still use. */
        const val KEPT = 3

        /** Tells FFmpeg's loader where to go, and to leave freeing memory to the engine. */
        fun unpackInto(dir: File) {
            val set = mapOf("cachedir" to dir.path, "cachedir.nosubdir" to "true", "maxPhysicalBytes" to "0", "nopointergc" to "true")
            set.forEach { (key, value) -> System.setProperty("org.bytedeco.javacpp.$key", value) }
        }
    }
}

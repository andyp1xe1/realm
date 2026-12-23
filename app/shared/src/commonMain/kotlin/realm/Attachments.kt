// The files in a feed, sent or still waiting to be: looking at them, playing, opening and saving them.
package realm

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Attachment {
    val name: String
    val mime: String?
    val size: Long?

    /** As the server sorts files: "image", "audio", "video" or "file". */
    val kind: String

    class Posted(val item: Item) : Attachment {
        override val name get() = item.fileName
        override val mime get() = item.mime
        override val size get() = item.size
        override val kind get() = item.kind
    }

    /** One on this device, staged in the composer or on its way up. */
    class Waiting(val file: LocalFile) : Attachment {
        override val name get() = file.name
        override val mime get() = file.mime
        override val size get() = file.size.takeIf { it >= 0 }
        override val kind get() = file.mime?.substringBefore('/')?.takeIf { it in setOf("image", "audio", "video") } ?: "file"
    }

    val type: FileType get() = fileTypeOf(kind, size)
}

/** A picture to look at, or the [problem] in words for the user. */
class Picture(val image: ImageBitmap?, val problem: String? = null)

/** Unless it [streams], as through a link with limited uses, a file is fetched whole and only when asked for. */
class Attachments(
    private val platform: Platform,
    private val scope: CoroutineScope,
    private val api: Api,
    val streams: Boolean,
    private val say: (String) -> Unit,
) {
    /** What's shown over the whole app. */
    var viewing by mutableStateOf<Attachment?>(null)

    /** What there is to say while [viewing], which covers where the app says things. */
    var notice by mutableStateOf<String?>(null)

    private val opening = mutableStateMapOf<Any, Float>()

    private fun tell(text: String) {
        if (viewing != null) notice = text else say(text)
    }

    private fun key(a: Attachment): Any = when (a) {
        is Attachment.Posted -> api.cacheKey(a.item.id)
        is Attachment.Waiting -> a.file
    }

    private fun insideKey(a: Attachment): Any = when (a) {
        is Attachment.Posted -> a.item.id
        is Attachment.Waiting -> a.file
    }

    /** What's inside [a], once [look] has found out. */
    fun inside(a: Attachment): Inside? = platform.insides[insideKey(a)]

    /** A film's picture, once [look] has found it. */
    fun frame(a: Attachment): ImageBitmap? = platform.insides.frame(insideKey(a))

    /** The width over the height of a picture or film, as soon as it's known. */
    fun ratio(a: Attachment): Float? = platform.insides.ratio(insideKey(a))

    /** Finds out what's inside a sound or a film near the screen. Reading one takes a request, so never where uses are limited. */
    suspend fun look(a: Attachment) {
        if (a.type != FileType.Sound && a.type != FileType.Film) return
        val source = when (a) {
            is Attachment.Posted -> Source.There(api.rawUrl(a.item.id), streams, api::auth).takeIf { streams }
            is Attachment.Waiting -> Source.Here(a.file)
        }
        val whole = source is Source.Here || (a.size ?: Long.MAX_VALUE) <= MAX_LISTEN
        fun reading(loudness: Boolean): (suspend () -> Inside)? = source?.let { { platform.lookInside(it, a.type, loudness) } }
        val glance = reading(loudness = false).takeIf { whole && a.type == FileType.Sound && (a.size ?: 0) > LONG_LISTEN }
        platform.insides.look(insideKey(a), glance, reading(loudness = whole))
    }

    /** How far the download before opening [a] has got, 0 to 1; null when it isn't being opened. */
    fun opening(a: Attachment): Float? = opening[key(a)]

    /** What the player is doing with [a], if it has it. */
    fun playback(a: Attachment): Playback? = platform.player.now?.takeIf { it.track.key == key(a) }

    /** What [Platform.preview] is doing with [a]; there's a picture of it once its ratio is known. */
    fun preview(a: Attachment): Playback? = platform.preview.now?.takeIf { it.track.key == key(a) && it.error == null }

    /** How far films were watched, in milliseconds, for the feed and the viewer to go on from. */
    private val places = mutableMapOf<Any, Long>()

    /** Previews [a] in the feed from where it was left, or with null, nothing. */
    fun autoplay(a: Attachment?) {
        val now = platform.preview.now
        if (a != null && now?.track?.key == key(a)) return
        if (now != null) leave(platform.preview)
        if (a != null) platform.preview.play(track(a), places[key(a)] ?: 0)
    }

    /** Watches [a] with sound from where it was left. */
    fun watch(a: Attachment) {
        if (playback(a) == null) platform.player.play(track(a), places[key(a)] ?: 0)
    }

    fun stopWatching(a: Attachment) {
        if (playback(a) != null) leave(platform.player)
    }

    private fun leave(player: Player) {
        player.now?.let { places[it.track.key] = if (it.fraction > 0.97f) 0 else it.position }
        player.stop()
    }

    /** What a tap does: shows it, plays it in place, or opens it elsewhere. */
    fun activate(a: Attachment) {
        if (a.type == FileType.Film) autoplay(null)
        when (a.type.tap) {
            Tap.View -> viewing = a
            Tap.Play -> if (a is Attachment.Posted) toggle(a) else viewing = a
            Tap.Open -> open(a)
        }
    }

    fun toggle(a: Attachment) = platform.player.toggle(track(a))

    private fun track(a: Attachment) = Track(
        key(a),
        a.name,
        when (a) {
            is Attachment.Posted -> Source.There(api.rawUrl(a.item.id), streams, api::auth)
            is Attachment.Waiting -> Source.Here(a.file)
        },
    )

    private val jobs = mutableMapOf<Any, Job>()

    /** Opens [a] in another app, downloading it first if it's on the server. */
    fun open(a: Attachment) {
        val key = key(a)
        if (key in opening) return
        opening[key] = 0f
        val opened = scope.launch(start = CoroutineStart.LAZY) {
            val job = coroutineContext.job
            try {
                when (a) {
                    is Attachment.Posted -> platform.open(api.rawUrl(a.item.id), api.auth(), a.name, a.mime) { f ->
                        job.ensureActive()
                        val pct = (f * 100).toInt() / 100f
                        if (opening[key].let { it != null && it != pct }) opening[key] = pct
                    }

                    is Attachment.Waiting -> platform.open(a.file)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tell(e.message ?: "Can't open ${a.name}")
            } finally {
                if (jobs[key] === job) {
                    jobs -= key
                    opening -= key
                }
            }
        }
        jobs[key] = opened
        opened.start()
    }

    /** Stops the download before opening [a]. */
    fun cancelOpening(a: Attachment) {
        val key = key(a)
        jobs.remove(key)?.cancel()
        opening -= key
    }

    fun save(item: Item) {
        scope.launch {
            try {
                tell(platform.save(api.rawUrl(item.id, download = true), api.auth(), item.fileName))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tell(e.message ?: "Can't save ${item.fileName}")
            }
        }
    }

    /** [a]'s picture, large enough to zoom into. */
    suspend fun picture(a: Attachment): Picture = try {
        val bytes = when (a) {
            is Attachment.Posted -> imageBytes(platform, api, a.item.id)
            is Attachment.Waiting -> withContext(Dispatchers.IO) { a.file.reader().use { it.readAll(MAX_PICTURE.toInt()) } }
        }
        val image = bytes?.let { withContext(Dispatchers.Default) { platform.decodeImage(it, SIZE) } }
        Picture(image, "Can't show this picture".takeIf { image == null })
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Picture(null, e.message ?: "Can't show this picture")
    }

    /** Lets go of [file], which won't be sent, or has been. */
    internal fun finished(file: LocalFile) {
        if (platform.player.now?.track?.key == file) platform.player.stop()
        file.finished()
    }

    companion object {
        /** The largest picture file shown in the app, as it's held in memory whole. */
        const val MAX_PICTURE = 60L * 1024 * 1024

        /** A sound larger than this takes a while to hear out, so its length is found first. */
        private const val LONG_LISTEN = 1024L * 1024

        /** The largest sound on the server read whole to draw how loud it is, a few minutes of music. */
        const val MAX_LISTEN = 8L * 1024 * 1024

        /** About how many pixels a picture's longer side keeps in the viewer. */
        private const val SIZE = 2048
    }
}

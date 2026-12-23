// The files in a feed, sent or still waiting to be: looking at them, playing, opening and saving them.
package realm

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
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

    val type: FileType get() = fileTypeOf(kind, name, size)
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

    /** How far the download before opening [a] has got, 0 to 1; null when it isn't being opened. */
    fun opening(a: Attachment): Float? = opening[key(a)]

    /** What the player is doing with [a], if it has it. */
    fun playback(a: Attachment): Playback? = platform.player.now?.takeIf { it.track.key == key(a) }

    /** What a tap does: shows it, plays it in place, or opens it elsewhere. */
    fun activate(a: Attachment) {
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

    /** Opens [a] in another app, downloading it first if it's on the server. */
    fun open(a: Attachment) {
        val key = key(a)
        if (key in opening) return
        opening[key] = 0f
        scope.launch {
            try {
                when (a) {
                    is Attachment.Posted -> platform.open(api.rawUrl(a.item.id), api.auth(), a.name, a.mime) { f ->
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
                opening.remove(key)
            }
        }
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
        Picture(image, "Can't show this picture here".takeIf { image == null })
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Picture(null, e.message ?: "Can't show this picture here")
    }

    /** Lets go of [file], which won't be sent, or has been. */
    internal fun finished(file: LocalFile) {
        if (platform.player.now?.track?.key == file) platform.player.stop()
        file.finished()
    }

    companion object {
        /** The largest picture file shown in the app, as it's held in memory whole. */
        const val MAX_PICTURE = 60L * 1024 * 1024

        /** About how many pixels a picture's longer side keeps in the viewer. */
        private const val SIZE = 2048
    }
}

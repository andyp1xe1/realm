// Playing sound and film: what the device's player is given, and what the screens see of it.
package realm

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

/** Where a track's bytes are. */
sealed interface Source {
    /** On this device, waiting to be sent. */
    class Here(val file: LocalFile) : Source

    /**
     * On the server, asked for with [auth] as the Authorization header, which may differ from one request to the next.
     * Unless it [streams], every request counts, so it's fetched whole, once.
     */
    class There(val url: String, val streams: Boolean, val auth: suspend () -> String?) : Source
}

/** Something to play; [key] tells it from the others. */
class Track(val key: Any, val name: String, val source: Source)

/** How far the player is with [track], as Compose state. Only a [Player] changes it. */
class Playback(val track: Track) {
    /** Playing, or about to once it isn't [waiting]; false when paused or at the end. */
    var playing by mutableStateOf(true)

    /** Waiting for data. */
    var waiting by mutableStateOf(true)

    /** In milliseconds, as is [duration], which is null until it's known. */
    var position by mutableLongStateOf(0L)
    var duration by mutableStateOf<Long?>(null)

    /** The picture's width over its height, null when there's none, or not yet. */
    var ratio by mutableStateOf<Float?>(null)

    /** Why it can't be played, in words for the user. */
    var error by mutableStateOf<String?>(null)

    val fraction: Float get() = duration?.takeIf { it > 0 }?.let { (position.toFloat() / it).coerceIn(0f, 1f) } ?: 0f
}

/** Plays one thing at a time. Call it on the UI thread. */
interface Player {
    /** What it plays or is paused on, as Compose state; null when it's stopped. */
    val now: Playback?

    /** Plays [track] from [at] milliseconds in, in place of whatever was playing. */
    fun play(track: Track, at: Long = 0)

    /** Goes on from where it was paused, or from the start once it has ended. */
    fun resume()
    fun pause()
    fun seek(ms: Long)

    /** Stops and lets go of the track. */
    fun stop()

    /**
     * The film's picture, filling [modifier]'s size, with nothing drawn until there is one. Show it as soon as a film
     * plays: some devices decode nothing, not even [Playback.ratio], until they have somewhere to draw.
     */
    @Composable
    fun Picture(modifier: Modifier)
}

/** Plays [track], or pauses or resumes it if it's the one playing; one that failed is tried again. */
fun Player.toggle(track: Track) {
    val now = now
    when {
        now == null || now.track.key != track.key || now.error != null -> play(track)
        now.playing -> pause()
        else -> resume()
    }
}

/** [ms] as 0:07, 12:34 or 1:02:03. */
fun clockTime(ms: Long): String {
    val s = ms / 1000
    val minutes = s / 60 % 60
    val seconds = (s % 60).toString().padStart(2, '0')
    return if (s < 3600) "$minutes:$seconds" else "${s / 3600}:${minutes.toString().padStart(2, '0')}:$seconds"
}

// A film, or a sound waiting to be sent, playing over the whole window.
package realm.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Audiotrack
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import realm.Attachment
import realm.FileType
import realm.Model
import realm.Playback
import realm.Player
import realm.clockTime

private const val BARS_MILLIS = 3_000L

/** Plays [a] from when it opens until it closes. [full] is whether it has the whole screen. */
@Composable
internal fun FilmViewer(a: Attachment, model: Model, full: Boolean, onFull: (Boolean) -> Unit, onClose: () -> Unit) {
    val files = model.attachments
    val player = model.platform.player
    val film = a.type == FileType.Film
    DisposableEffect(Unit) {
        if (files.playback(a) == null) files.toggle(a)
        onDispose { if (files.playback(a) != null) player.stop() }
    }
    val playback = files.playback(a)
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    var bars by remember { mutableStateOf(true) }
    var touches by remember { mutableIntStateOf(0) }
    val playing = playback?.playing == true && !playback.waiting
    LaunchedEffect(bars, playing, touches) {
        if (!film || !playing) return@LaunchedEffect
        delay(BARS_MILLIS)
        bars = false
    }

    fun toggle() {
        files.toggle(a)
        bars = true
    }

    val ratio = playback?.ratio
    if (full) model.platform.FullScreen(wide = (ratio ?: 1f) > 1f)

    Box(
        Modifier.fillMaxSize().focusRequester(focus).focusable()
            .onKeyEvent { e ->
                val act: () -> Unit = when (e.key) {
                    Key.Spacebar -> ::toggle
                    Key.DirectionLeft -> ({ player.skip(-SKIP_MILLIS) })
                    Key.DirectionRight -> ({ player.skip(SKIP_MILLIS) })
                    Key.F -> ({ if (film) onFull(!full) })
                    else -> return@onKeyEvent false
                }
                if (e.type == KeyEventType.KeyDown) {
                    act()
                    touches++
                }
                true
            }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        touches++
                        if (e.type == PointerEventType.Move && e.changes.none { it.pressed }) bars = true
                    }
                }
            }
            .pointerInput(Unit) { detectTapGestures { bars = !bars || !film } },
        contentAlignment = Alignment.Center,
    ) {
        if (film) {
            val alpha by animateFloatAsState(if (ratio != null) 1f else 0f, tween(ARRIVE_MILLIS))
            player.Picture(Modifier.aspectRatio(ratio ?: 1f).graphicsLayer { this.alpha = alpha })
        } else {
            Icon(Icons.Outlined.Audiotrack, null, Modifier.size(96.dp), tint = Color.White.copy(alpha = 0.4f))
        }
        val error = playback?.error
        if (error != null) {
            Refusal(error, a, model)
        } else if (playback?.waiting == true) {
            WaitRing()
        }
        Bars(a, model, bars || !playing, onClose) { Controls(playback, player, full, film, ::toggle, onFull) }
    }
}

@Composable
private fun Controls(playback: Playback?, player: Player, full: Boolean, film: Boolean, onToggle: () -> Unit, onFull: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        val playing = playback?.playing == true
        IconButton(onClick = onToggle) {
            Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play")
        }
        Text(clockTime(playback?.position ?: 0), style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.width(12.dp))
        SeekBar(playback, player, Modifier.weight(1f), height = 48.dp, track = Color.White.copy(alpha = 0.3f))
        Spacer(Modifier.width(12.dp))
        Text(playback?.duration?.let(::clockTime).orEmpty(), style = MaterialTheme.typography.labelMedium)
        if (film) {
            IconButton(onClick = { onFull(!full) }) {
                Icon(
                    if (full) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                    if (full) "Leave full screen" else "Full screen",
                )
            }
        } else {
            Spacer(Modifier.width(12.dp))
        }
    }
}

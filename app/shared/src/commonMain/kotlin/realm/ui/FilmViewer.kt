// A film, or a sound waiting to be sent, playing over the whole window.
package realm.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.layout.ContentScale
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
internal fun FilmViewer(
    a: Attachment,
    model: Model,
    pull: Animatable<Float, *>,
    full: Boolean,
    onFull: (Boolean) -> Unit,
    onClose: () -> Unit,
) {
    val files = model.attachments
    val player = model.platform.player
    val film = a.type == FileType.Film
    DisposableEffect(Unit) {
        files.watch(a)
        onDispose { files.stopWatching(a) }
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

    val scope = rememberCoroutineScope()
    val ratio = playback?.ratio ?: files.ratio(a)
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
            .pointerInput(Unit) { detectTapGestures { bars = !bars || !film } }
            .pullToClose(pull, scope, enabled = { true }, onClose),
        contentAlignment = Alignment.Center,
    ) {
        if (film) {
            Box(Modifier.aspectRatio(ratio ?: (16f / 9))) {
                files.frame(a)?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                if (playback != null && playback.error == null) player.Picture(Modifier.fillMaxSize())
            }
        }
        val error = playback?.error
        val controls = (bars || !playing) && pull.value == 0f
        Bars(a, model, controls, onClose) {
            Controls(playback, player, files.inside(a)?.loudness.takeIf { !film }, full, film, onFull)
        }
        if (error != null) Refusal(error, a, model) else Middle(playback, controls, ::toggle)
    }
}

/** The round button to play or pause, in the middle, and a ring around it while there's nothing to play yet. */
@Composable
private fun Middle(playback: Playback?, shown: Boolean, onToggle: () -> Unit) {
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(ARRIVE_MILLIS))
    if (alpha == 0f) return
    val playing = playback?.playing == true
    IconButton(onToggle, Modifier.size(72.dp).graphicsLayer { this.alpha = alpha }.background(Glass, CircleShape)) {
        Icon(if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow, if (playing) "Pause" else "Play", Modifier.size(40.dp))
        if (playback?.waiting == true) Delayed { CircularProgressIndicator(Modifier.size(66.dp), Color.White, 3.dp) }
    }
}

@Composable
private fun Controls(
    playback: Playback?,
    player: Player,
    loudness: List<Float>?,
    full: Boolean,
    film: Boolean,
    onFull: (Boolean) -> Unit,
) {
    Row(Modifier.padding(start = 12.dp, end = if (film) 0.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(clockTime(playback?.position ?: 0), style = MaterialTheme.typography.labelMedium)
        Spacer(Modifier.width(12.dp))
        SeekBar(playback, player, Modifier.weight(1f), loudness, height = 48.dp, track = Color.White.copy(alpha = 0.35f))
        Spacer(Modifier.width(12.dp))
        Text(playback?.duration?.let(::clockTime).orEmpty(), style = MaterialTheme.typography.labelMedium)
        if (film) {
            IconButton(onClick = { onFull(!full) }) {
                Icon(
                    if (full) Icons.Outlined.FullscreenExit else Icons.Outlined.Fullscreen,
                    if (full) "Leave full screen" else "Full screen",
                )
            }
        }
    }
}

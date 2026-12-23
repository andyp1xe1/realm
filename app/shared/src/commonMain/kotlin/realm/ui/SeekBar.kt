// The bar that shows how far something has played, and moves it on.
package realm.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import realm.Playback
import realm.Player
import realm.clockTime

/** How far the arrow keys move. */
internal const val SKIP_MILLIS = 5_000L

/** Moves what plays by [ms], staying within it. */
internal fun Player.skip(ms: Long) {
    val now = now ?: return
    val length = now.duration ?: return
    seek((now.position + ms).coerceIn(0, length))
}

/**
 * How far [playback] has got; a tap, a drag or the arrow keys move it through [player]. Bare and still without a playback.
 * With [ticks], it's a row of short strokes, as on a voice note, instead of a line.
 */
@Composable
internal fun SeekBar(
    playback: Playback?,
    player: Player?,
    modifier: Modifier = Modifier,
    height: Dp = 24.dp,
    track: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f),
    ticks: Boolean = false,
) {
    val duration = playback?.duration?.takeIf { playback.error == null && player != null }
    val length by rememberUpdatedState(duration)
    var dragged by remember { mutableStateOf<Float?>(null) }
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val fraction = dragged ?: playback?.fraction ?: 0f
    val color = MaterialTheme.colorScheme.primary
    fun seekTo(f: Float) {
        length?.let { player?.seek((it * f).toLong()) }
    }

    val control = if (duration == null) {
        Modifier
    } else {
        Modifier
            .pointerHoverIcon(PointerIcon.Hand)
            .hoverable(source)
            .onKeyEvent { e ->
                val by = when (e.key) {
                    Key.DirectionLeft -> -SKIP_MILLIS
                    Key.DirectionRight -> SKIP_MILLIS
                    else -> return@onKeyEvent false
                }
                if (e.type == KeyEventType.KeyDown) player?.skip(by)
                true
            }
            .focusable(interactionSource = source)
            .semantics {
                contentDescription = "Position"
                stateDescription = "${clockTime(playback.position)} of ${clockTime(duration)}"
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                setProgress {
                    seekTo(it.coerceIn(0f, 1f))
                    true
                }
            }
            .pointerInput(playback) {
                fun at(x: Float) = (x / size.width).coerceIn(0f, 1f)
                awaitEachGesture {
                    val down = awaitFirstDown()
                    val slop = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                    if (slop != null) {
                        dragged = at(slop.position.x)
                        val done = horizontalDrag(slop.id) {
                            dragged = at(it.position.x)
                            it.consume()
                        }
                        dragged?.takeIf { done }?.let(::seekTo)
                        dragged = null
                    } else {
                        val up = currentEvent.changes.firstOrNull { it.id == down.id }
                        if (up != null && !up.pressed && !up.isConsumed) {
                            up.consume()
                            seekTo(at(up.position.x))
                        }
                    }
                }
            }
    }

    Canvas(modifier.then(control).fillMaxWidth().height(height)) {
        val thick = if (hovered || dragged != null) 6.dp.toPx() else 4.dp.toPx()
        val top = (size.height - thick) / 2
        val x = size.width * fraction
        if (ticks) {
            val w = 3.dp.toPx()
            val step = 6.dp.toPx()
            val h = size.height * 0.6f
            for (i in 0 until ((size.width + step - w) / step).toInt()) {
                val on = duration != null && i * step + w / 2 <= x
                drawRoundRect(if (on) color else track, Offset(i * step, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
            }
            if (focused) drawCircle(color, 7.dp.toPx(), Offset(x, size.height / 2))
            return@Canvas
        }
        drawRoundRect(track, Offset(0f, top), Size(size.width, thick), CornerRadius(thick / 2))
        if (duration == null) return@Canvas
        drawRoundRect(color, Offset(0f, top), Size(x, thick), CornerRadius(thick / 2))
        val radius = if (focused || hovered || dragged != null) 7.dp.toPx() else 5.dp.toPx()
        val center = Offset(x.coerceIn(radius, maxOf(radius, size.width - radius)), size.height / 2)
        if (focused) drawCircle(color.copy(alpha = 0.3f), radius * 1.7f, center)
        drawCircle(color, radius, center)
    }
}

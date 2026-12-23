// How far something has played, over how loud it is where that's known, and moving it on.
package realm.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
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
 * How far [playback] has got; a tap, a drag or the arrow keys move it through [player]. It's drawn as the sound's
 * [loudness], from [realm.waveform], and as a line without one. Still without a playback.
 */
@Composable
internal fun SeekBar(
    playback: Playback?,
    player: Player?,
    modifier: Modifier = Modifier,
    loudness: List<Float>? = null,
    height: Dp = 28.dp,
    track: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
) {
    val duration = playback?.duration?.takeIf { playback.error == null && player != null }
    val length by rememberUpdatedState(duration)
    var dragged by remember { mutableStateOf<Float?>(null) }
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    val focused by source.collectIsFocusedAsState()
    val fraction = dragged ?: playback?.fraction ?: 0f
    val color = MaterialTheme.colorScheme.primary
    val risen by animateFloatAsState(if (loudness != null) 1f else 0f, tween(ARRIVE_MILLIS))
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
                stateDescription = clockTime(playback.position)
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

    val held = hovered || focused || dragged != null
    Canvas(modifier.then(control).fillMaxWidth().height(height)) {
        val x = size.width * fraction
        if (loudness != null) {
            wave(loudness, risen, track)
            clipRect(right = x) { wave(loudness, risen, color) }
            if (held) drawRoundRect(color, Offset(x - 1.dp.toPx(), 0f), Size(2.dp.toPx(), size.height), CornerRadius(1.dp.toPx()))
        } else {
            line(size.width, track)
            if (duration == null) return@Canvas
            line(x, color)
            val radius = (if (held) 7.dp else 5.dp).toPx()
            drawCircle(color, radius, Offset(x.coerceIn(radius, maxOf(radius, size.width - radius)), size.height / 2))
        }
    }
}

private fun DrawScope.line(width: Float, color: Color) {
    val thick = 3.dp.toPx()
    drawRoundRect(color, Offset(0f, (size.height - thick) / 2), Size(width, thick), CornerRadius(thick / 2))
}

/** [loudness] as strokes across the whole width, each as tall as what it stands for is loud, [risen] from 0 to 1. */
private fun DrawScope.wave(loudness: List<Float>, risen: Float, color: Color) {
    val w = 3.dp.toPx()
    val count = ((size.width + 2.dp.toPx()) / 5.dp.toPx()).toInt().coerceAtLeast(1)
    val step = if (count > 1) (size.width - w) / (count - 1) else 0f
    for (i in 0 until count) {
        val from = i * loudness.size / count
        val to = maxOf(from + 1, (i + 1) * loudness.size / count)
        val loud = loudness.subList(from, to).average().toFloat()
        val h = w + (size.height - w) * loud * risen
        drawRoundRect(color, Offset(i * step, (size.height - h) / 2), Size(w, h), CornerRadius(w / 2))
    }
}

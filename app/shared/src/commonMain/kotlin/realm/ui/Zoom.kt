// Zooming into a picture and moving it about, by pinching, dragging, double tapping or the mouse wheel.
package realm.ui

import androidx.compose.animation.core.animate
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.toSize
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.pow

/** How a picture sits in its [box]: scaled from fitting it, and moved from its middle by [offset], never past its own edges. */
internal class Zoom {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    /** The room for the picture, and the size it has when it just fits. */
    var box by mutableStateOf(Size.Zero)
    var fitted by mutableStateOf(Size.Zero)

    val zoomed get() = scale > 1f

    /** Scales by [factor] around [at], which stays put, then moves by [pan]. */
    fun by(factor: Float, at: Offset, pan: Offset = Offset.Zero) {
        val next = (scale * factor).coerceIn(1f, MOST)
        val from = at - box.center
        place(next, from - (from - offset) * (next / scale) + pan)
    }

    private fun place(scale: Float, offset: Offset) {
        val x = maxOf(0f, (fitted.width * scale - box.width) / 2)
        val y = maxOf(0f, (fitted.height * scale - box.height) / 2)
        this.scale = scale
        this.offset = Offset(offset.x.coerceIn(-x, x), offset.y.coerceIn(-y, y))
    }

    /** Into [at], or back to fitting. */
    suspend fun toggle(at: Offset) {
        val target = if (zoomed) 1f else DOUBLE_TAP
        val start = scale
        animate(0f, 1f) { t, _ -> by((start + (target - start) * t) / scale, at) }
    }

    fun reset() = place(1f, Offset.Zero)

    companion object {
        const val MOST = 8f
        const val DOUBLE_TAP = 2.5f
        const val WHEEL = 1.15f
    }
}

/** Shows what it's on as [zoom] says, and lets touch and mouse change that. A single tap is [onTap]. */
internal fun Modifier.zoomable(zoom: Zoom, scope: CoroutineScope, onTap: () -> Unit): Modifier = this
    .onSizeChanged { zoom.box = it.toSize() }
    .pointerInput(zoom) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            do {
                val e = awaitPointerEvent()
                if (e.changes.count { it.pressed } > 1 || zoom.zoomed) {
                    val at = e.calculateCentroid(useCurrent = false)
                    if (at != Offset.Unspecified) zoom.by(e.calculateZoom(), at, e.calculatePan())
                    e.changes.forEach { if (it.positionChanged()) it.consume() }
                }
            } while (e.changes.any { it.pressed })
        }
    }
    .pointerInput(zoom) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent()
                if (e.type != PointerEventType.Scroll) continue
                val change = e.changes.first()
                zoom.by(Zoom.WHEEL.pow(-change.scrollDelta.y), change.position)
                change.consume()
            }
        }
    }
    .pointerInput(zoom) { detectTapGestures(onDoubleTap = { at -> scope.launch { zoom.toggle(at) } }, onTap = { onTap() }) }
    .graphicsLayer {
        scaleX = zoom.scale
        scaleY = zoom.scale
        translationX = zoom.offset.x
        translationY = zoom.offset.y
    }

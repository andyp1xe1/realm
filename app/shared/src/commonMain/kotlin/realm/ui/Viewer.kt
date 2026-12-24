// What covers the whole window to show one file: the frame around it, with the way out and what else can be done with it.
package realm.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitVerticalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.verticalDrag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import realm.Attachment
import realm.FileType
import realm.Model

private val Scrim = Color.Black.copy(alpha = 0.6f)
private const val NOTICE_MILLIS = 3_000L

/** Shows the file being viewed, if any, over the whole window. */
@Composable
internal fun Viewer(model: Model) {
    val files = model.attachments
    val a = files.viewing ?: return
    key(a) {
        var full by remember { mutableStateOf(false) }
        val shade = remember { Animatable(0f) }
        val pull = remember { Animatable(0f) }
        val scope = rememberCoroutineScope()
        fun close() {
            scope.launch {
                shade.animateTo(0f, tween(ARRIVE_MILLIS / 2))
                files.viewing = null
                files.notice = null
            }
        }
        fun back() {
            if (full) full = false else close()
        }
        Dialog(onDismissRequest = ::back, properties = edgeToEdge()) {
            LaunchedEffect(Unit) { shade.animateTo(1f, tween(ARRIVE_MILLIS)) }
            val escape = Modifier.onKeyEvent { e ->
                if (e.key != Key.Escape) return@onKeyEvent false
                if (e.type == KeyEventType.KeyDown) back()
                true
            }
            val black = Modifier.drawBehind { drawRect(Color.Black, alpha = 1f - (pull.value / size.height).coerceIn(0f, 0.8f)) }
            Box(Modifier.fillMaxSize().then(escape).graphicsLayer { alpha = shade.value }.then(black)) {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    if (a.type == FileType.Picture) {
                        PictureViewer(a, model, pull, onClose = ::close)
                    } else {
                        FilmViewer(a, model, pull, full, onFull = { full = it }, onClose = ::close)
                    }
                    Notice(files.notice) { files.notice = null }
                }
            }
        }
    }
}

@Composable
private fun BoxScope.Notice(text: String?, onDone: () -> Unit) {
    var last by remember { mutableStateOf("") }
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(text) {
        if (text == null) return@LaunchedEffect
        last = text
        delay(NOTICE_MILLIS)
        done()
    }
    val alpha by animateFloatAsState(if (text != null) 1f else 0f, tween(ARRIVE_MILLIS))
    if (alpha == 0f) return
    Text(
        last,
        Modifier.align(Alignment.BottomCenter).windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 24.dp, vertical = 104.dp)
            .graphicsLayer { this.alpha = alpha }.background(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.shapes.small)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        color = MaterialTheme.colorScheme.onSurface,
    )
}

/** Moves what it's on down with a finger drawn down over it, to [pull]; far or fast enough, it's [onClose]. */
internal fun Modifier.pullToClose(
    pull: Animatable<Float, *>,
    scope: CoroutineScope,
    enabled: () -> Boolean,
    onClose: () -> Unit,
): Modifier = pointerInput(pull) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        if (!enabled()) return@awaitEachGesture
        val drag =
            awaitVerticalTouchSlopOrCancellation(down.id) { change, by -> if (by > 0) change.consume() } ?: return@awaitEachGesture
        val speed = VelocityTracker()
        fun follow(by: Float) = scope.launch { pull.snapTo((pull.value + by).coerceAtLeast(0f)) }
        val lifted = verticalDrag(drag.id) {
            speed.addPosition(it.uptimeMillis, it.position)
            follow(it.positionChange().y)
            it.consume()
        }
        val away = pull.value > PULL.toPx() || speed.calculateVelocity().y > FLING.toPx()
        if (lifted && away) onClose() else scope.launch { pull.animateTo(0f) }
    }
}.graphicsLayer { translationY = pull.value }

private val PULL = 120.dp
private val FLING = 900.dp

/** The bars over the top and bottom of what's shown, gone while not [shown]. */
@Composable
internal fun BoxScope.Bars(a: Attachment, model: Model, shown: Boolean, onClose: () -> Unit, bottom: (@Composable () -> Unit)? = null) {
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(ARRIVE_MILLIS))
    if (alpha == 0f) return
    val item = (a as? Attachment.Posted)?.item
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.align(Alignment.TopCenter).fillMaxWidth().graphicsLayer { this.alpha = alpha }
            .background(Brush.verticalGradient(listOf(Scrim, Color.Transparent)))
            .windowInsetsPadding(WindowInsets.safeDrawing).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "Back") }
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(a.name, maxLines = 1, overflow = TextOverflow.MiddleEllipsis, style = MaterialTheme.typography.bodyLarge)
            if (item != null) {
                Text(
                    "${model.platform.formatDay(item.created)}, ${model.platform.formatTime(item.created)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.75f),
                )
            }
        }
        if (item != null) {
            if (model.isOwner) IconButton(onClick = { model.sharingItem = item }) { Icon(ShareIcon, "Share") }
            IconButton(onClick = { model.save(item) }) { Icon(Icons.Outlined.Download, "Save") }
        }
        Box {
            val opening = model.attachments.opening(a)
            IconButton(onClick = { if (opening != null) model.attachments.cancelOpening(a) else menu = true }) {
                if (opening == null) Icon(Icons.Filled.MoreVert, "More") else Ring(opening, Modifier.size(24.dp), Color.White)
            }
            when (a) {
                is Attachment.Posted -> ItemMenu(a.item, model, menu, { menu = false }, onLeave = onClose)
                is Attachment.Waiting -> WaitingMenu(a, model, menu) { menu = false }
            }
        }
    }
    if (bottom != null) {
        Box(
            Modifier.align(Alignment.BottomCenter).fillMaxWidth().graphicsLayer { this.alpha = alpha }
                .background(Brush.verticalGradient(listOf(Color.Transparent, Scrim)))
                .windowInsetsPadding(WindowInsets.safeDrawing).padding(horizontal = 8.dp, vertical = 4.dp),
        ) { bottom() }
    }
}

/** Says why [a] can't be shown, with the way to another app. */
@Composable
internal fun BoxScope.Refusal(why: String, a: Attachment, model: Model) {
    Column(Modifier.align(Alignment.Center).padding(32.dp), Arrangement.spacedBy(16.dp), Alignment.CenterHorizontally) {
        Text(why, textAlign = TextAlign.Center)
        Button(onClick = { model.attachments.open(a) }, shape = CircleShape) { Text("Open in another app") }
    }
}

@Composable
internal fun BoxScope.WaitRing() {
    Box(Modifier.align(Alignment.Center)) { Delayed { CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp) } }
}

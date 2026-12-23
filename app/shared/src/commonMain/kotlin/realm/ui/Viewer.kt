// What covers the whole window to show one file: the frame around it, with the way out and what else can be done with it.
package realm.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.outlined.Close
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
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
            Box(Modifier.fillMaxSize().then(escape).graphicsLayer { alpha = shade.value }.background(Color.Black)) {
                CompositionLocalProvider(LocalContentColor provides Color.White) {
                    if (a.type == FileType.Picture) {
                        PictureViewer(a, model, onClose = ::close)
                    } else {
                        FilmViewer(a, model, full, onFull = { full = it }, onClose = ::close)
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

/** The bars over the top and bottom of what's shown, gone while not [shown]. */
@Composable
internal fun BoxScope.Bars(a: Attachment, model: Model, shown: Boolean, onClose: () -> Unit, bottom: (@Composable () -> Unit)? = null) {
    val alpha by animateFloatAsState(if (shown) 1f else 0f, tween(ARRIVE_MILLIS))
    if (alpha == 0f) return
    val files = model.attachments
    Row(
        Modifier.align(Alignment.TopCenter).fillMaxWidth().graphicsLayer { this.alpha = alpha }
            .background(Brush.verticalGradient(listOf(Scrim, Color.Transparent)))
            .windowInsetsPadding(WindowInsets.safeDrawing).padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(onClick = onClose) { Icon(Icons.Outlined.Close, "Close") }
        Text(a.name, Modifier.weight(1f).padding(horizontal = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (a is Attachment.Posted) IconButton(onClick = { files.save(a.item) }) { Icon(Icons.Outlined.Download, "Save") }
        val opening = files.opening(a)
        IconButton(onClick = { files.open(a) }) {
            if (opening == null) {
                Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open in another app")
            } else {
                Ring(opening, color = Color.White)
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
    Column(Modifier.align(Alignment.Center).padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text(why, textAlign = TextAlign.Center)
        Spacer(Modifier.height(16.dp))
        Button(onClick = { model.attachments.open(a) }, shape = CircleShape) { Text("Open in another app") }
    }
}

@Composable
internal fun BoxScope.WaitRing() {
    Box(Modifier.align(Alignment.Center)) { Delayed { CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp) } }
}

// A row of the feed for something on its way up, or that failed to get there.
package realm.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.withContext
import realm.Attachment
import realm.Bitmaps
import realm.LocalFile
import realm.Model
import realm.Pending
import realm.Platform
import realm.readAll

/** A tap looks at a file from here; for a note that failed, it sends it again. */
@Composable
internal fun PendingRow(p: Pending, model: Model) {
    val error = p.error
    val file = p.file
    Row(Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 2.dp)) {
        Column(Modifier.weight(1f, fill = false)) {
            val look = Modifier.clip(MaterialTheme.shapes.medium)
            if (file == null) {
                val retry = if (error != null) look.clickable(onClickLabel = "Retry") { model.retry(p) } else look
                Bubble(retry.alpha(if (error != null) 1f else 0.6f)) { NoteContent(p.text.orEmpty()) }
            } else {
                val waiting = remember(file) { Attachment.Waiting(file) }
                Bubble(look.clickable(onClickLabel = tapLabel(waiting, null)) { model.attachments.activate(waiting) }) {
                    val moving by animateFloatAsState(p.progress)
                    val image by rememberPicture(file, model.platform, Bitmaps.FULL)
                    Framed(p.caption) {
                        FileBody(waiting, Look(image, coming = true, moving = moving.takeIf { error == null }, problem = error))
                    }
                }
            }
            if (error != null) Meta("failed", MaterialTheme.colorScheme.error) else Meta("sending…")
        }
        if (error != null) {
            Action(Icons.Outlined.Refresh, "Retry") { model.retry(p) }
            Action(Icons.Outlined.Close, "Dismiss") { model.dismiss(p) }
        } else if (file != null) {
            Action(Icons.Outlined.Close, "Cancel upload") { model.dismiss(p) }
        }
    }
}

/** [file]'s picture, if it's one the feed would show, decoded to about [size] pixels. */
@Composable
internal fun rememberPicture(file: LocalFile, platform: Platform, size: Int): State<ImageBitmap?> = produceState(null, file) {
    if (file.mime?.startsWith("image/") != true || file.size !in 1..Model.MAX_INLINE_IMAGE) return@produceState
    value = withContext(Dispatchers.IO) {
        runCatching { file.reader().use { it.readAll(file.size.toInt()) } }.getOrNull()?.let { platform.decodeImage(it, size) }
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) {
    IconButton(onClick) { Icon(icon, label, tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

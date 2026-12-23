// A row of the feed for something on its way up, or that failed to get there: the card it will be, with its round button.
package realm.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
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
import realm.Source
import realm.fileTypeOf
import realm.readAll

/** A tap looks at a file from here; for a note that failed, it sends it again. */
@Composable
internal fun PendingRow(p: Pending, model: Model) {
    val error = p.error
    val file = p.file
    val waiting = remember(file) { file?.let(Attachment::Waiting) }
    ItemCard(
        model,
        label = if (waiting != null) {
            tapLabel(waiting, null)
        } else if (error != null) {
            "Try again"
        } else {
            ""
        },
        onTap = {
            when {
                waiting != null -> model.attachments.activate(waiting)
                error != null -> model.retry(p)
                else -> return@ItemCard false
            }
            true
        },
        menu = { open, dismiss -> PendingMenu(p, model, open, dismiss) },
        modifier = Modifier.semantics { stateDescription = if (error != null) "Failed" else "Sending" },
    ) { press, tools ->
        val retry = { model.retry(p) }
        if (waiting == null) {
            NoteBody(p.text.orEmpty(), press, tools, Modifier.alpha(if (error == null) 0.6f else 1f)) {
                if (error != null) {
                    RoundMark(Look(problem = error, onRetry = retry), MaterialTheme.colorScheme.primaryContainer, size = 24.dp) {}
                }
            }
        } else {
            val moving by animateFloatAsState(p.progress)
            val image by rememberPicture(waiting.file, model.platform, Bitmaps.FULL)
            FileBody(
                waiting,
                Look(
                    image,
                    ratio = model.attachments.ratio(waiting),
                    inside = model.attachments.inside(waiting),
                    moving = moving.takeIf { error == null },
                    problem = error,
                    caption = p.caption,
                    press = press,
                    onStop = { model.dismiss(p) },
                    onRetry = retry,
                    tools = tools,
                ),
            )
        }
    }
}

/** A photo from [file], or a film's picture, decoded to about [size] pixels; null for anything else. */
@Composable
internal fun rememberPicture(file: LocalFile, platform: Platform, size: Int): State<ImageBitmap?> {
    val kind = file.mime?.substringBefore('/').orEmpty()
    if (kind == "video" || kind == "audio") {
        LaunchedEffect(file) {
            platform.insides.look(file) { platform.lookInside(Source.Here(file), fileTypeOf(kind, file.size), loudness = true) }
        }
        return object : State<ImageBitmap?> {
            override val value get() = platform.insides.frame(file)
        }
    }
    return produceState(null, file) {
        if (kind != "image" || file.size !in 1..Model.MAX_INLINE_IMAGE) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching { file.reader().use { it.readAll(file.size.toInt()) } }.getOrNull()?.let { platform.decodeImage(it, size) }
        }
    }
}

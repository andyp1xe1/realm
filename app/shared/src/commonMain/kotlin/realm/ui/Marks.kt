// The pieces bodies are put together from: the round button, pills over pictures, and the time after a text.
package realm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil

/** Where a card's corner buttons are: over a picture, in the corner of a sound or file, or of a note. */
internal enum class Corner { Picture, Card, Note }

/** The round button's size, on every card. */
internal val MarkSize = 48.dp

/** Dark enough for white on any picture. */
internal val Glass = Color.Black.copy(alpha = 0.55f)

/**
 * The round button, [Glass] over a picture: [content], or in its place how far the file has got with an X that stops it, or, when it failed, a
 * quiet mark that tries again. What isn't a button of its own is part of its card's.
 */
@Composable
internal fun RoundMark(look: Look, color: Color, modifier: Modifier = Modifier, size: Dp = MarkSize, content: @Composable () -> Unit) {
    val failed = look.problem != null
    val stop = look.onStop.takeIf { look.moving != null && !failed }
    val press = when {
        failed && look.onRetry != null -> Modifier.clickable(onClickLabel = "Try again", onClick = look.onRetry)
        stop != null -> Modifier.clickable(onClickLabel = "Cancel", onClick = stop)
        else -> Modifier
    }
    val quiet = failed && color != Glass
    val back = if (quiet) MaterialTheme.colorScheme.primaryContainer else color
    val on = if (quiet) MaterialTheme.colorScheme.onPrimaryContainer else Color.White
    Box(modifier.size(size).clip(CircleShape).background(back).then(press), contentAlignment = Alignment.Center) {
        when {
            failed -> Icon(
                Icons.Filled.Refresh,
                "Try again".takeIf {
                    look.onRetry != null
                },
                Modifier.size(minOf(24.dp, size * 0.6f)),
                tint = Color.White,
            )

            look.moving != null -> {
                Ring(look.moving, Modifier.size(size - 8.dp), Color.White)
                Icon(Icons.Filled.Close, "Cancel".takeIf { stop != null }, Modifier.size(20.dp), tint = Color.White)
            }

            else -> content()
        }
        if (look.playback?.run { playing && waiting } == true) {
            Delayed { CircularProgressIndicator(Modifier.size(size - 6.dp), Color.White, 2.5.dp) }
        }
    }
}

/** How much of a file has come or gone, 0 to 1. */
@Composable
internal fun Ring(progress: Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    CircularProgressIndicator(
        progress = { progress.coerceAtLeast(0.03f) },
        modifier = modifier,
        strokeWidth = 2.5.dp,
        color = color,
        trackColor = color.copy(alpha = 0.25f),
        gapSize = 0.dp,
    )
}

/** A few letters over a picture. */
@Composable
internal fun Pill(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.clip(CircleShape).background(Glass).padding(horizontal = 7.dp, vertical = 2.dp),
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        maxLines = 1,
    )
}

/** A quiet button in a card's corner, on a dark disc when it's [over] a picture. */
@Composable
internal fun Tool(icon: ImageVector, label: String, over: Boolean, onClick: () -> Unit) {
    IconButton(onClick, Modifier.size(ToolSize)) {
        if (over) {
            Box(Modifier.size(30.dp).clip(CircleShape).background(Glass), contentAlignment = Alignment.Center) {
                Icon(icon, label, Modifier.size(18.dp), tint = Color.White)
            }
        } else {
            Icon(icon, label, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

internal val ToolSize = 40.dp

@Composable
internal fun Time(text: String, modifier: Modifier = Modifier) {
    Text(text, modifier, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
}

/** [text] with [end] at the end of its last line, or below it when there's no room. The first line stays clear of [corner]. */
@Composable
internal fun Ending(
    text: AnnotatedString,
    maxLines: Int,
    modifier: Modifier = Modifier,
    corner: Dp = 0.dp,
    onText: (TextLayoutResult) -> Unit = {},
    end: @Composable () -> Unit = {},
) {
    val laid = remember { arrayOfNulls<TextLayoutResult>(1) }
    Layout(
        content = {
            Text(
                text,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
                onTextLayout = {
                    laid[0] = it
                    onText(it)
                },
            )
            end()
        },
        modifier,
    ) { parts, room ->
        val aside = corner.roundToPx()
        val body = parts[0].measure(room.copy(minWidth = 0, minHeight = 0, maxWidth = (room.maxWidth - aside).coerceAtLeast(0)))
        val last = parts.getOrNull(1)?.measure(Constraints())
        if (last == null) {
            layout(maxOf(body.width + aside, room.minWidth), body.height) { body.place(0, 0) }
        } else {
            val lines = laid[0]
            val one = (lines?.lineCount ?: 1) == 1
            val reach = (lines?.let { ceil(it.getLineRight(it.lineCount - 1)).toInt() } ?: body.width) + 10.dp.roundToPx()
            val end = reach + last.width + if (one) aside else 0
            val beside = end <= room.maxWidth
            val width = maxOf(body.width + aside, room.minWidth, if (beside) end else last.width)
            val height = if (beside) maxOf(body.height, last.height) else body.height + last.height
            layout(width, height) {
                body.place(0, 0)
                last.place(width - last.width - if (beside && one) aside else 0, height - last.height - if (beside) 2.dp.roundToPx() else 0)
            }
        }
    }
}

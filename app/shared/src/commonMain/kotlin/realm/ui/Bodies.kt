// How each type of file looks in its bubble, in a tab's tile, on its way up and staged in the composer.
package realm.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import realm.Attachment
import realm.FileType
import realm.Playback
import realm.Player
import realm.Tap
import realm.clockTime
import realm.humanSize

/**
 * What's going on with a file, for its body to show. [moving] is how much of it has gone up or come down, 0 to 1, while it does;
 * [problem] is why it didn't. [coming] is whether its [image] is on the way. [small] is for a square a few letters wide.
 */
internal class Look(
    val image: ImageBitmap? = null,
    val coming: Boolean = false,
    val playback: Playback? = null,
    val player: Player? = null,
    val moving: Float? = null,
    val problem: String? = null,
    val small: Boolean = false,
)

/** [a] drawn as what it is. The mark for what a tap does is always at the start of the lowest line. */
@Composable
internal fun FileBody(a: Attachment, look: Look) {
    when (a.type) {
        FileType.Picture -> PictureBody(a, look)
        FileType.VoiceNote -> VoiceBody(a, look)
        FileType.Sound -> SoundBody(a, look)
        FileType.Film -> FilmBody(a, look)
        FileType.Plain -> PlainBody(a, look)
    }
}

/** What a tap on [a] does, in a word, for screen readers. */
internal fun tapLabel(a: Attachment, playback: Playback?): String = when (a.type.tap) {
    Tap.View -> if (a.type == FileType.Film) "Watch" else "View"
    Tap.Play -> if (playback?.playing == true) "Pause" else "Play"
    Tap.Open -> "Open"
}

/** A photo, edge to edge. */
@Composable
private fun PictureBody(a: Attachment, look: Look) {
    val image = look.image
    if (look.small) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (image != null) {
                Image(image, a.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Icon(Icons.Outlined.Image, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        return
    }
    Box(Modifier.widthIn(max = 340.dp).fillMaxWidth()) {
        Crossfade(image, animationSpec = tween(ARRIVE_MILLIS)) { bmp ->
            if (bmp != null) {
                val ratio = (bmp.width.toFloat() / bmp.height).coerceIn(TALLEST, 2.5f)
                Image(bmp, a.name, Modifier.fillMaxWidth().aspectRatio(ratio), contentScale = ContentScale.Crop)
            } else {
                Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Image, null, tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f))
                }
            }
        }
        val said = said(look, a)
        if (look.moving != null || look.problem != null) {
            OverPicture { Lowest(a.name, said, look, Icons.Outlined.Image, color = MaterialTheme.colorScheme.onSurface) }
        } else if (image == null && !look.coming) {
            Lowest(a.name, said, look, Icons.Outlined.Image, Modifier.align(Alignment.BottomStart))
        }
    }
}

/** A picture's least width over its height in the feed, which crops taller ones. */
private const val TALLEST = 0.8f

/** The recorder's own strip: strokes that fill as it's heard, and a microphone. */
@Composable
private fun VoiceBody(a: Attachment, look: Look) {
    if (look.small) return SmallSound(Icons.Filled.Mic)
    Row(Modifier.padding(10.dp).widthIn(max = 300.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        PlayingMark(look)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            SeekBar(look.playback, look.player, height = 28.dp, ticks = true)
            Details(heard(look, a), look)
        }
        Spacer(Modifier.width(10.dp))
        Icon(Icons.Filled.Mic, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(4.dp))
    }
}

/** A record: its cover, its title, and how far it has played. */
@Composable
private fun SoundBody(a: Attachment, look: Look) {
    if (look.small) return SmallSound(Icons.Filled.MusicNote)
    Row(Modifier.padding(10.dp).widthIn(max = 380.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(64.dp).clip(MaterialTheme.shapes.small).background(cover()), contentAlignment = Alignment.Center) {
            Icon(
                Icons.Filled.MusicNote,
                null,
                Modifier.align(Alignment.TopEnd).padding(5.dp).size(14.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.7f),
            )
            PlayingMark(look)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f).padding(end = 6.dp)) {
            Text(
                a.name.substringBeforeLast('.'),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.Medium,
            )
            SeekBar(look.playback, look.player)
            Details(heard(look, a), look)
        }
    }
}

@Composable
private fun SmallSound(icon: ImageVector) {
    Box(Modifier.fillMaxSize().background(cover()), contentAlignment = Alignment.Center) {
        Mark(Icons.Filled.PlayArrow, small = true)
        Icon(icon, null, Modifier.align(Alignment.BottomEnd).padding(5.dp).size(13.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
    }
}

@Composable
private fun cover() = Brush.linearGradient(
    listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.55f), MaterialTheme.colorScheme.primaryContainer),
)

/** A strip of film, always dark, with its holes along both edges. */
@Composable
private fun FilmBody(a: Attachment, look: Look) {
    val holes = if (look.small) 4.dp else 7.dp
    val strip = Modifier.background(FilmDark).drawBehind {
        val hole = Size(holes.toPx() * 1.3f, holes.toPx())
        val step = hole.width * 2
        val edge = holes.toPx() * 0.7f
        val count = (size.width / step).toInt()
        val start = (size.width - count * step + step - hole.width) / 2
        for (i in 0 until count) {
            for (y in listOf(edge, size.height - edge - hole.height)) {
                drawRoundRect(Color.White.copy(alpha = 0.22f), Offset(start + i * step, y), hole, CornerRadius(hole.height * 0.25f))
            }
        }
    }
    if (look.small) {
        Box(Modifier.fillMaxSize().then(strip), contentAlignment = Alignment.Center) { Mark(Icons.Filled.PlayArrow, small = true) }
    } else {
        Box(Modifier.widthIn(max = 340.dp).fillMaxWidth().aspectRatio(16f / 9).then(strip).padding(vertical = 14.dp)) {
            Lowest(a.name, said(look, a), look, Icons.Filled.PlayArrow, Modifier.align(Alignment.BottomStart), Color.White)
        }
    }
}

private val FilmDark = Color(0xFF08080A)

/** A sheet with what kind it is on it, and the way out to an app that knows it. */
@Composable
private fun PlainBody(a: Attachment, look: Look) {
    val icon = if (a.mime?.startsWith("text/") == true) Icons.Outlined.Description else Icons.AutoMirrored.Outlined.InsertDriveFile
    if (look.small) {
        Column(Modifier.fillMaxSize().padding(top = 14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onPrimaryContainer)
            Text(
                extension(a).orEmpty(),
                fontSize = 9.sp,
                lineHeight = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
        return
    }
    Row(Modifier.widthIn(min = 220.dp), verticalAlignment = Alignment.CenterVertically) {
        Lowest(a.name, said(look, a), look, icon, Modifier.weight(1f, fill = false))
        Icon(
            Icons.AutoMirrored.Filled.OpenInNew,
            null,
            Modifier.padding(end = 14.dp).size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** The mark, the name and the details, as at the bottom of every file that has no line to play along. */
@Composable
private fun Lowest(
    name: String,
    details: String,
    look: Look,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
) {
    Row(modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Moving(look) { Mark(icon) }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.padding(end = 6.dp)) {
            Text(name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge, color = color)
            Details(details, look, if (color == Color.Unspecified) MaterialTheme.colorScheme.onSurfaceVariant else color.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun BoxScope.OverPicture(content: @Composable () -> Unit) {
    Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.7f)))
    Box(Modifier.align(Alignment.BottomStart)) { content() }
}

@Composable
private fun PlayingMark(look: Look) {
    val playing = look.playback?.playing == true
    Moving(look) {
        Mark(
            when {
                look.playback?.error != null -> Icons.Filled.Replay
                playing -> Icons.Filled.Pause
                else -> Icons.Filled.PlayArrow
            },
            busy = playing && look.playback.waiting,
        )
    }
}

/** [mark], or in its place how far the file has got on its way, or that it failed. */
@Composable
private fun Moving(look: Look, mark: @Composable () -> Unit) {
    if (look.moving == null && look.problem == null) return mark()
    Box(
        Modifier.size(MarkSize).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        if (look.problem != null) {
            Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.error)
        } else {
            Ring(look.moving ?: 0f)
        }
    }
}

private val MarkSize = 42.dp

/** The round mark for what a tap does; [busy] draws a ring in it once waiting takes long. */
@Composable
private fun Mark(icon: ImageVector, small: Boolean = false, busy: Boolean = false) {
    val size = if (small) 28.dp else MarkSize
    Box(Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
        Icon(icon, null, if (small) Modifier.size(18.dp) else Modifier, tint = MaterialTheme.colorScheme.onPrimary)
        if (busy) Delayed { CircularProgressIndicator(Modifier.size(size - 6.dp), MaterialTheme.colorScheme.onPrimary, 2.dp) }
    }
}

/** How much of a file has come or gone, 0 to 1. */
@Composable
internal fun Ring(progress: Float, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.onPrimaryContainer) {
    CircularProgressIndicator(
        progress = { progress },
        modifier = modifier.size(26.dp),
        strokeWidth = 2.5.dp,
        color = color,
        trackColor = color.copy(alpha = 0.15f),
        gapSize = 0.dp,
    )
}

@Composable
private fun Details(text: String, look: Look, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    val failed = look.problem != null || look.playback?.error != null
    Text(
        text,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.labelSmall,
        color = if (failed) MaterialTheme.colorScheme.error else color,
    )
}

private fun extension(a: Attachment) = a.name.substringAfterLast('.', "").takeIf { it.length in 1..5 }?.uppercase()

/** Its size and kind, how much of it has moved, or what went wrong. */
private fun said(look: Look, a: Attachment): String {
    val size = a.size
    return when {
        look.problem != null -> look.problem
        look.moving != null && size != null -> "${humanSize((size * look.moving).toLong())} of ${humanSize(size)}"
        look.moving != null -> "uploading…"
        else -> listOfNotNull(humanSize(size).ifEmpty { null }, extension(a)).joinToString(" · ")
    }
}

/** For what plays: where it is, once that's known. */
private fun heard(look: Look, a: Attachment): String {
    val now = look.playback
    val length = now?.duration
    return now?.error ?: if (length != null) "${clockTime(now.position)} / ${clockTime(length)}" else said(look, a)
}

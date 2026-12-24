// How each type of file looks: in its card in the feed, in a tab's tile, on its way up, and staged in the composer.
package realm.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import realm.Attachment
import realm.FileType
import realm.Inside
import realm.Playback
import realm.Player
import realm.Tap
import realm.clockTime
import realm.givenName
import realm.humanSize

/**
 * What's known of a file and going on with it, for its body to show: its picture as an [image], which will be of this
 * [ratio]; what's [inside] it; the [preview] playing in the feed; how much of it has gone up or come down in [moving], 0 to
 * 1, while it does; and the [problem] that stopped it. [tools] are the buttons in its corner. [small] is for a square a few letters wide.
 */
internal class Look(
    val image: ImageBitmap? = null,
    val small: Boolean = false,
    val ratio: Float? = null,
    val inside: Inside? = null,
    val playback: Playback? = null,
    val player: Player? = null,
    val preview: Playback? = null,
    val previewer: Player? = null,
    val moving: Float? = null,
    val problem: String? = null,
    val caption: String? = null,
    val time: String? = null,
    val press: Press? = null,
    val onStop: (() -> Unit)? = null,
    val onRetry: (() -> Unit)? = null,
    val tools: (@Composable (Corner) -> Unit)? = null,
)

/** The width of every card, so that their edges line up; only a narrow picture's is less. */
internal val CardWidth = 340.dp

private val Inset = 10.dp

/** Between a card's round button and its lines, and between those and its end. */
private val TextGap = 12.dp

/** What the buttons in a card's corner take of its lines. */
private val CornerRoom = ToolSize * 2

/** [a] drawn as what it is, with its caption and time. */
@Composable
internal fun FileBody(a: Attachment, look: Look) {
    if (look.small) return SmallBody(a, look)
    when (a.type) {
        FileType.Picture, FileType.Film -> VisualBody(a, look)
        FileType.Sound -> Card(look) { SoundLines(a, look) }
        FileType.Plain -> Card(look) { FileLines(a, look) }
    }
}

/** What a tap on [a] does, in a word, for screen readers. */
internal fun tapLabel(a: Attachment, playback: Playback?): String = when (a.type.tap) {
    Tap.View -> if (a.type == FileType.Film) "Watch" else "View"
    Tap.Play -> if (playback?.playing == true) "Pause" else "Play"
    Tap.Open -> "Open"
}

/** A photo or a film: the picture is the card. */
@Composable
private fun VisualBody(a: Attachment, look: Look) {
    val film = a.type == FileType.Film
    val ratio = (look.ratio ?: look.image?.let { it.width.toFloat() / it.height } ?: if (film) 16f / 9 else 4f / 3).coerceIn(0.5f, 2f)
    Column(Modifier.widthIn(max = minOf(CardWidth, Tallest * ratio))) {
        Box(Modifier.fillMaxWidth().aspectRatio(ratio).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
            Shown(look.image, a.name)
            if (look.preview != null) look.previewer?.Picture(Modifier.fillMaxSize())
            Centre(film, look)
            val length = look.inside?.millis ?: look.preview?.duration
            if (film &&
                length != null
            ) {
                Pill(clockTime(length - (look.preview?.position ?: 0)), Modifier.align(Alignment.TopStart).padding(8.dp))
            }
            look.tools?.let { Box(Modifier.align(Alignment.TopEnd).padding(3.dp)) { it(Corner.Picture) } }
            if (look.caption.isNullOrBlank() && look.time != null) Pill(look.time, Modifier.align(Alignment.BottomEnd).padding(8.dp))
        }
        Caption(look)
    }
}

private val Tallest = 420.dp

/** [image] over all of the box, fading in as it comes. */
@Composable
private fun Shown(image: ImageBitmap?, name: String) {
    val alpha by animateFloatAsState(if (image != null) 1f else 0f, tween(ARRIVE_MILLIS))
    Box(Modifier.fillMaxSize().semantics { contentDescription = name }) {
        if (image != null) Image(image, null, Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }, contentScale = ContentScale.Crop)
    }
}

/** The round button in the middle of a picture: to play a film that isn't playing by itself, or how its sending goes. */
@Composable
private fun BoxScope.Centre(film: Boolean, look: Look) {
    val busy = look.moving != null || look.problem != null
    if (!busy && (!film || look.preview?.ratio != null)) return
    RoundMark(look, Glass, Modifier.align(Alignment.Center), 56.dp) {
        Icon(Icons.Filled.PlayArrow, null, Modifier.size(32.dp), tint = Color.White)
    }
}

/** What sound and files share: [lines], the tools in the corner, and a caption. */
@Composable
private fun Card(look: Look, lines: @Composable () -> Unit) {
    Column(Modifier.width(CardWidth)) {
        Box {
            lines()
            look.tools?.let { Box(Modifier.align(Alignment.TopEnd)) { it(Corner.Card) } }
        }
        Caption(look)
    }
}

/** A row of a card, starting with [start] in the round button's place, or that left empty. */
@Composable
private fun CardRow(start: (@Composable () -> Unit)? = null, end: Dp = CornerRoom, content: @Composable RowScope.() -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = Inset, end = end), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.width(MarkSize)) { start?.invoke() }
        Spacer(Modifier.width(TextGap))
        content()
    }
}

/** A detail, then the time at the card's end, unless its caption has that. */
@Composable
private fun RowScope.Last(detail: String, look: Look) {
    Time(detail)
    Spacer(Modifier.weight(1f))
    if (look.caption.isNullOrBlank() && look.time != null) Time(look.time)
}

/**
 * Any sound, recorded here or not: its title, where it has one; the round button and how loud it is; its length, or how far
 * it has got.
 */
@Composable
private fun SoundLines(a: Attachment, look: Look) {
    val title = look.inside?.title ?: givenName(a.name)
    val playing = look.playback?.playing == true
    Column(Modifier.padding(vertical = Inset)) {
        if (title != null) CardRow { Title(title, look.inside?.artist) }
        CardRow(
            start = {
                RoundMark(look, MaterialTheme.colorScheme.primary) {
                    val icon = if (playing) Icons.Filled.Pause else Icons.Filled.PlayArrow
                    Icon(icon, null, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onPrimary)
                }
            },
        ) {
            val named = if (title == null) Modifier.semantics { contentDescription = a.name } else Modifier
            SeekBar(look.playback, look.player, named, look.inside?.loudness)
        }
        val now = look.playback?.takeIf { it.duration != null && (it.playing || it.position > 0) }
        val at = now?.position ?: look.inside?.millis ?: look.playback?.duration
        CardRow(end = TextGap) { Last(at?.let(::clockTime).orEmpty(), look) }
    }
}

@Composable
private fun Title(title: String, artist: String?) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Text(
        buildAnnotatedString {
            append(title)
            if (artist != null) withStyle(SpanStyle(muted, fontWeight = FontWeight.Normal)) { append("  $artist") }
        },
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodyLarge,
        fontWeight = FontWeight.Medium,
    )
}

@Composable
private fun FileLines(a: Attachment, look: Look) {
    Column(Modifier.padding(vertical = Inset)) {
        CardRow(start = { RoundMark(look, colorOf(a)) { Letters(a) } }, end = TextGap) {
            Column {
                Text(
                    a.name,
                    Modifier.padding(end = CornerRoom - TextGap),
                    maxLines = 1,
                    overflow = TextOverflow.MiddleEllipsis,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                )
                Row { Last(humanSize(a.size), look) }
            }
        }
    }
}

@Composable
private fun Caption(look: Look) {
    if (look.caption.isNullOrBlank()) return
    Words(
        look.caption,
        12,
        look.press,
        Modifier.fillMaxWidth().padding(start = 12.dp, end = 12.dp, top = 6.dp, bottom = 8.dp),
    ) { look.time?.let { Time(it) } }
}

/** [a] in a small square: its picture, or its mark. */
@Composable
private fun SmallBody(a: Attachment, look: Look) {
    when (a.type) {
        FileType.Picture, FileType.Film -> Box(Modifier.fillMaxSize().clipToBounds(), contentAlignment = Alignment.Center) {
            Shown(look.image, a.name)
            if (a.type == FileType.Film) SmallPlay(Glass, Color.White)
        }

        FileType.Sound -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            SmallPlay(MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.onPrimary)
        }

        FileType.Plain -> Box(Modifier.fillMaxSize().background(colorOf(a)), contentAlignment = Alignment.Center) { Letters(a) }
    }
}

@Composable
private fun SmallPlay(color: Color, on: Color) {
    RoundMark(Look(), color, size = 32.dp) { Icon(Icons.Filled.PlayArrow, null, Modifier.size(20.dp), tint = on) }
}

private fun extension(a: Attachment) = a.name.substringAfterLast('.', "").lowercase().takeIf { it.length in 1..4 }

/** A file's type mark: its extension's letters, or a sheet when it has none. */
@Composable
private fun Letters(a: Attachment) {
    val letters = extension(a)?.uppercase()
    if (letters == null) {
        Icon(Icons.AutoMirrored.Filled.InsertDriveFile, null, tint = Color.White)
    } else {
        Text(letters, color = Color.White, fontSize = if (letters.length > 3) 12.sp else 13.sp, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

/** The colour people know [a]'s type by, dark enough for white letters. */
private fun colorOf(a: Attachment): Color = when (extension(a)) {
    "pdf" -> Color(0xFFCB3A35)
    "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "zst", "jar" -> Color(0xFFA36200)
    "xls", "xlsx", "csv", "ods", "tsv" -> Color(0xFF257A4A)
    "doc", "docx", "odt", "rtf", "txt", "md" -> Color(0xFF3A6EA5)
    "ppt", "pptx", "odp", "key" -> Color(0xFFBF4F1D)
    "apk", "exe", "deb", "rpm", "dmg", "iso" -> Color(0xFF56707F)
    in CODE -> Color(0xFF3B62C4)
    else -> Color(0xFF66667A)
}

private val CODE = (
    "kt kts java js mjs ts tsx jsx py go rs c h cpp hpp cs rb php sh bash sql html css scss json yml yaml toml xml swift nix lua vue"
    ).split(' ').toSet()

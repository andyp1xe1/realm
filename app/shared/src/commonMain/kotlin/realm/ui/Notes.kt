// Text in the feed: notes and captions, and the links in them.
package realm.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog

internal val URL = Regex("""https?://[^\s<>"']+[^\s<>"'.,;:!?)\]]""")

/**
 * What the last press on a card was on, for the card's tap to act on: a link in its text, or a text cut short. With
 * [touch], there's no pointer to bring out the card's buttons, so they always show.
 */
internal class Press(val touch: Boolean, val open: (String) -> Unit) {
    var link: String? = null
    var cut = false
}

/** [text] with its links coloured, to be tapped through [Press], so that holding one is holding the card. */
@Composable
private fun coloured(text: String): AnnotatedString {
    val colour = MaterialTheme.colorScheme.primary
    return remember(text, colour) {
        buildAnnotatedString {
            var last = 0
            for (m in URL.findAll(text)) {
                append(text, last, m.range.first)
                withStyle(SpanStyle(colour)) { append(m.value) }
                last = m.range.last + 1
            }
            append(text, last, text.length)
        }
    }
}

private fun TextLayoutResult.linkAt(at: Offset): String? {
    val line = getLineForVerticalPosition(at.y)
    if (at.y > getLineBottom(line) || at.x > getLineRight(line) || at.x < getLineLeft(line)) return null
    val i = getOffsetForPosition(at)
    return URL.findAll(layoutInput.text.text).firstOrNull { i in it.range.first..it.range.last + 1 }?.value
}

/** A note or a caption clear of what's in its [corner], then [end]; still without a [press]. */
@Composable
internal fun Words(
    text: String,
    maxLines: Int,
    press: Press?,
    modifier: Modifier = Modifier,
    corner: Dp = 0.dp,
    end: @Composable () -> Unit = {},
) {
    var laid by remember { mutableStateOf<TextLayoutResult?>(null) }
    var pointed by remember { mutableStateOf(false) }
    val links = if (press == null) {
        Modifier
    } else {
        Modifier
            .pointerInput(text, press) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    press.link = laid?.linkAt(down.position)
                }
            }
            .pointerInput(text) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        pointed = e.type != PointerEventType.Exit && laid?.linkAt(e.changes.first().position) != null
                    }
                }
            }
            .pointerHoverIcon(if (pointed) PointerIcon.Hand else PointerIcon.Default)
            .semantics {
                customActions = URL.findAll(text).map {
                    CustomAccessibilityAction("Open ${it.value}") {
                        press.open(it.value)
                        true
                    }
                }.toList()
            }
    }
    Ending(
        coloured(text),
        maxLines,
        modifier.then(links),
        corner,
        onText = {
            laid = it
            press?.cut = it.hasVisualOverflow
        },
        end = end,
    )
}

@Composable
private fun linked(text: String): AnnotatedString {
    val style = TextLinkStyles(SpanStyle(MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
    return remember(text, style) {
        buildAnnotatedString {
            var last = 0
            for (m in URL.findAll(text)) {
                append(text, last, m.range.first)
                withLink(LinkAnnotation.Url(m.value, style)) { append(m.value) }
                last = m.range.last + 1
            }
            append(text, last, text.length)
        }
    }
}

/** All of a long note, to read and to select from. */
@Composable
internal fun TextViewer(text: String, onCopy: () -> Unit, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            contentColor = MaterialTheme.colorScheme.onSurface,
        ) {
            Column(Modifier.padding(20.dp)) {
                SelectionContainer(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Text(linked(text), style = MaterialTheme.typography.bodyLarge, color = Color.Unspecified)
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCopy) { Text("Copy") }
                    TextButton(onClick = onClose) { Text("Close") }
                }
            }
        }
    }
}

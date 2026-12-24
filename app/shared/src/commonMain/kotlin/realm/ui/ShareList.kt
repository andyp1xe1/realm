// The links a realm or item is shared by now, each with copying it and stopping it.
package realm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.LinkOff
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import realm.Access
import realm.Item
import realm.Link
import realm.Loaded
import realm.Model
import realm.value

/** The links to the realm called [title] and what's in it, or only those that share [item]. */
@Composable
internal fun LinkList(model: Model, title: String?, item: Item?, onOpen: (Link) -> Unit) {
    val shares = model.shares
    val state = shares.links.state
    val now = rememberNow(state.value.orEmpty())
    if (state == Loaded.Unknown && !shares.links.refreshing) {
        InlineButton("Try again", shares::refresh)
        return
    }
    Loading(state, skeleton = {}) { all ->
        val shown = all.filter { item == null || it.items?.contains(item.id) == true }.sortedByDescending { it.works(now) }
        Column(Modifier.padding(top = if (shown.isEmpty()) 0.dp else 16.dp)) {
            shown.forEach { l -> key(l.token) { LinkRow(l, model, title, item, now) { onOpen(l) } } }
        }
    }
}

private val RowBleed = 8.dp

/** Fills the width and [by] more on each side, so that a highlight has room around what stays aligned. */
private fun Modifier.bleed(by: Dp) = layout { measurable, constraints ->
    val width = constraints.maxWidth
    val placed = measurable.measure(constraints.copy(minWidth = width + 2 * by.roundToPx(), maxWidth = width + 2 * by.roundToPx()))
    layout(width, placed.height) { placed.place(-by.roundToPx(), 0) }
}

@Composable
private fun LinkRow(l: Link, model: Model, title: String?, item: Item?, now: Long, onOpen: () -> Unit) = Column {
    val works = l.works(now)
    val subject = l.subject(title, model.shares::item)
    var menu by remember { mutableStateOf(false) }
    var stopping by remember { mutableStateOf(false) }
    val copied = rememberCopied()
    Row(
        Modifier.bleed(RowBleed).clip(MaterialTheme.shapes.small)
            .clickable(works, onClick = onOpen)
            .padding(horizontal = RowBleed, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val access = Access.of(l.scope)
        val whole = l.items == item?.let { listOf(it.id) }
        SubjectRow(
            if (whole) access.icon else subject.icon,
            if (whole) access.label else subject.title,
            if (works) listOfNotNull(l.label, access.label.takeIf { !whole }, l.lasts(now)).joinToString(" · ") else "Expired",
            Modifier.weight(1f).alpha(if (works) 1f else 0.5f),
        )
        if (works) {
            IconButton(
                onClick = {
                    model.platform.copyText(l.url)
                    copied.show()
                },
            ) { Icon(if (copied.showing) Icons.Outlined.Check else Icons.Outlined.ContentCopy, "Copy link", Modifier.size(20.dp)) }
        }
        Box(Modifier.offset(x = 12.dp)) {
            IconButton(onClick = { menu = true }, enabled = l.token !in model.shares.stopping) { Icon(Icons.Outlined.MoreVert, "More") }
            DropdownMenu(
                menu,
                { menu = false },
                shape = MaterialTheme.shapes.small,
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            ) {
                DropdownMenuItem(
                    text = { Text(if (works) "Stop sharing" else "Remove", color = MaterialTheme.colorScheme.error) },
                    leadingIcon = { Icon(Icons.Outlined.LinkOff, null, tint = MaterialTheme.colorScheme.error) },
                    onClick = {
                        menu = false
                        if (works) stopping = true else model.shares.stop(l, quietly = true)
                    },
                )
            }
        }
    }
    if (stopping) {
        Confirm(
            "Stop sharing “${subject.title.trim('“', '”')}”?",
            "The link stops working for everyone.",
            "Stop",
            onDismiss = { stopping = false },
            onConfirm = { model.shares.stop(l) },
        )
    }
}

/** The time, kept right as each of [links] expires. */
@Composable
internal fun rememberNow(links: List<Link>): Long {
    var now by remember { mutableLongStateOf(now()) }
    LaunchedEffect(links, now) {
        val next = links.mapNotNull { it.expires }.filter { it > now }.minOrNull() ?: return@LaunchedEffect
        delay(next - now() + 1)
        now = now()
    }
    return now
}

/** Says for a moment that something was copied. */
internal class Copied {
    private var times by mutableIntStateOf(0)
    var showing by mutableStateOf(false)
        private set

    fun show() {
        times++
        showing = true
    }

    @Composable
    fun Fading() {
        LaunchedEffect(times) {
            delay(COPIED_MILLIS)
            showing = false
        }
    }
}

private const val COPIED_MILLIS = 1500L

@Composable
internal fun rememberCopied(): Copied = remember { Copied() }.also { it.Fading() }

/** What went wrong, announced by screen readers as it appears; nothing when [text] is null. */
@Composable
internal fun ShareProblem(text: String?) {
    if (text == null) return
    Text(
        text,
        Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.error,
        style = MaterialTheme.typography.bodyMedium,
    )
}

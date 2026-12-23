// The links a realm or item is shared by now, each with what can be done about it.
package realm.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import realm.Access
import realm.Item
import realm.Link
import realm.Loaded
import realm.Model
import realm.value

/** The links to the realm called [title] and what's in it, or only those that share [item]. */
@Composable
internal fun ColumnScope.LinkList(model: Model, title: String?, item: Item?, onOpen: (Link) -> Unit) {
    val shares = model.shares
    val state = shares.links.state
    val now = rememberNow(state.value.orEmpty())
    Problem(shares.problem)
    if (shares.stopped != null) {
        Spacer(Modifier.height(12.dp))
        News("Stopped. That link no longer works.")
    }
    Spacer(Modifier.height(20.dp))
    Text("Shared now", style = MaterialTheme.typography.labelLarge)
    if (state == Loaded.Unknown && !shares.links.refreshing) {
        InlineButton("Try again", shares::refresh)
        return
    }
    Loading(state, skeleton = { Column { repeat(2) { LinkSkeleton() } } }) { all ->
        val (live, ended) = all.filter { item == null || it.items?.contains(item.id) == true }.partition { it.works(now) }
        Column {
            if (live.isEmpty()) {
                Spacer(Modifier.height(4.dp))
                Muted(
                    "No links${if (item == null) "" else " to this"} yet. The ones you make show up here, and you can stop them any time.",
                )
            }
            live.sortedBy { it.items != null }.forEach { l -> key(l.token) { LiveLink(l, model, title, now) { onOpen(l) } } }
            if (ended.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("No longer working", style = MaterialTheme.typography.labelLarge)
                ended.forEach { l -> key(l.token) { EndedLink(l, model, title, now) } }
            }
        }
    }
}

private val TextStart = 52.dp

@Composable
private fun LiveLink(l: Link, model: Model, title: String?, now: Long, onOpen: () -> Unit) {
    val subject = l.subject(title, model.shares::item)
    val detail = listOfNotNull(l.label, Access.of(l.scope).label, until(l.expires, now, model.platform), l.usesLeft()).joinToString(" · ")
    Column {
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                .clickable(onClickLabel = "Details", role = Role.Button, onClick = onOpen)
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Changing(subject.title to detail, Modifier.weight(1f)) { (_, detail) -> SubjectRow(subject, detail = detail) }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(Modifier.padding(start = TextStart)) {
            val copied = rememberCopied()
            TextButton(
                onClick = {
                    model.platform.copyText(l.url)
                    copied.show()
                },
                Modifier.alignStart(),
            ) { Text(if (copied.showing) "Link copied" else "Copy link") }
            StopSharing(model, l, subject)
        }
    }
}

@Composable
private fun EndedLink(l: Link, model: Model, title: String?, now: Long) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        SubjectRow(
            l.subject(title, model.shares::item),
            Modifier.weight(1f).alpha(0.6f),
            listOfNotNull(l.label, l.ended(now)).joinToString(" · "),
        )
        TextButton(
            onClick = { model.shares.stop(l, quietly = true) },
            enabled = l.token !in model.shares.stopping,
        ) { Text("Remove") }
    }
}

@Composable
private fun LinkSkeleton() {
    Column {
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.width(TextStart).height(40.dp))
            Column(Modifier.weight(1f)) {
                SkeletonLine(0.5f, style = MaterialTheme.typography.bodyLarge)
                SkeletonLine(0.7f, style = MaterialTheme.typography.bodySmall)
            }
        }
        Box(Modifier.padding(start = TextStart)) { InlineButtonSkeleton(0.4f) }
    }
}

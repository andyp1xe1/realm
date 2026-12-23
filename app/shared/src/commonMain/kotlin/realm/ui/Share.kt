// The share sheet: making a link to a realm or one item, and looking after the links there are.
package realm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import realm.Access
import realm.Item
import realm.Link
import realm.Loaded
import realm.Model
import realm.Space
import realm.value

/** Shares the realm called [title], or only [item] of it. */
@Composable
fun ShareDialog(model: Model, title: String, modifier: Modifier = Modifier, item: Item? = null, onDismiss: () -> Unit) =
    Sheet(onDismiss, modifier.padding(vertical = 16.dp)) { ShareSheet(model, onDismiss, title = title, item = item) }

/** The link the sheet shows, and how it came to. */
private class Shown(val link: Link, val how: How)

private enum class How { Made, Found, Picked }

/** The share sheet's content. With [initialUrl], it starts at the link with that address. */
@Composable
fun ShareSheet(
    model: Model,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    initialUrl: String? = null,
    title: String? = null,
    item: Item? = null,
) {
    if (!model.isOwner) {
        Column(modifier) {
            SheetHeader("Share", onClose)
            Scrolling { PassOn(model, model.shared, title) }
        }
        return
    }
    val shares = model.shares
    var asked by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        shares.refresh()
        asked = true
    }
    val links = shares.links.state
    val ready = item == null || links is Loaded.Known || (asked && !shares.links.refreshing)
    Column(modifier) {
        Loading(
            if (ready) Loaded.Known(Unit) else Loaded.Unknown,
            skeleton = {
                Column {
                    SheetHeader("Share", onClose)
                    Spinner(FormRoom)
                }
            },
        ) {
            var shown by remember {
                val known = links.value.orEmpty()
                val first = known.firstOrNull { it.url == initialUrl }?.let { Shown(it, How.Picked) }
                mutableStateOf(first ?: item?.let { shares.linkTo(it, now()) }?.let { Shown(it, How.Found) })
            }
            LaunchedEffect(shares.stopped) { if (shown?.link?.token == shares.stopped) shown = null }
            val current = shown?.takeUnless { it.link.token == shares.stopped }
            val back = { shown = null }
            Steps(current, step = { it?.link?.token }) { s ->
                Column {
                    if (s == null) {
                        SheetHeader("Share", onClose)
                        Scrolling {
                            ShareForm(model, Subject(title, item?.let { 1 }, item), item) { shown = Shown(it, How.Made) }
                            LinkList(model, title, item) { shown = Shown(it, How.Picked) }
                        }
                    } else {
                        SheetHeader("Share link", onClose, onBack = back)
                        Scrolling {
                            LinkDetails(
                                model,
                                s.link,
                                title,
                                news = when (s.how) {
                                    How.Made -> "Link copied. Paste it into a message to send it."
                                    How.Found -> "You're already sharing this. Here's the link."
                                    How.Picked -> null
                                },
                                onNew = back,
                            )
                        }
                    }
                }
            }
        }
    }
}

private val FormRoom = 300.dp

@Composable
private fun SheetHeader(title: String, onClose: () -> Unit, onBack: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            IconButton(onClick = onBack, Modifier.offset(x = (-12).dp)) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        }
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        IconButton(onClick = onClose, Modifier.offset(x = 12.dp)) { Icon(Icons.Outlined.Close, "Close") }
    }
}

@Composable
private fun ColumnScope.Scrolling(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), content = content)

/** What a link shares: an icon, its name and how much of the realm that is. */
@Composable
internal fun SubjectRow(subject: Subject, modifier: Modifier = Modifier, detail: String = subject.extent) {
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        SubjectTile(subject)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(subject.title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private fun fileIcon(kind: String?) = when (kind) {
    "image" -> Icons.Outlined.Image
    "audio" -> Icons.Outlined.MusicNote
    "video" -> Icons.Outlined.Movie
    else -> Icons.AutoMirrored.Outlined.InsertDriveFile
}

@Composable
private fun SubjectTile(subject: Subject) {
    Box(
        Modifier.size(40.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) {
        val tint = MaterialTheme.colorScheme.onPrimaryContainer
        val size = Modifier.size(20.dp)
        when {
            subject.count == null -> Icon(Icons.Outlined.Folder, null, size, tint)
            subject.first?.kind == "note" -> Icon(Icons.AutoMirrored.Outlined.Notes, null, size, tint)
            subject.first?.kind == "link" -> Icon(Icons.Outlined.Language, null, size, tint)
            else -> Icon(fileIcon(subject.first?.kind), null, size, tint)
        }
    }
}

@Composable
internal fun Muted(text: String, modifier: Modifier = Modifier, minLines: Int = 1) = Text(
    text,
    modifier,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    minLines = minLines,
)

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

/** What the server answers for a link that was stopped, expired or ran out of uses. */
private val GoneErrors = setOf("link not found or expired", "link used up")

/** Sends on the link [by] someone else gave; only its owner can make, change or stop one. */
@Composable
private fun ColumnScope.PassOn(model: Model, by: Space.Shared?, title: String?) {
    val info = by?.info
    val url = model.api.base
    val subject = Subject(info?.realm?.name ?: title, info?.items, info?.item)
    val link = Link("", info?.scope.orEmpty(), expires = info?.expires, maxUses = info?.usesLeft, url = url)
    val now = rememberNow(listOf(link))
    SubjectRow(subject)
    Spacer(Modifier.height(16.dp))
    if (!link.works(now) || by?.error in GoneErrors) {
        Text("This link has stopped working. Ask whoever sent it to you for a new one.", style = MaterialTheme.typography.bodyMedium)
        return
    }
    Text("Someone shared this with you. You can send the same link on.", style = MaterialTheme.typography.bodyMedium)
    if (info != null) {
        Spacer(Modifier.height(4.dp))
        Muted(subject.allows(Access.of(info.scope)))
        Muted(
            listOfNotNull(
                if (info.expires == null) "It works until its owner stops it." else "It works ${until(info.expires, now, model.platform)}.",
                info.usesLeft?.let { "It can be used $it more ${if (it == 1L) "time" else "times"}." },
            ).joinToString(" "),
        )
    }
    Problem(by?.error)
    Spacer(Modifier.height(16.dp))
    CopyLink(url, model)
    ForAgents(model, subject, url)
    Spacer(Modifier.height(12.dp))
    Muted("Only its owner can change this link or stop it.")
}

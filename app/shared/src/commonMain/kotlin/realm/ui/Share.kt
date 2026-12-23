// The share sheet: making a link to a realm or one item, and the links there are.
package realm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material.icons.automirrored.outlined.InsertDriveFile
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.AddLink
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import realm.Access
import realm.Item
import realm.Link
import realm.Model
import realm.Space

/** Shares the realm called [title], or only [item] of it. */
@Composable
fun ShareDialog(model: Model, title: String, modifier: Modifier = Modifier, item: Item? = null, onDismiss: () -> Unit) =
    Sheet(onDismiss, modifier.padding(vertical = 16.dp)) { ShareSheet(model, onDismiss, title = title, item = item) }

/** The share sheet's content. */
@Composable
fun ShareSheet(model: Model, onClose: () -> Unit, modifier: Modifier = Modifier, title: String? = null, item: Item? = null) {
    Column(modifier) {
        if (model.isOwner) {
            LaunchedEffect(Unit) { model.shares.refresh() }
            SheetHeader(Subject(title, item?.let { 1 }, item), onClose)
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                ShareForm(model, item)
                LinkList(model, title, item)
            }
        } else {
            PassOn(model, model.shared, title, onClose)
        }
    }
}

@Composable
private fun SheetHeader(subject: Subject, onClose: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (subject.count == null) {
            BarTitle(subject.title, Modifier.weight(1f), start = 0.dp)
        } else {
            Tile(subject.icon)
            Spacer(Modifier.width(12.dp))
            Text(
                subject.title,
                Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onClose, Modifier.offset(x = 12.dp)) { Icon(Icons.Outlined.Close, "Close") }
    }
}

/** How long a share link works; [seconds] is null until it's stopped. */
enum class Ttl(val label: String, val described: String, val seconds: Long?) {
    Hour("1h", "1 hour", 3600L),
    Day("1d", "1 day", 86_400L),
    Week("7d", "7 days", 604_800L),
    Month("30d", "30 days", 2_592_000L),
    Forever("∞", "No end", null),
}

internal val Access.icon: ImageVector
    get() = when (this) {
        Access.View -> Icons.Outlined.Visibility
        Access.Add -> Icons.Outlined.Add
        Access.Edit -> Icons.Outlined.Edit
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShareForm(model: Model, item: Item?) = Column {
    val scope = rememberCoroutineScope()
    var access by remember { mutableStateOf(Access.View) }
    var ttl by remember { mutableStateOf(Ttl.Day) }
    var busy by remember { mutableStateOf(false) }
    val copied = rememberCopied()

    if (item == null) {
        Segments(Access.entries, access, { it.label }) { access = it }
        Spacer(Modifier.height(12.dp))
    }
    Segments(Ttl.entries, ttl, { it.label }, described = { it.described }) { ttl = it }
    Spacer(Modifier.height(16.dp))
    Button(
        onClick = {
            busy = true
            scope.launch {
                model.shares.create(access, item, ttl.seconds, null)?.let {
                    model.platform.copyText(it.url)
                    copied.show()
                }
                busy = false
            }
        },
        enabled = !busy && !copied.showing,
        modifier = Modifier.fillMaxWidth().height(ControlHeight),
        shape = MaterialTheme.shapes.small,
    ) { CopyLabel(copied.showing, "Create link", Icons.Outlined.AddLink) }
    ShareProblem(model.shares.problem)
}

@Composable
private fun CopyLabel(copied: Boolean, label: String, icon: ImageVector) = Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(if (copied) Icons.Outlined.Check else icon, null, Modifier.size(18.dp))
    Spacer(Modifier.width(8.dp))
    Text(if (copied) "Copied" else label, Modifier.semantics { liveRegion = LiveRegionMode.Polite })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun <T> Segments(all: List<T>, chosen: T, label: (T) -> String, described: (T) -> String = label, onChoose: (T) -> Unit) =
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        all.forEachIndexed { i, it ->
            SegmentedButton(
                selected = it == chosen,
                onClick = { onChoose(it) },
                shape = SegmentedButtonDefaults.itemShape(i, all.size),
                modifier = Modifier.height(ControlHeight),
                colors = SegmentedButtonDefaults.colors(
                    activeContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    activeContentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                    inactiveContainerColor = Color.Transparent,
                ),
                contentPadding = PaddingValues(horizontal = 16.dp),
                icon = {},
            ) { Text(label(it), Modifier.semantics { contentDescription = described(it) }, maxLines = 1) }
        }
    }

/** A link by what tells it from the others, with [detail] under it. */
@Composable
internal fun SubjectRow(icon: ImageVector, title: String, detail: String, modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Tile(icon)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                detail,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

private fun fileIcon(kind: String?) = when (kind) {
    "note" -> Icons.AutoMirrored.Outlined.Notes
    "link" -> Icons.Outlined.Language
    "image" -> Icons.Outlined.Image
    "audio" -> Icons.Outlined.MusicNote
    "video" -> Icons.Outlined.Movie
    else -> Icons.AutoMirrored.Outlined.InsertDriveFile
}

internal val Subject.icon: ImageVector get() = fileIcon(first?.kind)

@Composable
private fun Tile(icon: ImageVector) {
    Box(
        Modifier.size(40.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, null, Modifier.size(20.dp), MaterialTheme.colorScheme.onPrimaryContainer) }
}

/** What the server answers for a link that was stopped, expired or ran out of uses. */
private val GoneErrors = setOf("link not found or expired", "link used up")

/** Sends on the link [by] someone else gave; only its owner can make, change or stop one. */
@Composable
private fun PassOn(model: Model, by: Space.Shared?, title: String?, onClose: () -> Unit) = Column {
    val info = by?.info
    val url = model.api.base
    val subject = Subject(info?.realm?.name ?: title, info?.items, info?.item)
    val link = Link("", info?.scope.orEmpty(), expires = info?.expires, maxUses = info?.usesLeft, url = url)
    val now = rememberNow(listOf(link))
    SheetHeader(subject, onClose)
    if (!link.works(now) || by?.error in GoneErrors) {
        Text("This link has stopped working.", color = MaterialTheme.colorScheme.error)
        return@Column
    }
    val copied = rememberCopied()
    Button(
        onClick = {
            model.platform.copyText(url)
            copied.show()
        },
        modifier = Modifier.fillMaxWidth().height(ControlHeight),
        shape = MaterialTheme.shapes.small,
    ) { CopyLabel(copied.showing, "Copy link", Icons.Outlined.ContentCopy) }
    if (info != null) {
        Text(
            "${Access.of(link.scope).label} · ${link.lasts(now)}",
            Modifier.fillMaxWidth().padding(top = 12.dp),
            textAlign = TextAlign.Center,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    ShareProblem(by?.error)
}

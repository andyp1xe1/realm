// The share sheet: making a link to a realm or one item, and the links there are.
package realm.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedContentTransitionScope.SlideDirection
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.launch
import realm.Access
import realm.Item
import realm.Link
import realm.LinkEnded
import realm.Model
import realm.Platform
import realm.Space

/** Shares the realm called [title], or only [item] of it. */
@Composable
fun ShareDialog(model: Model, title: String, modifier: Modifier = Modifier, item: Item? = null, onDismiss: () -> Unit) =
    Sheet(onDismiss, modifier.padding(vertical = 16.dp)) { ShareSheet(model, onDismiss, title = title, item = item) }

/** The share sheet's content. */
@Composable
fun ShareSheet(model: Model, onClose: () -> Unit, modifier: Modifier = Modifier, title: String? = null, item: Item? = null) {
    if (!model.isOwner) return Box(modifier) { PassOn(model, model.shared, title, onClose) }
    var chosen by remember { mutableStateOf<Link?>(null) }
    val now = rememberNow(listOfNotNull(chosen))
    val scroll = rememberScrollState()
    LaunchedEffect(Unit) { model.shares.refresh() }
    NavigationBackHandler(rememberNavigationEventState(NavigationEventInfo.None), isBackEnabled = chosen != null) { chosen = null }
    AnimatedContent(
        chosen?.takeIf { it.works(now) },
        modifier,
        transitionSpec = {
            val side = if (targetState != null) SlideDirection.Start else SlideDirection.End
            (fadeIn() + slideIntoContainer(side)) togetherWith (fadeOut() + slideOutOfContainer(side))
        },
    ) { link ->
        Column {
            if (link != null) {
                LinkPage(link, link.subject(title, model.shares::item), now, model.platform, onClose, onBack = { chosen = null })
            } else {
                SheetHeader(Subject(title, item?.let { 1 }, item), onClose)
                Column(Modifier.weight(1f, fill = false).verticalScroll(scroll)) {
                    ShareForm(model, item) { chosen = it }
                    ShareProblem(model.shares.problem)
                    LinkList(model, title, item) { chosen = it }
                }
            }
        }
    }
}

/** [link] to [subject], to copy in words for an agent or bare, and what it allows. */
@Composable
private fun LinkPage(link: Link, subject: Subject, now: Long, platform: Platform, onClose: () -> Unit, onBack: (() -> Unit)? = null) =
    Column {
        SheetHeader(subject, onClose, onBack)
        PageLabel("Share with your agent")
        CopyField(subject.prompt(link.url), platform)
        Row(Modifier.padding(vertical = 16.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
            HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
            Text("or", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            HorizontalDivider(Modifier.weight(1f), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        }
        CopyLink(link.url, platform)
        if (link.scope.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            Allowed(link, now)
        }
    }

/** What [link] allows and for how much longer, on one line. */
@Composable
private fun Allowed(link: Link, now: Long) = Row(verticalAlignment = Alignment.CenterVertically) {
    val quiet = MaterialTheme.colorScheme.onSurfaceVariant
    val given = Access.of(link.scope)
    Access.entries.filter { it == given || given == Access.Edit }.forEach {
        Icon(it.icon, it.label, Modifier.padding(end = 12.dp).size(20.dp), quiet)
    }
    Spacer(Modifier.weight(1f))
    Icon(Icons.Outlined.Schedule, "Time left", Modifier.size(18.dp), quiet)
    Spacer(Modifier.width(6.dp))
    Text(link.lasts(now), style = MaterialTheme.typography.labelLarge, color = quiet)
}

@Composable
private fun PageLabel(text: String) = Text(
    text,
    Modifier.padding(bottom = 8.dp),
    style = MaterialTheme.typography.labelLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
)

@Composable
private fun CopyLink(url: String, platform: Platform) {
    val copied = rememberCopied()
    Button(
        onClick = {
            platform.copyText(url)
            copied.show()
        },
        modifier = Modifier.fillMaxWidth().height(ControlHeight),
        shape = MaterialTheme.shapes.small,
    ) {
        Icon(if (copied.showing) Icons.Outlined.Check else Icons.Outlined.Link, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (copied.showing) "Copied" else "Copy link", Modifier.semantics { liveRegion = LiveRegionMode.Polite })
    }
}

@Composable
private fun SheetHeader(subject: Subject, onClose: () -> Unit, onBack: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) {
            Box(Modifier.width(36.dp)) {
                IconButton(onClick = onBack, Modifier.requiredSize(48.dp).offset(x = (-6).dp)) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                }
            }
        }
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
private fun ShareForm(model: Model, item: Item?, onMake: (Link) -> Unit) = Column {
    val scope = rememberCoroutineScope()
    var access by remember { mutableStateOf(Access.View) }
    var ttl by remember { mutableStateOf(Ttl.Day) }
    var busy by remember { mutableStateOf(false) }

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
                model.shares.create(access, item, ttl.seconds, null)?.let(onMake)
                busy = false
            }
        },
        enabled = !busy,
        modifier = Modifier.fillMaxWidth().height(ControlHeight),
        shape = MaterialTheme.shapes.small,
    ) {
        Icon(Icons.Outlined.AddLink, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Create link")
    }
}

/** [text] with a copy icon beside it; pressing anywhere on it copies it. */
@Composable
private fun CopyField(text: String, platform: Platform) {
    val copied = rememberCopied()
    Surface(
        onClick = {
            platform.copyText(text)
            copied.show()
        },
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Row(Modifier.heightIn(min = 64.dp).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace))
            Spacer(Modifier.width(16.dp))
            Icon(
                if (copied.showing) Icons.Outlined.Check else Icons.Outlined.ContentCopy,
                if (copied.showing) "Copied" else "Copy",
                Modifier.size(20.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
    }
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

/** Sends on the link [by] someone else gave; only its owner can make, change or stop one. */
@Composable
private fun PassOn(model: Model, by: Space.Shared?, title: String?, onClose: () -> Unit) = Column {
    val info = by?.info
    val url = model.api.base
    val subject = Subject(info?.realm?.name ?: title, info?.items, info?.item)
    val link = Link("", info?.scope.orEmpty(), expires = info?.expires, maxUses = info?.usesLeft, url = url)
    val now = rememberNow(listOf(link))
    if (!link.works(now) || by?.error in LinkEnded) {
        SheetHeader(subject, onClose)
        Text("This link has stopped working.", color = MaterialTheme.colorScheme.error)
        return@Column
    }
    LinkPage(link, subject, now, model.platform, onClose)
    ShareProblem(by?.error)
}

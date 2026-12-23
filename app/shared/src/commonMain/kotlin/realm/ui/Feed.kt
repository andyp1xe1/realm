package realm.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import realm.Attachment
import realm.Item
import realm.Model
import realm.Platform
import realm.Row

@Composable
fun Feed(model: Model, modifier: Modifier = Modifier, bottomPadding: Dp = 0.dp, onShare: () -> Unit = {}) {
    val state = model.listState
    val platform = model.platform

    val nearTop by remember {
        derivedStateOf {
            val info = state.layoutInfo
            info.totalItemsCount > 0 && (info.visibleItemsInfo.lastOrNull()?.index ?: 0) >= info.totalItemsCount - 6
        }
    }
    Viewer(model)

    LaunchedEffect(nearTop, model.items.size) { if (nearTop) model.loadMore() }

    val newest = model.items.firstOrNull()?.id
    LaunchedEffect(newest, model.pending.size) {
        if (state.firstVisibleItemIndex < 4) state.animateScrollToItem(0)
    }

    if (model.items.isEmpty() && model.pending.isEmpty() && model.loaded) {
        Box(modifier.fillMaxSize().padding(bottom = bottomPadding), contentAlignment = Alignment.Center) {
            when {
                !model.canRead -> Text("This link can only add things. Dump away.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                model.filtering -> Text("Nothing matches.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                else -> EmptyRealm(onShare = onShare)
            }
        }
        return
    }

    LazyColumn(
        modifier.fillMaxSize(),
        state = state,
        reverseLayout = true,
        contentPadding = PaddingValues(bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.Bottom),
    ) {
        item { Spacer(Modifier.height(8.dp)) }
        val rows = model.rows
        items(rows.size, key = { rows[it].key }) { i ->
            when (val row = rows[i]) {
                is Row.Sending -> Box(Modifier.fadeInOnce(model, row.key)) { PendingRow(row.pending, model) }

                is Row.Posted -> {
                    val older = (rows.getOrNull(i + 1) as? Row.Posted)?.item
                    val day = platform.formatDay(row.item.created)
                    Column(Modifier.fadeInOnce(model, row.key)) {
                        if (older == null || platform.formatDay(older.created) != day) DayHeader(day)
                        ItemRow(row.item, model)
                    }
                }
            }
        }
    }
}

private fun isInlineImage(item: Item) = item.kind == "image" && (item.size ?: 0) <= Model.MAX_INLINE_IMAGE

private fun metaText(item: Item, platform: Platform) = buildString {
    append(platform.formatTime(item.created))
    item.src?.takeIf { it != platform.name }?.let { append(" · ").append(it) }
}

/** What's going on with [a], one of [model]'s; without a model, only its [image]. */
private fun lookOf(a: Attachment.Posted, image: ImageBitmap?, model: Model?) = Look(
    image,
    coming = model == null || (model.attachments.streams && isInlineImage(a.item)),
    playback = model?.attachments?.playback(a),
    player = model?.platform?.player,
    moving = model?.attachments?.opening(a),
)

/** Without [model], as in a tab's tile, it's a still picture of the item. */
@Composable
private fun ItemBody(item: Item, image: ImageBitmap?, model: Model? = null, onShowAll: () -> Unit = {}) {
    when {
        item.name != null -> Framed(item.text) {
            val a = Attachment.Posted(item)
            FileBody(a, lookOf(a, image, model))
        }

        item.kind == "link" && item.text?.let(URL::matches) == true -> Row(verticalAlignment = Alignment.CenterVertically) {
            NoteContent(item.text.orEmpty(), Modifier.weight(1f, fill = false))
            Icon(
                Icons.AutoMirrored.Filled.OpenInNew,
                null,
                Modifier.padding(end = 14.dp).size(18.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        else -> Column {
            NoteContent(item.text.orEmpty())
            if (item.text.orEmpty().isLong) InlineButton("Show all", onClick = onShowAll, Modifier.padding(start = 4.dp, bottom = 4.dp))
        }
    }
}

/** Whether the feed may cut a note this long short. */
private val String.isLong get() = length > 800 || count { it == '\n' } > 20

/** The feed as a still picture, oldest first, for tab tiles to shrink. */
@Composable
fun FeedPicture(items: List<Item>, platform: Platform, image: (Item) -> ImageBitmap?, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        var day: String? = null
        for (item in items.asReversed()) {
            val d = platform.formatDay(item.created)
            if (d != day) DayHeader(d)
            day = d
            Column(Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 2.dp).padding(end = MoreWidth)) {
                Bubble { ItemBody(item, image(item)) }
                Meta(metaText(item, platform))
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Modifier.fadeInOnce(model: Model, key: String): Modifier {
    val alpha = remember(key) { Animatable(if (model.firstShown(key)) 0f else 1f) }
    LaunchedEffect(key) { alpha.animateTo(1f, tween(ARRIVE_MILLIS)) }
    return graphicsLayer { this.alpha = alpha.value }
}

@Composable
private fun DayHeader(day: String) {
    Box(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), contentAlignment = Alignment.Center) {
        Text(
            day,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.clip(
                CircleShape,
            ).background(MaterialTheme.colorScheme.surfaceContainer).padding(horizontal = 10.dp, vertical = 3.dp),
        )
    }
}

@Composable
internal fun Bubble(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = modifier.widthIn(max = 560.dp),
        content = content,
    )
}

/** What every file's bubble shares: its [body], then its caption. */
@Composable
internal fun Framed(caption: String?, body: @Composable () -> Unit) {
    Column {
        body()
        if (!caption.isNullOrBlank()) {
            Spacer(Modifier.height(10.dp))
            Box(Modifier.widthIn(max = 340.dp)) { Caption(caption) }
        }
    }
}

@Composable
internal fun Meta(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)) {
    Row(Modifier.padding(start = 8.dp, top = 2.dp, bottom = 4.dp).heightIn(min = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelSmall, color = color)
    }
}

/** Room beside a bubble for its menu button, which tiles leave free too, so text breaks alike in both. */
private val MoreWidth = 48.dp

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ItemRow(item: Item, model: Model) {
    var menu by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf(false) }
    val files = model.attachments
    val uris = LocalUriHandler.current
    val file = if (item.name != null) remember(item) { Attachment.Posted(item) } else null
    val url = item.text?.takeIf { file == null && URL.matches(it) }
    val tap: () -> Unit = {
        when {
            file != null -> files.activate(file)
            url != null -> if (runCatching { uris.openUri(url) }.isFailure) model.message = "No app can open this link"
            item.text.orEmpty().isLong -> viewing = true
            else -> menu = true
        }
    }
    val label = when {
        file != null -> tapLabel(file, files.playback(file))
        url != null -> "Open link"
        item.text.orEmpty().isLong -> "Show all"
        else -> "More"
    }

    Row(Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 2.dp)) {
        Column(Modifier.weight(1f, fill = false)) {
            Box {
                Bubble(
                    Modifier
                        .clip(MaterialTheme.shapes.medium)
                        .pointerInput(item.id) {
                            awaitPointerEventScope {
                                while (true) {
                                    val e = awaitPointerEvent(PointerEventPass.Initial)
                                    if (e.type == PointerEventType.Press && e.buttons.isSecondaryPressed) {
                                        e.changes.forEach { it.consume() }
                                        menu = true
                                    }
                                }
                            }
                        }
                        .combinedClickable(onClickLabel = label, onLongClickLabel = "More", onLongClick = { menu = true }, onClick = tap),
                ) {
                    if (isInlineImage(item)) LaunchedEffect(item.id) { model.loadImage(item) }
                    Changing(item) { ItemBody(it, model.image(it.id), model, onShowAll = { viewing = true }) }
                }
                ItemMenu(item, model, menu, onDismiss = { menu = false }, onView = { viewing = true })
            }
            Meta(metaText(item, model.platform))
        }
        IconButton(onClick = { menu = true }, Modifier.size(MoreWidth)) {
            Icon(
                Icons.Outlined.MoreVert,
                "More",
                Modifier.size(20.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        }
    }

    if (viewing) TextViewer(item.text.orEmpty(), onCopy = { model.copy(item) }) { viewing = false }
}

private val URL = Regex("""https?://[^\s<>"']+[^\s<>"'.,;:!?)\]]""")

@Composable
private fun linkify(text: String): AnnotatedString {
    val style = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.primary, textDecoration = TextDecoration.Underline))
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

@Composable
internal fun NoteContent(text: String, modifier: Modifier = Modifier) {
    Text(
        linkify(text),
        style = MaterialTheme.typography.bodyLarge,
        maxLines = 24,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(horizontal = 14.dp, vertical = 10.dp),
    )
}

@Composable
internal fun Caption(text: String?) {
    if (text.isNullOrBlank()) return
    Text(
        linkify(text),
        style = MaterialTheme.typography.bodyLarge,
        maxLines = 12,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp),
    )
}

@Composable
private fun TextViewer(text: String, onCopy: () -> Unit, onClose: () -> Unit) {
    Dialog(onDismissRequest = onClose) {
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surfaceContainer) {
            Column(Modifier.padding(20.dp)) {
                SelectionContainer(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                    Text(linkify(text), style = MaterialTheme.typography.bodyLarge)
                }
                Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onCopy) { Text("Copy") }
                    TextButton(onClick = onClose) { Text("Close") }
                }
            }
        }
    }
}

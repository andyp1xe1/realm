// The feed: its rows, newest at the bottom, and the card each is on.
package realm.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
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
    Autoplay(model)

    LaunchedEffect(nearTop, model.items.size) { if (nearTop) model.loadMore() }

    val newest = model.items.firstOrNull()?.id
    LaunchedEffect(newest, model.pending.size) {
        if (state.firstVisibleItemIndex < 4) state.animateScrollToItem(0)
    }

    if (model.items.isEmpty() && model.pending.isEmpty() && model.loaded) {
        Box(modifier.fillMaxSize().padding(bottom = bottomPadding), contentAlignment = Alignment.Center) {
            when {
                !model.canRead -> Text("Drop things here", color = MaterialTheme.colorScheme.onSurfaceVariant)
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

/** A note, with its time after it and its [tools] in the corner; still without a [press]. */
@Composable
internal fun NoteBody(
    text: String,
    press: Press?,
    tools: (@Composable (Corner) -> Unit)?,
    modifier: Modifier = Modifier,
    end: @Composable () -> Unit,
) {
    Box(modifier) {
        val corner = if (tools != null && press?.touch == true) NoteTools else 0.dp
        Words(text, 24, press, Modifier.padding(horizontal = 12.dp, vertical = 8.dp), corner, end)
        tools?.let { Box(Modifier.align(Alignment.TopEnd)) { it(Corner.Note) } }
    }
}

/** Room for the button in a note's corner. */
private val NoteTools = 24.dp

/** The feed as a still picture, oldest first, for tab tiles to shrink. */
@Composable
fun FeedPicture(items: List<Item>, platform: Platform, image: (Item) -> ImageBitmap?, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        var day: String? = null
        for (item in items.asReversed()) {
            val d = platform.formatDay(item.created)
            if (d != day) DayHeader(d)
            day = d
            Box(Modifier.rowOf()) { Bubble { Still(item, platform, image(item)) } }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun Still(item: Item, platform: Platform, image: ImageBitmap?) {
    val time = platform.formatTime(item.created)
    if (item.name == null) return NoteBody(item.text.orEmpty(), null, null) { Time(time) }
    val insides = platform.insides
    LaunchedEffect(item.id) { insides.look(item.id, read = null) }
    val look = Look(
        image ?: insides.frame(item.id),
        ratio = insides.ratio(item.id),
        inside = insides[item.id],
        caption = item.text,
        time = time,
    )
    FileBody(Attachment.Posted(item), look)
}

/** Where a row's card sits, the same in the feed and its tiles, so text breaks alike in both. */
private fun Modifier.rowOf() = fillMaxWidth().padding(start = PageGutter, end = PageGutter * 4, top = 3.dp, bottom = 3.dp)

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
private fun Bubble(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainer,
        contentColor = MaterialTheme.colorScheme.onSurface,
        modifier = modifier.widthIn(max = 480.dp),
        content = content,
    )
}

/**
 * One card of the feed. A tap opens the link it's on, or is [onTap], told whether its text is cut short; holding it, a right click, and ⋮ in its corner open its
 * [menu] where the finger or pointer is, as does a tap [onTap] has no use for. [content] draws it, given what to tell of presses on its text, and those corner
 * buttons, [share] among them when there is one. With a mouse, those that would cover something show only while it's over the card.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ItemCard(
    model: Model,
    label: String,
    onTap: (cut: Boolean) -> Boolean,
    menu: @Composable (open: Boolean, onDismiss: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
    share: (() -> Unit)? = null,
    content: @Composable (Press, @Composable (Corner) -> Unit) -> Unit,
) {
    val uris = LocalUriHandler.current
    val touch = model.platform.name != "desktop"
    val press = remember(model) {
        Press(touch) { url -> if (runCatching { uris.openUri(url) }.isFailure) model.message = "No app can open this link" }
    }
    val source = remember { MutableInteractionSource() }
    val hovered by source.collectIsHoveredAsState()
    var focused by remember { mutableStateOf(false) }
    var last by remember { mutableStateOf(Offset.Zero) }
    var opened by remember { mutableStateOf<Offset?>(null) }
    val shown by animateFloatAsState(if (touch || hovered || focused || opened != null) 1f else 0f, tween(120))

    Box(modifier.rowOf()) {
        Box(
            Modifier.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent(PointerEventPass.Initial)
                        if (e.type != PointerEventType.Press) continue
                        last = e.changes.first().position
                        press.link = null
                        if (e.buttons.isSecondaryPressed) {
                            e.changes.forEach { it.consume() }
                            opened = last
                        }
                    }
                }
            },
        ) {
            Bubble(
                Modifier.clip(MaterialTheme.shapes.medium).hoverable(source).onFocusChanged { focused = it.hasFocus }
                    .combinedClickable(
                        onClickLabel = label.ifEmpty { null },
                        onLongClickLabel = "More",
                        onLongClick = { opened = last },
                        onClick = {
                            val link = press.link
                            press.link = null
                            if (link != null) {
                                press.open(link)
                            } else if (!onTap(press.cut)) {
                                opened = last
                            }
                        },
                    ),
            ) {
                content(press) { corner ->
                    val covers = !touch && corner == Corner.Note
                    val backing = if (covers) Modifier.background(MaterialTheme.colorScheme.surfaceContainer, CircleShape) else Modifier
                    Row(Modifier.graphicsLayer { alpha = if (corner == Corner.Card) 1f else shown }.then(backing)) {
                        if (share != null) Tool(ShareIcon, "Share", corner == Corner.Picture, share)
                        Tool(Icons.Filled.MoreVert, "More", corner == Corner.Picture) { opened = last }
                    }
                }
            }
            Box(Modifier.offset { (opened ?: last).round() }) { menu(opened != null) { opened = null } }
        }
    }
}

@Composable
private fun ItemRow(item: Item, model: Model) {
    var viewing by remember { mutableStateOf(false) }
    val files = model.attachments
    val file = if (item.name != null) remember(item) { Attachment.Posted(item) } else null
    val image = model.image(item.id)
    if (file != null) {
        LaunchedEffect(item.id) { if (isInlineImage(item)) model.loadImage(item) else files.look(file) }
        LaunchedEffect(image) { image?.let { model.platform.insides.remember(item.id, it.width.toFloat() / it.height) } }
    }
    val time = model.platform.formatTime(item.created)
    val link = item.text?.takeIf { file == null && URL.matches(it) }
    ItemCard(
        model,
        label = if (file != null) {
            tapLabel(file, files.playback(file))
        } else if (link != null) {
            "Open"
        } else {
            ""
        },
        onTap = { cut ->
            when {
                file != null -> files.activate(file)
                cut -> viewing = true
                else -> return@ItemCard false
            }
            true
        },
        menu = { open, dismiss -> ItemMenu(item, model, open, dismiss) },
        share = if (file != null && model.isOwner) ({ model.sharingItem = item }) else null,
    ) { press, tools ->
        if (file == null) {
            Changing(item.text.orEmpty()) { NoteBody(it, press, tools) { Time(time) } }
        } else {
            val playback = files.playback(file)
            val opening = files.opening(file)
            val look = Look(
                image ?: files.frame(file),
                ratio = files.ratio(file),
                inside = files.inside(file),
                playback = playback,
                player = model.platform.player,
                preview = files.preview(file),
                previewer = model.platform.preview,
                moving = opening,
                problem = playback?.error,
                caption = item.text,
                time = time,
                press = press,
                onStop = { files.cancelOpening(file) },
                tools = tools,
            )
            FileBody(file, look)
        }
    }

    if (viewing) TextViewer(item.text.orEmpty(), onCopy = { model.copy(item) }) { viewing = false }
}

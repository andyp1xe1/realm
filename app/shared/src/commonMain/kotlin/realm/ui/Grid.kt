package realm.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.FileUpload
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import realm.Access
import realm.Home
import realm.Incoming
import realm.Item
import realm.Space

/** The tab overview: every realm and connected link as a tile, the current one outlined. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Grid(home: Home, modifier: Modifier = Modifier) {
    var adding by remember { mutableStateOf(false) }
    val spaces = home.spaces
    fun gridIndexOf(key: String?) = spaces.indexOfFirst { it.key == key }.takeIf { it >= 0 }?.plus(1)
    val grid = rememberLazyGridState(initialFirstVisibleItemIndex = gridIndexOf(home.openKey) ?: 0)
    LaunchedEffect(Unit) { home.refresh() }
    LaunchedEffect(grid) { snapshotFlow { grid.layoutInfo.visibleItemsInfo.map { it.key } }.collect(home::prefetch) }
    LaunchedEffect(home.fresh) {
        val key = home.fresh ?: return@LaunchedEffect
        gridIndexOf(key)?.let { grid.animateScrollToItem(it) }
    }

    Column(modifier.widthIn(max = PageWidth).fillMaxSize()) {
        Box(Modifier.fillMaxWidth().height(2.dp)) {
            if (home.loading) {
                Delayed {
                    LinearProgressIndicator(
                        Modifier.fillMaxWidth().height(2.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.Transparent,
                    )
                }
            }
        }
        home.incoming?.let { IncomingBanner(it) { home.incoming = null } }
        val page = LocalWindowInfo.current.containerDpSize.width.coerceAtMost(PageWidth)
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp),
            Modifier.fillMaxSize(),
            state = grid,
            contentPadding = PaddingValues(start = PageGutter, end = PageGutter, top = 8.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(PageGutter),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            item(key = "add") { AddTile(if (home.server != null) "New realm" else "Add a shared realm") { adding = true } }
            items(spaces, key = { it.key }) {
                Tile(
                    home,
                    it,
                    page,
                    current = it.key == home.openKey,
                    dimmed = home.incoming != null && !it.canWrite,
                    modifier = Modifier.animateItem(fadeInSpec = null, fadeOutSpec = tween(TILE_LEAVE_MILLIS)),
                )
            }
        }
    }

    if (adding) Sheet({ adding = false }) { AddSheet(home) { adding = false } }
}

@Composable
private fun IncomingBanner(incoming: Incoming, onCancel: () -> Unit) {
    val what = when (incoming) {
        is Incoming.Files -> if (incoming.files.size == 1) "this file" else "${incoming.files.size} files"
        is Incoming.Text -> "this text"
    }
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth().padding(start = PageGutter, end = PageGutter, top = 8.dp),
    ) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Pick a realm for $what", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = onCancel) { Text("Cancel") }
        }
    }
}

private const val TILE_ARRIVE_MILLIS = 300

private const val TILE_LEAVE_MILLIS = 220

private const val TILE_RATIO = 1f

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Tile(home: Home, space: Space, page: Dp, current: Boolean, dimmed: Boolean, modifier: Modifier = Modifier) {
    val arrive = remember(space.key) { Animatable(if (space.key == home.fresh) 0f else 1f) }
    LaunchedEffect(space.key) {
        if (arrive.value == 1f) return@LaunchedEffect
        arrive.animateTo(1f, tween(TILE_ARRIVE_MILLIS))
        if (home.fresh == space.key) home.open(space)
    }
    var menu by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var removing by remember { mutableStateOf(false) }

    Column(
        modifier.graphicsLayer {
            alpha = arrive.value * if (dimmed) 0.4f else 1f
            scaleX = 0.9f + 0.1f * arrive.value
            scaleY = scaleX
        },
    ) {
        Box {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.background,
                border = if (current) {
                    BorderStroke(
                        2.dp,
                        MaterialTheme.colorScheme.primary,
                    )
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(TILE_RATIO)
                    .tabBounds(space.key, MaterialTheme.shapes.large)
                    .clip(MaterialTheme.shapes.large)
                    .pointerInput(space.key) {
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
                    .combinedClickable(enabled = !dimmed, onClick = { home.open(space) }, onLongClick = { menu = true }),
            ) {
                Box {
                    TilePreview(home, space, page)
                    if (space is Space.Shared) SharedBadge(Modifier.align(Alignment.TopEnd).padding(8.dp))
                }
            }
            DropdownMenu(menu, onDismissRequest = { menu = false }, shape = MaterialTheme.shapes.small) {
                fun act(f: () -> Unit) = {
                    menu = false
                    f()
                }
                DropdownMenuItem(text = { Text("Open") }, onClick = act { home.open(space) })
                when (space) {
                    is Space.Own -> {
                        DropdownMenuItem(text = { Text("Rename") }, onClick = act { renaming = true })
                        DropdownMenuItem(text = {
                            Text("Delete", color = MaterialTheme.colorScheme.error)
                        }, onClick = act { deleting = true })
                    }

                    is Space.Shared -> {
                        DropdownMenuItem(
                            text = { Text("Copy link") },
                            onClick = act {
                                home.platform.copyText(space.url)
                                home.message =
                                    "Link copied"
                            },
                        )
                        DropdownMenuItem(text = {
                            Text("Remove", color = MaterialTheme.colorScheme.error)
                        }, onClick = act { removing = true })
                    }
                }
            }
        }
        Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(
                Modifier.weight(1f).clip(MaterialTheme.shapes.small)
                    .combinedClickable(enabled = !dimmed, onClick = { home.open(space) }, onLongClick = { menu = true })
                    .padding(vertical = 4.dp),
            ) {
                Changing(space.name) { name ->
                    Text(
                        name,
                        Modifier.padding(horizontal = 4.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Changing(details(home, space)) { details ->
                    Text(
                        details,
                        Modifier.padding(horizontal = 4.dp),
                        style = MaterialTheme.typography.labelSmall,
                        color = if (space is Space.Shared &&
                            space.error != null
                        ) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Outlined.MoreVert, "More", Modifier.size(20.dp), MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }

    if (space is Space.Own) {
        if (renaming) {
            Sheet({ renaming = false }) {
                NameSheet("Rename realm", space.realm.name, "Rename", onClose = { renaming = false }) { home.renameRealm(space.realm, it) }
            }
        }
        if (deleting) {
            Confirm(
                "Delete “${space.name}”?",
                "Everything in it goes, and every link to it stops working. This can't be undone.",
                "Delete",
                onDismiss = { deleting = false },
                onConfirm = { home.deleteRealm(space.realm) },
            )
        }
    }
    if (space is Space.Shared && removing) {
        Confirm(
            "Remove “${space.name}”?",
            "It leaves your tabs. The link itself keeps working, so you can add it again.",
            "Remove",
            onDismiss = { removing = false },
            onConfirm = { home.disconnect(space) },
        )
    }
}

private fun details(home: Home, space: Space): String = when (space) {
    is Space.Own -> {
        val n = space.realm.count
        listOfNotNull(
            if (n == 1L) "1 item" else "$n items",
            space.realm.updated?.let { home.platform.formatDay(it) },
        ).joinToString(" · ")
    }

    is Space.Shared -> space.error ?: space.info.let { info ->
        when {
            info == null -> "Shared"
            info.items == 1 -> "Shared · 1 item"
            info.items != null -> "Shared · ${info.items} items"
            else -> "Shared · ${Access.of(info.scope).label.lowercase()}"
        }
    }
}

@Composable
private fun SharedBadge(modifier: Modifier = Modifier) {
    Box(
        modifier.size(24.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest),
        contentAlignment = Alignment.Center,
    ) { Icon(Icons.Outlined.Link, "Shared with you", Modifier.size(14.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
}

@Composable
private fun TilePreview(home: Home, space: Space, page: Dp) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    val shared = space as? Space.Shared
    when {
        shared?.error != null -> Centered { Icon(Icons.Outlined.ErrorOutline, null, tint = MaterialTheme.colorScheme.error) }

        space.canWrite && !space.canRead -> Centered {
            Icon(Icons.Outlined.FileUpload, null, Modifier.size(28.dp), tint = muted)
            Spacer(Modifier.height(6.dp))
            Text("Drop things here", style = MaterialTheme.typography.labelSmall, color = muted)
        }

        else -> {
            val items = home.preview(space)
            LaunchedEffect(items) { items.filter { it.kind == "image" }.forEach { home.tiles.loadThumb(space, it) } }
            Changing(items to home.isEmpty(space)) { (shown, empty) -> Preview(home, space, page, shown, empty) }
        }
    }
}

@Composable
private fun Preview(home: Home, space: Space, page: Dp, items: List<Item>, empty: Boolean) {
    Miniature(page) {
        Column(Modifier.fillMaxSize()) {
            Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
                if (empty) EmptyRealm(Modifier.align(Alignment.Center), still = true)
                if (items.isNotEmpty()) {
                    FeedPicture(
                        items,
                        home.platform,
                        { home.image(space, it) },
                        Modifier.align(Alignment.BottomStart).fillMaxWidth().wrapContentHeight(Alignment.Bottom, unbounded = true),
                    )
                }
            }
            if (space.canWrite) {
                Box(
                    Modifier.fillMaxWidth().padding(8.dp).height(56.dp)
                        .clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainer),
                )
            }
        }
    }
}

@Composable
private fun Miniature(width: Dp, content: @Composable () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize().clipToBounds()) {
        val scale = maxWidth / width
        Box(
            Modifier
                .wrapContentSize(Alignment.TopStart, unbounded = true)
                .requiredSize(width, maxHeight / scale)
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    transformOrigin = TransformOrigin(0f, 0f)
                },
        ) { content() }
    }
}

@Composable
private fun Centered(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(12.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        content()
    }
}

@Composable
private fun AddTile(label: String, onClick: () -> Unit) {
    Column {
        Surface(
            onClick = onClick,
            shape = MaterialTheme.shapes.large,
            color = Color.Transparent,
            border = BorderStroke(1.5.dp, MaterialTheme.colorScheme.outline),
            modifier = Modifier.fillMaxWidth().aspectRatio(TILE_RATIO),
        ) {
            Centered { Icon(Icons.Outlined.Add, label, Modifier.size(28.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        Text(
            label,
            Modifier.fillMaxWidth().padding(top = 4.dp).clip(MaterialTheme.shapes.small).clickable(onClick = onClick)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

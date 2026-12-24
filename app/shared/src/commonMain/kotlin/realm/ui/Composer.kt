package realm.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.AttachFile
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Fullscreen
import androidx.compose.material.icons.outlined.FullscreenExit
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.PhotoCamera
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import realm.Attachment
import realm.Bitmaps
import realm.LocalFile
import realm.Model
import realm.humanSize
import kotlin.math.roundToInt

/** [Kept] is small because it was asked to be, however long the text. */
private enum class Mode { Compact, Kept, Auto, Manual }

/** For how long after sending the send button stays, spent, before the microphone takes its place, so a second tap starts no recording. */
private const val AFTER_SENDING = 600L

/** The composer's height with only the field in it, which the feed keeps free below it from the first frame. */
val ComposerHeight = 4.dp + 4.dp + ControlHeight + 4.dp + 8.dp

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Composer(model: Model, modifier: Modifier = Modifier, onCompactHeight: (Dp) -> Unit = {}, onOpen: (Float) -> Unit = {}) {
    val platform = model.platform
    val scope = rememberCoroutineScope()
    val focus = remember { FocusRequester() }
    val density = LocalDensity.current
    val writing = model.writing
    val value = writing.value
    val recording = model.voice.take
    var mode by remember { mutableStateOf(Mode.Compact) }
    var lines by remember { mutableIntStateOf(1) }
    val expanded = (mode == Mode.Auto || mode == Mode.Manual) && recording == null
    val desktop = platform.name == "desktop"
    val editing = model.editing
    val staged = model.staged

    var asked by remember { mutableIntStateOf(if (desktop) -1 else writing.asks) }
    LaunchedEffect(writing.asks) {
        if (writing.asks != asked) focus.requestFocus()
        asked = writing.asks
    }
    LaunchedEffect(value.text) {
        delay(DRAFT_KEPT_AFTER)
        writing.keep()
    }
    DisposableEffect(writing) { onDispose(writing::keep) }

    LaunchedEffect(lines, value.text.isEmpty()) {
        when {
            mode == Mode.Compact && lines >= 4 -> mode = Mode.Auto
            mode == Mode.Auto && (value.text.isEmpty() || lines <= 2) -> mode = Mode.Compact
            mode == Mode.Kept && value.text.isEmpty() -> mode = Mode.Compact
        }
    }

    fun collapse() {
        mode = Mode.Compact
    }

    LaunchedEffect(editing) { if (editing == null) collapse() }

    var sent by remember { mutableIntStateOf(0) }
    var spent by remember { mutableStateOf(false) }
    LaunchedEffect(sent) {
        delay(AFTER_SENDING)
        spent = false
    }

    fun send() {
        if (editing == null && value.text.isBlank() && staged.isEmpty()) return
        model.send(value.text)
        if (editing != null) return
        sent++
        spent = true
        collapse()
    }

    fun stage(files: List<LocalFile>) {
        if (files.isEmpty()) return
        model.stage(files)
        focus.requestFocus()
    }

    fun cancelEdit() {
        model.editing = null
    }

    fun record() {
        collapse()
        model.voice.start()
    }

    fun shrink() {
        mode = if (lines >= 4) Mode.Kept else Mode.Compact
    }

    fun review() = model.voice.finish { model.stage(listOf(it)) }

    NavigationBackHandler(
        rememberNavigationEventState(NavigationEventInfo.None),
        isBackEnabled = expanded || recording != null || editing != null,
    ) {
        when {
            recording != null -> review()
            expanded -> shrink()
            else -> cancelEdit()
        }
    }

    val canSend = editing != null || value.text.isNotBlank() || staged.isNotEmpty()
    val canAttach = editing == null

    @Composable
    fun AttachButtons() {
        if (!canAttach) return
        Row {
            Tool(Icons.Outlined.AttachFile, "Attach files", { scope.launch { stage(platform.pickFiles()) } })
            if (platform.canTakePhoto) {
                Tool(Icons.Outlined.PhotoCamera, "Take photo", { scope.launch { stage(listOfNotNull(platform.takePhoto())) } })
            }
        }
    }

    @Composable
    fun SendOrMic() {
        if (!canSend && !spent) {
            Tool(Icons.Outlined.Mic, "Record voice", ::record)
        } else {
            Box(Modifier.size(ToolWidth, ControlHeight), contentAlignment = Alignment.Center) {
                FilledIconButton(onClick = ::send, modifier = Modifier.size(38.dp), enabled = canSend) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Send", Modifier.size(18.dp))
                }
            }
        }
    }

    val grow by animateFloatAsState(if (expanded) 1f else 0f, tween(260, easing = FastOutSlowInEasing))
    var compactPx by remember { mutableIntStateOf(0) }
    val opening by rememberUpdatedState(onOpen)
    LaunchedEffect(Unit) { snapshotFlow { grow }.collect { opening(it) } }
    val editorShown = expanded || grow > 0f

    Column(
        modifier
            .onSizeChanged { if (!expanded && grow == 0f) onCompactHeight(with(density) { it.height.toDp() }) }
            .background(MaterialTheme.colorScheme.background)
            .then(
                if (editorShown) {
                    Modifier.layout { measurable, constraints ->
                        val h = (compactPx + (constraints.maxHeight - compactPx) * grow).roundToInt()
                        val p = measurable.measure(constraints.copy(minHeight = h, maxHeight = h))
                        layout(p.width, h) { p.place(0, 0) }
                    }
                } else {
                    Modifier.growUpward().onSizeChanged { compactPx = it.height }
                },
            )
            .fillMaxWidth()
            .padding(start = 8.dp, end = 8.dp, bottom = 8.dp, top = 4.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        if (editing != null && !editorShown) {
            Row(Modifier.fillMaxWidth().padding(start = 12.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Edit, null, Modifier.size(16.dp), tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(8.dp))
                EditingLabel(editing.name, Modifier.weight(1f))
                IconButton(onClick = ::cancelEdit, Modifier.size(28.dp)) {
                    Icon(Icons.Outlined.Close, "Cancel edit", Modifier.size(16.dp))
                }
            }
        }

        Surface(
            shape = MaterialTheme.shapes.large,
            color = MaterialTheme.colorScheme.surfaceContainer,
            modifier = if (editorShown) Modifier.weight(1f).fillMaxWidth() else Modifier,
        ) {
            if (recording != null) {
                RecordingPanel(
                    recording,
                    onCancel = model.voice::cancel,
                    onReview = ::review,
                    onSend = { model.voice.finish { model.sendFiles(listOf(it)) } },
                )
            } else {
                Column(Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    if (!editorShown && staged.isNotEmpty()) Tray(model)
                    Row(
                        if (editorShown) Modifier.weight(1f) else Modifier,
                        verticalAlignment = Alignment.Bottom,
                    ) {
                        if (!editorShown) AttachButtons()
                        Field(
                            value = value,
                            onValueChange = { writing.value = it },
                            placeholder = when {
                                staged.isNotEmpty() -> "Add a caption…"
                                editorShown -> "Write something…"
                                else -> "Dump something…"
                            },
                            maxLines = if (editorShown) Int.MAX_VALUE else 10,
                            alignTop = editorShown,
                            onLines = { lines = it },
                            modifier = Modifier
                                .weight(1f)
                                .then(if (editorShown) Modifier.fillMaxHeight() else Modifier)
                                .padding(horizontal = 4.dp)
                                .focusRequester(focus)
                                .onPreviewKeyEvent { e ->
                                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    val mod = e.isCtrlPressed || e.isMetaPressed
                                    when {
                                        e.key == Key.Enter && (mod || (desktop && !expanded && !e.isShiftPressed)) -> {
                                            send()
                                            true
                                        }

                                        e.key == Key.Escape && expanded -> {
                                            shrink()
                                            true
                                        }

                                        e.key == Key.Escape && editing != null -> {
                                            cancelEdit()
                                            true
                                        }

                                        e.key == Key.V && mod && canAttach -> {
                                            val files = platform.clipboardFiles()
                                            if (files.isNotEmpty()) {
                                                stage(files)
                                                true
                                            } else {
                                                false
                                            }
                                        }

                                        else -> false
                                    }
                                },
                        )
                        if (editorShown) {
                            Tool(Icons.Outlined.FullscreenExit, "Shrink composer", ::shrink, Modifier.align(Alignment.Top))
                        } else {
                            Tool(Icons.Outlined.Fullscreen, "Expand composer", {
                                mode = Mode.Manual
                                focus.requestFocus()
                            })
                            SendOrMic()
                        }
                    }
                    if (editorShown && staged.isNotEmpty()) Tray(model)
                    if (editorShown) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            AttachButtons()
                            if (editing != null) {
                                Tool(Icons.Outlined.Close, "Cancel edit", ::cancelEdit)
                                EditingLabel(editing.name, Modifier.weight(1f, fill = false))
                            }
                            Spacer(Modifier.weight(1f))
                            if (desktop) {
                                Text(
                                    "Ctrl+Enter to send",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(end = 8.dp),
                                )
                            }
                            SendOrMic()
                        }
                    }
                }
            }
        }
    }
}

/** Every button in the composer: half as much room on each side of its icon as the composer leaves round them all. */
private val ToolWidth = 40.dp

@Composable
private fun Tool(icon: ImageVector, name: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    IconButton(onClick, modifier.size(ToolWidth, ControlHeight)) { Icon(icon, name) }

@Composable
private fun EditingLabel(fileName: String?, modifier: Modifier = Modifier) {
    Text(
        "Editing" + (fileName?.let { " caption of $it" } ?: ""),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

private val TileSize = 64.dp

private const val DRAFT_KEPT_AFTER = 400L

/** How far past a tile's corner the area around its remove button reaches, so the tile keeps most of its own. */
private val RemoveReach = 8.dp

@Composable
private fun Tray(model: Model) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp),
    ) {
        items(model.staged, key = { it.hashCode() }) { f -> StagedTile(f, model) }
    }
}

@Composable
private fun StagedTile(file: LocalFile, model: Model) {
    val waiting = remember(file) { Attachment.Waiting(file) }
    val image by rememberPicture(file, model.platform, Bitmaps.THUMB)
    Column(Modifier.width(TileSize)) {
        Box(Modifier.size(TileSize)) {
            Box(
                Modifier.fillMaxSize().clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.primaryContainer)
                    .clickable(onClickLabel = tapLabel(waiting, null)) { model.attachments.activate(waiting) },
            ) { FileBody(waiting, Look(image, small = true)) }
            Box(
                Modifier.align(Alignment.TopEnd).offset(x = RemoveReach, y = -RemoveReach).size(36.dp).clip(CircleShape)
                    .clickable(onClickLabel = "Remove") { model.unstage(file) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    Modifier.size(20.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.55f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Close, "Remove ${file.name}", Modifier.size(13.dp), tint = Color.White)
                }
            }
        }
        Text(
            file.name,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp),
        )
        Text(
            humanSize(file.size.takeIf { it >= 0 }),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

private fun Modifier.growUpward() = animateContentSize(alignment = Alignment.BottomCenter) // grows: what you add to it

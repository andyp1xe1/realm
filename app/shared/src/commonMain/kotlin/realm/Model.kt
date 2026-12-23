package realm

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

enum class Filter(val label: String, val kinds: List<String>) {
    All("All", emptyList()),
    Notes("Notes", listOf("note")),
    Links("Links", listOf("link")),
    Images("Images", listOf("image")),
    Media("Audio & video", listOf("audio", "video")),
    Files("Files", listOf("file")),
}

/** Something on its way up: a note or a file, shown at the bottom of the feed until it lands. */
class Pending(val key: Int, val text: String?, val file: LocalFile?, val caption: String?) {
    var progress by mutableFloatStateOf(0f)
    var error by mutableStateOf<String?>(null)
    internal var job: Job? = null
}

/** A row of the feed: something on its way up, or an item. A row keeps its [key] as what was sent lands. */
sealed interface Row {
    val key: String

    class Sending(val pending: Pending) : Row {
        override val key get() = "p${pending.key}"
    }

    class Posted(val item: Item, override val key: String) : Row
}

/**
 * One realm's feed, through [api]. Without [loadImages], images download only when asked, as every
 * download spends a link's use. With [cache], it starts from the first page kept last time. [arrivedBy] is the
 * share link it's seen through, when it's someone else's. The draft is kept under [draftKey].
 */
class Model(
    val platform: Platform,
    private val scope: CoroutineScope,
    val api: Api,
    private val loadImages: Boolean = true,
    private val cache: FeedCache? = null,
    private val bitmaps: Bitmaps = Bitmaps(platform),
    draftKey: String? = null,
    private val arrivedBy: () -> Space.Shared? = { null },
) {
    private val kept = cache?.first()

    val items = mutableStateListOf<Item>().apply { kept?.let { addAll(it.items) } }

    /** The feed's scroll position, kept here so it survives a trip through the tab overview. */
    val listState = LazyListState()
    val pending = mutableStateListOf<Pending>()

    /** Files waiting in the composer for a caption and a tap on send. */
    val staged = mutableStateListOf<LocalFile>()

    /** The feed's files, and those waiting to join it. */
    val attachments = Attachments(platform, scope, api, streams = loadImages) { message = it }

    val voice = Voice(platform, scope) { message = it }

    val writing = Writing(platform.prefs, draftKey)

    /** The item being edited in the composer; null while writing something new. */
    var editing: Item?
        get() = writing.editing
        set(item) = if (item == null) writing.stopEditing() else writing.edit(item)

    /** An edit is on its way to the server. */
    var savingEdit by mutableStateOf(false)
        private set

    /** The realm's share links, for the owner. */
    val shares = ShareLinks(scope, api) { id -> items.firstOrNull { it.id == id } }
    val links get() = shares.links

    /** The share link this feed is seen through; null for the owner. */
    val shared: Space.Shared? get() = arrivedBy()

    var query by mutableStateOf("")
    var filter by mutableStateOf(Filter.All)
    var loading by mutableStateOf(false)
        private set

    /** The first page is known, from the server or kept from last time; until then an empty feed isn't known to be empty. */
    var loaded by mutableStateOf(kept != null)
        private set
    var message by mutableStateOf<String?>(null)

    /** The search field is open; it stays open through the overview. */
    var searching by mutableStateOf(false)

    /** The share sheet is up, for the whole realm. */
    var sharing by mutableStateOf(false)

    /** The item the share sheet is up for. */
    var sharingItem by mutableStateOf<Item?>(null)

    /** False when connected through a drop-only share link. */
    var canRead by mutableStateOf(true)
        private set

    val filtering get() = query.isNotBlank() || filter != Filter.All

    fun closeSearch() {
        searching = false
        query = ""
        filter = Filter.All
    }

    /** A realm just made: known to be empty without asking. */
    fun startEmpty() {
        loaded = true
    }

    /** Known to have nothing in it yet: the empty state shows. */
    val isEmpty get() = loaded && canRead && !filtering && items.isEmpty() && pending.isEmpty()

    private var next: String? = kept?.next
    private var since: Long? = kept?.since
    private var listJob: Job? = null

    private var asking: Pair<String, Filter>? = null

    private var fetchedAt: TimeSource.Monotonic.ValueTimeMark? = null
    private val uploads = Semaphore(1)
    private var pendingKeys = 0

    private val shown = kept?.items.orEmpty().mapTo(HashSet()) { it.id }
    private val landedAs = mutableMapOf<String, String>()

    /** The rows the feed shows, newest first: what's on its way up, then the items. */
    val rows: List<Row> get() = pending.asReversed().map(Row::Sending) + items.map { Row.Posted(it, landedAs[it.id] ?: it.id) }

    /** True the first time the feed shows the row with [key]; only new rows fade in. */
    fun firstShown(key: String): Boolean = shown.add(key)

    val isOwner get() = api.isOwner

    /** Whether things can be added here, as far as is known. */
    val canWrite get() = isOwner || shared?.info?.let { Access.of(it.scope) != Access.View } ?: true

    /** Why the first page couldn't be fetched, while there's nothing to show in its place. */
    var unreachable by mutableStateOf<String?>(null)
        private set

    /** Whether what's here can be edited and deleted, as far as is known. */
    val canChange get() = isOwner || shared?.info?.let { Access.of(it.scope) == Access.Edit } ?: true

    /**
     * Asks for the first page again, in place; only a page that differs is shown and kept. The same ask under
     * way is left to finish.
     */
    fun refresh() = refresh(quietly = false)

    private fun refresh(quietly: Boolean) {
        if (listJob?.isActive == true && asking == query to filter) return
        listJob?.cancel()
        asking = query to filter
        listJob = scope.launch {
            loading = !quietly
            try {
                val page = api.list(query, filter.kinds, limit = FeedCache.PAGE)
                if (items.toList() != page.items) {
                    items.clear()
                    items.addAll(page.items)
                }
                next = page.next
                since = page.since
                loaded = true
                unreachable = null
                fetchedAt = TimeSource.Monotonic.markNow()
                keep()
            } catch (e: CancellationException) {
                throw e
            } catch (e: ApiException) {
                if ("can't read" in (e.message ?: "")) {
                    canRead = false
                    loaded = true
                } else {
                    missed(e, quietly)
                }
            } catch (e: Exception) {
                missed(e, quietly)
            } finally {
                loading = false
            }
        }
    }

    private fun missed(e: Exception, quietly: Boolean) {
        if (!loaded) {
            unreachable = explain(e)
        } else if (!quietly) {
            fail(e)
        }
    }

    /** Fetches the first page ahead of opening, unless it was in the last minute or a search is up. */
    suspend fun prefetch() {
        if (filtering || fetchedAt?.let { it.elapsedNow() < 1.minutes } == true) return
        refresh()
        listJob?.join()
    }

    private fun keep() {
        if (!filtering && canRead) cache?.keepFirst(Page(items.toList(), next, since))
    }

    fun loadMore() {
        val before = next ?: return
        if (loading) return
        asking = null
        listJob = scope.launch {
            loading = true
            try {
                val page = api.list(query, filter.kinds, before = before)
                val known = items.mapTo(HashSet()) { it.id }
                items.addAll(page.items.filter { it.id !in known })
                next = page.next
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e)
            } finally {
                loading = false
            }
        }
    }

    /** Pulls in what was added since the server last said, as from other devices. */
    suspend fun poll() {
        if (filtering || loading || !canRead) return
        val from = since ?: return refresh(quietly = true)
        val page = try {
            api.list(since = from, limit = 100)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        val before = items.size
        page.items.forEach(::prepend)
        since = page.since ?: from
        if (items.size != before) keep()
    }

    private fun prepend(item: Item) {
        if (items.any { it.id == item.id }) return
        if (filtering) return
        val i = items.indexOfFirst { it.id < item.id }.let { if (it < 0) items.size else it }
        items.add(i, item)
    }

    fun send(text: String) {
        val edit = editing
        if (edit != null) {
            saveEdit(edit, text)
            return
        }
        if (staged.isNotEmpty()) {
            sendFiles(staged.toList(), text.takeIf { it.isNotBlank() })
            staged.clear()
            writing.clear()
            return
        }
        if (text.isBlank()) return
        writing.clear()
        enqueue(Pending(pendingKeys++, text, null, null))
    }

    fun stage(files: List<LocalFile>) {
        staged.addAll(files)
    }

    fun unstage(file: LocalFile) {
        if (staged.remove(file)) attachments.finished(file)
    }

    /** Puts files or text from outside in the composer, to be captioned or edited before sending. */
    fun receive(incoming: Incoming) {
        when (incoming) {
            is Incoming.Files -> {
                stage(incoming.files)
                incoming.caption?.let(writing::add)
            }

            is Incoming.Text -> writing.add(incoming.text)
        }
    }

    /** Sends [files] one after another, so they land in that order, the last with the [caption], under them all. */
    fun sendFiles(files: List<LocalFile>, caption: String? = null) {
        files.forEachIndexed { i, f -> enqueue(Pending(pendingKeys++, null, f, caption.takeIf { i == files.lastIndex })) }
    }

    fun retry(p: Pending) {
        pending.remove(p)
        enqueue(Pending(pendingKeys++, p.text, p.file, p.caption))
    }

    /** Drops something that failed, or stops it on its way up. */
    fun dismiss(p: Pending) {
        if (!pending.remove(p)) return
        val file = p.file ?: return
        val job = p.job?.takeIf { it.isActive } ?: return attachments.finished(file)
        scope.launch {
            job.cancelAndJoin()
            attachments.finished(file)
        }
    }

    private fun enqueue(p: Pending) {
        pending.add(p)
        p.job = scope.launch {
            try {
                val item = if (p.file == null) {
                    api.note(p.text!!)
                } else {
                    uploads.withPermit {
                        api.upload(p.file, p.caption) { f ->
                            val pct = (f * 100).toInt() / 100f
                            if (pct != p.progress) p.progress = pct
                        }
                    }
                }
                if (p.file != null && item.kind == "image") seedImage(item, p.file)
                p.file?.let {
                    platform.insides.landed(it, item.id)
                    attachments.finished(it)
                }
                landedAs[item.id] = Row.Sending(p).key
                Snapshot.withMutableSnapshot {
                    pending.remove(p)
                    prepend(item)
                }
                keep()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                p.error = e.message ?: "failed"
            }
        }
    }

    private suspend fun seedImage(item: Item, file: LocalFile) {
        if (file.size !in 1..MAX_INLINE_IMAGE) return
        val bmp = withContext(Dispatchers.IO) {
            runCatching { file.reader().use { it.readAll(file.size.toInt()) } }.getOrNull()?.let { bytes ->
                platform.cacheImage(api.cacheKey(item.id), bytes)
                platform.decodeImage(bytes, Bitmaps.FULL)
            }
        } ?: return
        bitmaps.put(api.cacheKey(item.id), Bitmaps.FULL, bmp)
    }

    /** Whether something is still on its way up. */
    val sending get() = pending.any { it.error == null }

    private fun saveEdit(item: Item, text: String) {
        if (savingEdit) return
        if (text.isBlank() && item.name == null) {
            message = "A note can't be empty. Delete it instead."
            return
        }
        savingEdit = true
        scope.launch {
            try {
                val updated = api.edit(item.id, text.trim())
                if (editing?.id == item.id) writing.stopEditing()
                val i = items.indexOfFirst { it.id == item.id }
                if (i >= 0) items[i] = updated
                keep()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fail(e)
            } finally {
                savingEdit = false
            }
        }
    }

    fun delete(item: Item) {
        val i = items.indexOf(item)
        items.remove(item)
        scope.launch {
            try {
                api.delete(item.id)
                shares.deleted(item.id)
                keep()
            } catch (e: Exception) {
                if (i >= 0) items.add(minOf(i, items.size), item)
                fail(e)
            }
        }
    }

    fun copy(item: Item) {
        item.text?.let {
            platform.copyText(it)
            message = "Copied"
        }
    }

    fun save(item: Item) = attachments.save(item)

    fun open(item: Item) = attachments.open(Attachment.Posted(item))

    fun image(id: String): ImageBitmap? = bitmaps[api.cacheKey(id), Bitmaps.FULL]

    suspend fun loadImage(item: Item) = bitmaps.load(api, item, Bitmaps.FULL, download = loadImages)

    private fun fail(e: Exception) {
        message = e.message ?: "Something went wrong"
    }

    companion object {
        const val MAX_INLINE_IMAGE = 15L * 1024 * 1024
    }
}

internal suspend fun imageBytes(platform: Platform, api: Api, id: String, download: Boolean = true): ByteArray? {
    val key = api.cacheKey(id)
    withContext(Dispatchers.IO) { platform.cachedImage(key) }?.let { return it }
    if (!download) return null
    val bytes = api.bytes(id)
    withContext(Dispatchers.IO) { platform.cacheImage(key, bytes) }
    return bytes
}

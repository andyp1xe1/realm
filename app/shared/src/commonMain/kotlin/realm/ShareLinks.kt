// One realm's share links as its owner sees them: which there are, what they share, making and stopping them.
package realm

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

/** What a share link lets people do; [scope] is the server's name for it. */
enum class Access(val scope: String, val label: String) {
    View("read", "Can view"),
    Add("drop", "Can add"),
    Edit("full", "Can edit"),
    ;

    companion object {
        /** The access [scope] gives; one this app doesn't know counts as the most. */
        fun of(scope: String): Access = entries.firstOrNull { it.scope == scope } ?: Edit
    }
}

/** The share links of the realm at [api]. [loaded] finds an item the feed already has. */
class ShareLinks(private val scope: CoroutineScope, private val api: Api, private val loaded: (String) -> Item?) {
    private val fetched = mutableStateMapOf<String, Item>()

    /** What last went wrong, in words, until something is tried again. */
    var problem by mutableStateOf<String?>(null)
        private set

    /** The token of the link last stopped here, until something else is tried. */
    var stopped by mutableStateOf<String?>(null)
        private set

    /** The tokens of links the server is being asked to stop. */
    var stopping by mutableStateOf(emptySet<String>())
        private set

    val links = Fetched<List<Link>>(scope, "Looking at the share links") { problem = "Couldn't look up the links. ${it.trimEnd('.')}." }

    /** The shared item with [id], once a refresh has found it. */
    fun item(id: String): Item? = loaded(id) ?: fetched[id]

    /** Fetches the links again, with the items they share, so both show at once. */
    fun refresh() {
        problem = null
        stopped = null
        links.refresh { api.links().also { fetchItems(it) } }
    }

    private suspend fun fetchItems(links: List<Link>) = coroutineScope {
        val gate = Semaphore(4)
        links.mapNotNull { it.items?.firstOrNull() }.distinct().filter { item(it) == null }.map { id ->
            async {
                try {
                    fetched[id] = gate.withPermit { api.item(id) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logFailure("Looking at a shared item", e)
                }
            }
        }.awaitAll()
    }

    /** The link to share [item] with again: it shares only that, still works at [now], isn't rationed, and lasts longest. */
    fun linkTo(item: Item, now: Long): Link? = links.state.value.orEmpty()
        .filter { it.items == listOf(item.id) && it.maxUses == null && it.works(now) }
        .maxByOrNull { it.expires ?: Long.MAX_VALUE }

    /**
     * Makes a link to [item], which can only be viewed, or to the whole realm; null when it fails, with [problem]
     * saying why. A null [ttlSeconds] lasts until stopped. It finishes even if the caller stops waiting.
     */
    suspend fun create(access: Access, item: Item?, ttlSeconds: Long?, label: String?): Link? = scope.async {
        attempt("Couldn't make the link") {
            val given = if (item == null) access else Access.View
            val link = api.createLink(given.scope, item?.let { listOf(it.id) }, ttlSeconds, label)
            if (links.state is Loaded.Known) links.update { listOf(link) + it } else refresh()
            link
        }
    }.await()

    /** Stops [link] working. It stays listed until the server has, and with [quietly] nothing is said of it. */
    fun stop(link: Link, quietly: Boolean = false) {
        if (link.token in stopping) return
        stopping += link.token
        scope.launch {
            attempt("Couldn't stop the link, so it still works") {
                try {
                    api.revoke(link.token)
                } catch (e: ApiException) {
                    if (e.status != 404) throw e
                }
                Snapshot.withMutableSnapshot {
                    links.update { all -> all.filterNot { it.token == link.token } }
                    if (!quietly) stopped = link.token
                }
            }
            stopping -= link.token
        }
    }

    /** [id] was deleted: links to only that are gone from the server too. */
    fun deleted(id: String) = links.update { all ->
        all.map { l -> if (l.items == null) l else l.copy(items = l.items!! - id) }.filterNot { it.items?.isEmpty() == true }
    }

    private suspend fun <T : Any> attempt(failure: String, block: suspend () -> T): T? {
        problem = null
        stopped = null
        return try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logFailure(failure, e)
            problem = "$failure. ${explain(e).trimEnd('.')}."
            null
        }
    }
}

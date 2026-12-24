// Everything around the app in one scenario, kept as the app restarts: what this device keeps, the version installed,
// the browser, Jo's Cloudflare account, GitHub's releases, and the server.
package realm.desktop.lab

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableStateSetOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ClipEntry
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.Url
import io.ktor.http.fullPath
import io.ktor.http.headersOf
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.io.IOException
import realm.AppVersion
import realm.Cloudflare
import realm.LocalFile
import realm.Prefs
import realm.R2NotEnabled
import realm.Semver
import realm.Source
import realm.desktop.Desk
import realm.desktop.FakeCloud
import realm.desktop.MapPrefs
import realm.json
import java.io.File
import java.net.URI
import java.nio.file.Files

/** Something that's wrong, and can be put right or wrong while the app runs. */
internal enum class Trouble(val words: String) {
    Offline("This device is offline"),
    GitHubLimited("GitHub limits this network"),
    UploadFails("Cloudflare refuses the worker upload"),
    DownloadFails("App downloads break off"),
    SlowToAnswer("A deployed worker takes 75 s to answer"),
    R2Off("R2 is off on the Cloudflare account"),
}

/** What the browser shows while the app waits on it, or was sent to. */
internal sealed interface Page {
    /** Cloudflare's consent screen, whose answer [reply] takes back to the app. */
    class Consent(val state: String, val reply: CompletableDeferred<Map<String, String>>) : Page

    class Site(val url: String) : Page
}

/** Something the app did outside itself: asked the network, or this device. */
internal data class Event(val kind: Kind, val what: String) {
    enum class Kind { Request, Device }
}

internal class World(
    val cloud: FakeCloud = FakeCloud(),
    installed: String = "0.2.0",
    releases: List<LabRelease> = NOTHING_NEW,
    troubles: Set<Trouble> = emptySet(),
    prefs: Prefs.() -> Unit = {},
    seed: NodeWorker.() -> Unit = {},
    friend: (NodeWorker.() -> Unit)? = null,
) : Desk(),
    AutoCloseable {
    private val scope = CoroutineScope(Wire.dispatcher)
    private val node = NodeWorker(seed)
    private val friends = friend?.let(::NodeWorker)
    val gitHub = FakeGitHub(releases)

    /** What's wrong now. */
    val troubles = mutableStateSetOf<Trouble>().apply { addAll(troubles) }

    /** What picking files gives. */
    var picks: suspend () -> List<LocalFile> = { emptyList() }

    var page by mutableStateOf<Page?>(null)
        private set

    /** What the app did outside itself, oldest first, except looking for new items every few seconds. */
    val events = mutableStateListOf<Event>()

    /** What someone sent this person, to paste. */
    var sent by mutableStateOf<String?>(null)

    var installed by mutableStateOf(checkNotNull(AppVersion.parse(installed)))
        private set

    /** Counts the app's restarts. */
    var run by mutableIntStateOf(0)
        private set

    private val home: File = Files.createTempDirectory("realm-lab").toFile()
    var platform by mutableStateOf(LabPlatform(this, MapPrefs().apply(prefs).map, emptyMap(), home))
        private set

    /** What the worker says while a slow one just deployed isn't up; null when there's none to say anything. */
    private var before: String? = null
    private var settling = false

    /** Starts the app again as version [to], from what the last run kept. */
    fun restart(to: Semver? = null) {
        if (to != null) installed = AppVersion(to)
        platform.quiet()
        platform = LabPlatform(this, platform.kept().toMap(), platform.stored(), home)
        run++
    }

    fun wrote(what: String) {
        events += Event(Event.Kind.Device, what)
    }

    suspend fun consent(url: String): Map<String, String> {
        val c = Page.Consent(Url(url).parameters["state"].orEmpty(), CompletableDeferred())
        page = c
        wrote("opened Cloudflare's login in the browser")
        try {
            return c.reply.await()
        } finally {
            if (page === c) page = null
        }
    }

    /** Agrees on Cloudflare's consent screen. */
    fun allow() = answer { mapOf("code" to "lab", "state" to it) }

    /** Turns it down there. */
    fun refuse() = answer { mapOf("error" to "access_denied", "error_description" to "The user denied the request", "state" to it) }

    private fun answer(reply: (state: String) -> Map<String, String>) {
        (page as? Page.Consent)?.let { it.reply.complete(reply(it.state)) }
    }

    /** Closes the browser's tab: a login waiting on it hears nothing. */
    fun closePage() {
        page = null
    }

    override suspend fun setClipEntry(clipEntry: ClipEntry?) {
        super.setClipEntry(clipEntry)
        wrote("copied from the screen")
    }

    override fun openUri(uri: String) {
        wrote("opened $uri")
        page = Page.Site(uri)
    }

    /** Whether the page shown is where R2 is turned on. */
    val onR2: Boolean get() = (page as? Page.Site)?.url == R2NotEnabled.URL

    suspend fun answer(scope: MockRequestHandleScope, req: HttpRequestData): HttpResponseData {
        val polls = "since" in req.url.parameters
        if (!polls) events += Event(Event.Kind.Request, "${req.method.value} ${req.url.host}${req.url.encodedPath}")
        if (Trouble.Offline in troubles) {
            delay(80)
            throw IOException("Network is unreachable")
        }
        return when (val host = req.url.host) {
            "github.com", "api.github.com" -> {
                delay(150)
                val until = Cloudflare.now() + LIMIT_SECONDS
                gitHub.answer(
                    scope,
                    req.url.encodedPath,
                    until.takeIf { Trouble.GitHubLimited in troubles },
                    Trouble.DownloadFails in troubles,
                )
            }

            "api.cloudflare.com", "dash.cloudflare.com" -> cloudflare(scope, req)

            FRIEND -> friends?.let { ask(it, scope, req) } ?: throw IOException("No such host: $host")

            else -> server(scope, req)
        }
    }

    private suspend fun cloudflare(scope: MockRequestHandleScope, req: HttpRequestData): HttpResponseData {
        cloud.r2 = Trouble.R2Off !in troubles
        cloud.uploadFails = Trouble.UploadFails in troubles
        val uploads = req.method == HttpMethod.Put && req.url.encodedPath.endsWith("/workers/scripts/realm")
        if (!uploads) return stand(scope, req)
        val new = gitHub.releases.filter { !it.isApp && it.protocol <= realm.Api.VERSION }.maxBy { it.version }
        cloud.build = "${new.version}"
        cloud.release = new.protocol
        val was = cloud.worker
        return stand(scope, req).also { if (cloud.worker != was && Trouble.SlowToAnswer in troubles) settle(was) }
    }

    private fun settle(was: String?) {
        before = was
        settling = true
        scope.launch {
            delay(SLOW_MILLIS)
            settling = false
        }
    }

    private suspend fun server(scope: MockRequestHandleScope, req: HttpRequestData): HttpResponseData {
        val path = req.url.encodedPath
        if (settling && before == null) throw IOException("No certificate yet")
        if (settling && path == "/api/info") return scope.json(checkNotNull(before))
        if (cloud.worker == null || path == "/api/info") return stand(scope, req)
        return ask(node, scope, req)
    }

    private suspend fun stand(scope: MockRequestHandleScope, req: HttpRequestData) = cloud.engine.config.requestHandlers.first()(scope, req)

    /** [source] as FFmpeg can reach it, which asks for files past [Wire]. */
    fun reachable(source: Source): Source {
        if (source !is Source.There) return source
        val worker = if (URI(source.url).host == FRIEND) checkNotNull(friends) else node
        val (url, owner) = worker.behind(source.url)
        return Source.There(url, source.streams) { source.auth()?.let { owner } }
    }

    private suspend fun ask(worker: NodeWorker, scope: MockRequestHandleScope, req: HttpRequestData): HttpResponseData {
        val headers = listOfNotNull(
            req.headers["X-Realm-Source"]?.let { "x-realm-source" to it },
            (req.body.contentType?.toString() ?: req.headers[HttpHeaders.ContentType])?.let { "content-type" to it },
        ).toMap()
        val owner = HttpHeaders.Authorization in req.headers
        val r = worker.ask("https://${req.url.host}", req.method.value, req.url.fullPath, headers, owner, req.body.toByteArray())
        return scope.respond(r.body, HttpStatusCode.fromValue(r.status), headersOf(HttpHeaders.ContentType, r.type))
    }

    init {
        if (friends != null) {
            this.scope.launch {
                friends.ready()
                sent = "https://$FRIEND${friends.link("read")}"
            }
        }
    }

    override fun close() {
        scope.cancel()
        platform.quiet()
        node.close()
        friends?.close()
        home.deleteRecursively()
    }

    companion object {
        /** Whose share links come from another server. */
        const val FRIEND = "realm.sam.workers.dev"

        /** How long GitHub limits this network for, each time it's asked while it does. */
        private const val LIMIT_SECONDS = 45L
        private const val SLOW_MILLIS = 75_000L

        /** GitHub with the app and the worker at what a scenario starts with. */
        val NOTHING_NEW = listOf(LabRelease("app/v0.2.0", 4), LabRelease("worker/v0.1.0", 4))
    }
}

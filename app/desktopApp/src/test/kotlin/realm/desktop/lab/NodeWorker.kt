// The real worker, run on Node with everything in memory, as the server behind the lab's app.
package realm.desktop.lab

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.IOException
import java.net.ServerSocket
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.net.http.HttpResponse.BodyHandlers
import java.util.concurrent.ConcurrentHashMap
import kotlin.concurrent.thread

/** The worker's process, on a [port] of its own. */
private class Server {
    val port = ServerSocket(0).use { it.localPort }
    val process: Process = try {
        ProcessBuilder("node", "--no-warnings", "test/serve.ts", "$port")
            .directory(File(System.getProperty("realm.worker", "../worker")))
            .redirectErrorStream(true)
            .start()
    } catch (e: IOException) {
        throw IllegalStateException("The lab runs the worker on Node, which isn't on the PATH. Start it inside nix-shell.", e)
    }

    init {
        running += process
    }

    companion object {
        private val running: MutableSet<Process> = ConcurrentHashMap.newKeySet()
        private var next: Server? = null

        init {
            Runtime.getRuntime().addShutdownHook(Thread { running.forEach { it.destroyForcibly() } })
        }

        /** One nobody has used, with the next started meanwhile. */
        @Synchronized
        fun take(): Server = (next ?: Server()).also { next = Server() }

        fun end(s: Server) {
            running -= s.process
            s.process.destroyForcibly()
        }
    }
}

/** A server of its own, filled by [seed] before it answers anyone. */
internal class NodeWorker(seed: NodeWorker.() -> Unit = {}) : AutoCloseable {
    private val server = Server.take()
    private val port get() = server.port
    private val ready = CompletableDeferred<Unit>()

    init {
        thread(isDaemon = true, name = "lab-worker-$port") {
            val out = server.process.inputStream.bufferedReader()
            try {
                val said = out.readLine() ?: throw IOException("the worker didn't start")
                if ("realm dev server" !in said) throw IOException(said + "\n" + out.readText())
                seed()
                ready.complete(Unit)
            } catch (e: Exception) {
                ready.completeExceptionally(e)
            }
            runCatching { out.forEachLine { } }
        }
    }

    /** Waits until [seed] is done. */
    suspend fun ready() = ready.await()

    /** Sends a request to [path], as the owner if [owner], and gives the reply with its own address in it as [origin]. */
    suspend fun ask(origin: String, method: String, path: String, headers: Map<String, String>, owner: Boolean, body: ByteArray): Reply {
        ready()
        return withContext(Dispatchers.IO) {
            val r = send(method, path, if (owner) headers + OWNER else headers, body)
            val type = r.headers().firstValue("content-type").orElse("application/octet-stream")
            val text = type.startsWith("application/json") || type.startsWith("text/")
            Reply(r.statusCode(), type, if (text) r.body().decodeToString().replace(base, origin).toByteArray() else r.body())
        }
    }

    /** Where what the app knows as [url] really is, and the header the owner is let in with. */
    fun behind(url: String): Pair<String, String> = base + URI(url).rawPath to OWNER.second

    class Reply(val status: Int, val type: String, val body: ByteArray)

    private val base get() = "http://localhost:$port"

    private fun send(method: String, path: String, headers: Map<String, String>, body: ByteArray): HttpResponse<ByteArray> {
        val req = HttpRequest.newBuilder(URI("$base$path")).method(method, HttpRequest.BodyPublishers.ofByteArray(body))
        headers.forEach { (k, v) -> req.header(k, v) }
        return http.send(req.build(), BodyHandlers.ofByteArray())
    }

    private fun made(method: String, path: String, type: String, body: ByteArray, src: String): String {
        val r = send(method, path, mapOf(OWNER, "content-type" to type, "x-realm-source" to src), body)
        val text = r.body().decodeToString()
        check(r.statusCode() in 200..299) { "seeding $path: HTTP ${r.statusCode()} $text" }
        return text
    }

    private fun field(json: String, name: String) = Json.parseToJsonElement(json).jsonObject.getValue(name).jsonPrimitive.content

    /** Makes a realm and gives its id. */
    fun realm(name: String): String =
        field(made("POST", "/api/realms", JSON, """{"name":${JsonPrimitive(name)}}""".toByteArray(), "cli"), "id")

    fun note(text: String, realm: String = "main", src: String = "android") {
        made("POST", "/api/realms/$realm/items", JSON, """{"text":${JsonPrimitive(text)}}""".toByteArray(), src)
    }

    fun file(name: String, type: String, bytes: ByteArray, realm: String = "main", src: String = "android") {
        made("PUT", "/api/realms/$realm/files/${name.replace(" ", "%20")}", type, bytes, src)
    }

    /** Makes a share link to [realm] and gives its path, like /s/abc. */
    fun link(scope: String, realm: String = "main"): String =
        URI(field(made("POST", "/api/realms/$realm/links", JSON, """{"scope":"$scope"}""".toByteArray(), "cli"), "url")).path

    override fun close() = Server.end(server)

    private companion object {
        const val JSON = "application/json"
        val OWNER = "authorization" to "Bearer dev"
        val http: HttpClient = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).build()
    }
}

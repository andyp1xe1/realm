// GitHub's part of the lab: realm's releases, listed and downloadable, the app's signed with a key made for the run.
package realm.desktop.lab

import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.cancel
import io.ktor.utils.io.writeFully
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.io.IOException
import realm.Semver
import realm.json
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.util.Base64

/** A stable release tagged [tag], like app/v0.3.0 or worker/v0.2.0, whose app or worker speaks [protocol]. */
internal class LabRelease(val tag: String, val protocol: Int) {
    val version = checkNotNull(Semver.parse(tag.substringAfter('/'))) { "$tag isn't a release tag" }
    val isApp = tag.startsWith("app/")
    val appFile = "realm-$version-x86_64.AppImage"
    val files = if (isApp) listOf(appFile, "app.json", "app.json.sig") else listOf("worker.js", "worker.json")
}

/** Answers what the app asks GitHub about [releases]. */
internal class FakeGitHub(val releases: List<LabRelease>) {
    private val keys = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()

    /** The public key the app's releases are signed for, as the app keeps its own. */
    val key: String = Base64.getEncoder().encodeToString(keys.public.encoded)

    private val chunk = ByteArray(32 * 1024) { (it * 31).toByte() }

    /** The answer to GET [path]; a listing is refused until [limitedUntil], in Unix seconds, and an app download breaks off half way when it [breaks]. */
    fun answer(scope: MockRequestHandleScope, path: String, limitedUntil: Long?, breaks: Boolean): HttpResponseData = with(scope) {
        val (tag, file) = path.substringAfter("/releases/download/", "").let { it.substringBeforeLast('/') to it.substringAfterLast('/') }
        val r = releases.firstOrNull { it.tag == tag }
        when {
            path.endsWith("/releases/latest/download/releases.json") -> if (limitedUntil == null) json(listing()) else refused(limitedUntil)
            r == null || file !in r.files -> json("""{"message":"Not Found"}""", HttpStatusCode.NotFound)
            file == "worker.json" -> json(manifest(r))
            file == "worker.js" -> respond(WORKER)
            file == "app.json" -> respond(appJson(r))
            file == "app.json.sig" -> respond(signed(appJson(r)))
            else -> download(breaks)
        }
    }

    private fun MockRequestHandleScope.refused(until: Long) = respond(
        """{"message":"API rate limit exceeded"}""",
        HttpStatusCode.TooManyRequests,
        headersOf("x-ratelimit-remaining" to listOf("0"), "x-ratelimit-reset" to listOf("$until")),
    )

    private fun listing() = releases.joinToString(",", "[", "]") { r ->
        val assets = r.files.joinToString(",") {
            """{"name":"$it","browser_download_url":"https://github.com/andyp1xe1/realm/releases/download/${r.tag}/$it"}"""
        }
        """{"tag_name":"${r.tag}","draft":false,"prerelease":false,"assets":[$assets]}"""
    }

    private fun manifest(r: LabRelease) =
        """{"version":${r.protocol},"name":"realm","main_module":"worker.js","compatibility_date":"2026-10-01","build":"${r.version}",
            "sha256":"${sha256(WORKER.toByteArray())}","r2_buckets":[{"binding":"BUCKET","bucket_name":"realm"}],
            "d1_databases":[{"binding":"DB","database_name":"realm"}],"crons":["17 4 * * *"]}"""

    private fun appJson(r: LabRelease): ByteArray {
        val digest = MessageDigest.getInstance("SHA-256")
        repeat(CHUNKS) { digest.update(chunk) }
        return """{"tag":"${r.tag}","files":{"${r.appFile}":"${digest.digest().toHexString()}"},"protocol":${r.protocol}}""".toByteArray()
    }

    private fun signed(bytes: ByteArray) = Signature.getInstance("SHA256withECDSA").run {
        initSign(keys.private)
        update(bytes)
        sign()
    }

    private fun MockRequestHandleScope.download(breaks: Boolean): HttpResponseData {
        val body = ByteChannel(autoFlush = true)
        CoroutineScope(Wire.dispatcher).launch {
            for (n in 0 until CHUNKS) {
                delay(CHUNK_MILLIS)
                if (breaks && n == CHUNKS / 2) return@launch body.cancel(IOException("Connection reset"))
                body.writeFully(chunk)
            }
            body.flushAndClose()
        }
        return respond(body, HttpStatusCode.OK, headersOf(HttpHeaders.ContentLength, "${CHUNKS * chunk.size}"))
    }

    private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()

    private companion object {
        const val WORKER = "export default {}"
        const val CHUNKS = 24
        const val CHUNK_MILLIS = 120L
    }
}

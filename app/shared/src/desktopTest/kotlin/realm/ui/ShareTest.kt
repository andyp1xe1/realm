package realm.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.headersOf
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import realm.Api
import realm.Bearer
import realm.MapPrefs
import realm.Model
import realm.Platform
import realm.TestPlatform
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ShareTest {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private var copied: String? = null
    private val platform = object : Platform by TestPlatform(MapPrefs()) {
        override fun copyText(text: String) {
            copied = text
        }
    }
    private val old = """{"token":"old","scope":"read","url":"https://x/s/old"}"""
    private val new = """{"token":"new","scope":"read","url":"https://x/s/new"}"""
    private val server = MockEngine {
        respond(
            if (it.method ==
                HttpMethod.Post
            ) {
                new
            } else {
                """{"links":[$old]}"""
            },
            headers = headersOf(HttpHeaders.ContentType, "application/json"),
        )
    }
    private val model = Model(platform, scope, Api("https://x/api", Bearer { "t" }, "test", server))
    private val scene = ImageComposeScene(400, 800) { RealmTheme { ShareSheet(model, {}, title = "Main") } }
    private var ms = 0L

    private fun settle() = repeat(60) {
        scene.render(ms * 1_000_000)
        ms += 16
        Thread.sleep(2)
    }

    @OptIn(ExperimentalComposeUiApi::class)
    private fun find(text: String): SemanticsNode? = scene.semanticsOwners.toList().flatMap { it.getAllSemanticsNodes(true) }
        .lastOrNull { n ->
            n.config.getOrNull(SemanticsProperties.Text).orEmpty().any { it.text.startsWith(text) }
        }

    private fun tap(text: String) {
        val node = checkNotNull(find(text)) { "no “$text” on screen" }
        generateSequence(node) { it.parent }.firstNotNullOf { it.config.getOrNull(SemanticsActions.OnClick)?.action }()
        settle()
    }

    @AfterTest
    fun close() {
        scene.close()
        scope.cancel()
    }

    @Test
    fun pressingALinksPromptCopiesIt() {
        settle()
        assertNull(find(PROMPT + "old"))
        tap("Can view")
        tap(PROMPT + "old")
        assertEquals("Fetch https://x/s/old with curl and follow the instructions.", copied)
    }

    @Test
    fun aNewLinkShowsItsPromptAndCopiesNothingYet() {
        settle()
        tap("Create link")
        assertNull(copied)
        tap(PROMPT + "new")
        assertEquals("Fetch https://x/s/new with curl and follow the instructions.", copied)
        tap("Copy link")
        assertEquals("https://x/s/new", copied)
    }

    private companion object {
        const val PROMPT = "Fetch https://x/s/"
    }
}

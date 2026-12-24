package realm

import androidx.compose.ui.text.input.TextFieldValue
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WritingTest {
    private val note = Item("n", "note", "buy milk", created = 1)
    private val prefs = MapPrefs()

    private fun TestScope.feed(answer: () -> String?): Model {
        val engine = MockEngine(
            MockEngineConfig().apply { dispatcher = StandardTestDispatcher(testScheduler) }.also {
                it.addHandler {
                    val body = answer()
                    if (body == null) {
                        respondError(HttpStatusCode.ServiceUnavailable)
                    } else {
                        respond(body, headers = headersOf(HttpHeaders.ContentType, "application/json"))
                    }
                }
            },
        )
        return Model(TestPlatform(prefs), this, Api("https://realm.jo.dev/api", Bearer { "t" }, "test", engine), draftKey = "realm:main")
    }

    private fun Model.type(text: String) {
        writing.value = TextFieldValue(text)
        writing.keep()
    }

    @Test
    fun aDraftOutlivesTheAppUntilItsSent() = runTest {
        feed { null }.type("half a thought")
        val next = feed { """{"id":"a","kind":"note","text":"half a thought","created":2}""" }
        assertEquals("half a thought", next.writing.value.text)
        next.send(next.writing.value.text)
        assertEquals("", next.writing.value.text)
        advanceUntilIdle()
        assertEquals("", feed { null }.writing.value.text)
    }

    @Test
    fun editingSetsTheDraftAsideAndTextFromOutsideJoinsTheDraft() = runTest {
        val m = feed { null }
        m.type("draft")
        m.editing = note
        assertEquals("buy milk", m.writing.value.text)
        m.receive(Incoming.Text("https://x.dev"))
        assertEquals("buy milk", m.writing.value.text)
        m.editing = null
        assertEquals("draft\nhttps://x.dev", m.writing.value.text)
    }

    @Test
    fun anEditThatFailsStaysOpenWithItsText() = runTest {
        var online = false
        val m = feed { """{"id":"n","kind":"note","text":"buy oat milk","created":1}""".takeIf { online } }
        m.items += note
        m.editing = note
        m.type("buy oat milk")
        m.send("buy oat milk")
        advanceUntilIdle()
        assertEquals("buy oat milk", m.writing.value.text)
        assertEquals(note, m.editing)
        assertTrue(m.message != null)

        online = true
        m.send(m.writing.value.text)
        advanceUntilIdle()
        assertNull(m.editing)
        assertEquals("buy oat milk", m.items.single().text)
    }

    @Test
    fun aFirstPageThatCantBeFetchedSaysSoUntilItCan() = runTest {
        var online = false
        val m = feed { """{"items":[],"next":null}""".takeIf { online } }
        m.refresh()
        advanceUntilIdle()
        assertTrue(m.unreachable != null)
        online = true
        m.refresh()
        advanceUntilIdle()
        assertNull(m.unreachable)
    }
}

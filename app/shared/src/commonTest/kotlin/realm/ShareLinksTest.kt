package realm

import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockEngineConfig
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import kotlinx.coroutines.async
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ShareLinksTest {
    private val now = 1_000_000L
    private val asked = mutableListOf<String>()
    private var fails: HttpStatusCode? = null

    /** The server's links, as JSON objects by token. */
    private val served = linkedMapOf<String, String>()

    private fun serve(token: String, items: String? = null, expires: Long? = null) {
        val picked = items?.let { ""","items":[$it]""" }.orEmpty()
        served[token] = """{"token":"$token","scope":"read"$picked,"expires":$expires,"url":"https://realm.jo.dev/s/$token"}"""
    }

    /** The owner's feed, or with [through] the one seen through a link of that scope. */
    private fun TestScope.model(through: String? = null): Model {
        val json = headersOf(HttpHeaders.ContentType, "application/json")
        val engine = MockEngine(
            MockEngineConfig().apply { dispatcher = StandardTestDispatcher(testScheduler) }.also {
                it.addHandler { req ->
                    val path = req.url.encodedPath.removePrefix("/api")
                    asked += "${req.method.value} $path" + ((req.body as? TextContent)?.text?.let { t -> " $t" }.orEmpty())
                    val failure = fails
                    when {
                        failure != null -> respond("""{"error":"no such link"}""", failure, json)

                        req.method == HttpMethod.Post -> {
                            serve("new", items = "\"n\"".takeIf { _ -> "items" in (req.body as TextContent).text })
                            respond(served.getValue("new"), HttpStatusCode.Created, json)
                        }

                        req.method == HttpMethod.Delete -> respond("""{"ok":true}""", headers = json)

                        path == "/links" -> respond("""{"links":[${served.values.joinToString(",")}]}""", headers = json)

                        path == "/items/gone" -> respond("""{"error":"not found"}""", HttpStatusCode.NotFound, json)

                        else -> respond("""{"id":"far","kind":"note","text":"buy oat milk","created":1}""", headers = json)
                    }
                }
            },
        )
        val url = "https://realm.jo.dev/s/x"
        val api = if (through == null) Api("https://realm.jo.dev/api", Bearer { "t" }, "test", engine) else Api(url, null, "test", engine)
        return Model(TestPlatform(MapPrefs()), this, api) { through?.let { Space.Shared(url, Info(scope = it), null, api) } }
    }

    private val note = Item("n", "note", "call the landlord", created = 1)

    @Test
    fun aLinkToAnItemPastTheLoadedFeedShowsWithTheItem() = runTest {
        serve("a", items = "\"far\"")
        serve("b", items = "\"n\"")
        serve("c", items = "\"gone\"")
        val m = model().apply { items.add(note) }
        m.shares.refresh()
        advanceUntilIdle()
        assertEquals(listOf("a", "b", "c"), m.links.state.value?.map { it.token })
        assertEquals("buy oat milk", m.shares.item("far")?.text)
        assertEquals(note, m.shares.item("n"))
        assertNull(m.shares.item("gone"))
        assertFalse("GET /items/n" in asked) // the feed already has it
    }

    @Test
    fun anItemIsSharedAgainWithTheLastingLinkThatSharesOnlyIt() = runTest {
        serve("expired", items = "\"n\"", expires = now)
        serve("short", items = "\"n\"", expires = now + 10)
        serve("long", items = "\"n\"", expires = now + 1000)
        serve("both", items = "\"n\",\"far\"")
        serve("realm")
        val m = model()
        m.shares.refresh()
        advanceUntilIdle()
        assertEquals("long", m.shares.linkTo(note, now)?.token)
        assertNull(m.shares.linkTo(note.copy(id = "other"), now))
    }

    @Test
    fun aRationedLinkIsNotHandedOutAgain() = runTest {
        val m = model()
        m.links.set(listOf(Link("few", "read", listOf("n"), maxUses = 5, uses = 1, url = "")))
        assertNull(m.shares.linkTo(note, now))
    }

    @Test
    fun anItemsLinkCanOnlyViewAndIsListedAtOnce() = runTest {
        val m = model()
        m.shares.refresh()
        advanceUntilIdle()
        val made = async { m.shares.create(Access.Edit, note, 3600, "Ana") }
        advanceUntilIdle()
        assertEquals("new", made.await()?.token)
        assertTrue(asked.last().startsWith("POST /links") && """"scope":"read"""" in asked.last() && """"items":["n"]""" in asked.last())
        assertEquals("new", m.shares.linkTo(note, now)?.token)
    }

    @Test
    fun aLinkMadeBeforeTheListIsKnownStillEndsUpInIt() = runTest {
        serve("old")
        val m = model()
        async { m.shares.create(Access.View, null, null, null) }
        advanceUntilIdle()
        assertEquals(setOf("old", "new"), m.links.state.value?.map { it.token }?.toSet())
    }

    @Test
    fun aLinkTheServerDidNotStopStaysListedAndSaysSo() = runTest {
        serve("a")
        val m = model()
        m.shares.refresh()
        advanceUntilIdle()
        val link = m.links.state.value!!.single()

        fails = HttpStatusCode.InternalServerError
        m.shares.stop(link)
        assertEquals(setOf("a"), m.shares.stopping)
        advanceUntilIdle()
        assertEquals(listOf(link), m.links.state.value)
        assertNotNull(m.shares.problem)
        assertNull(m.shares.stopped)
        assertEquals(emptySet(), m.shares.stopping)

        fails = HttpStatusCode.NotFound // stopped elsewhere, which is as good
        m.shares.stop(link)
        advanceUntilIdle()
        assertEquals(emptyList(), m.links.state.value)
        assertNull(m.shares.problem)
        assertEquals("a", m.shares.stopped)
    }

    @Test
    fun deletingAnItemEndsTheLinksToOnlyIt() = runTest {
        serve("one", items = "\"n\"")
        serve("two", items = "\"n\",\"far\"")
        serve("realm")
        val m = model().apply { items.add(note) }
        m.shares.refresh()
        advanceUntilIdle()
        m.delete(note)
        advanceUntilIdle()
        assertEquals(listOf("two" to listOf("far"), "realm" to null), m.links.state.value?.map { it.token to it.items })
    }

    @Test
    fun onlyALinkThatCanEditOffersToChangeThings() = runTest {
        assertEquals(listOf(false, false, true), listOf("read", "drop", "full").map { model(through = it).canChange })
        assertTrue(model().canChange)
    }
}

package realm.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.navigationevent.DirectNavigationEventInput
import androidx.navigationevent.NavigationEventDispatcher
import androidx.navigationevent.NavigationEventDispatcherOwner
import androidx.navigationevent.compose.LocalNavigationEventDispatcherOwner
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondError
import io.ktor.http.HttpStatusCode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import realm.Home
import realm.MapPrefs
import realm.TestPlatform
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Where Back goes, in an app signed in to a server that can't be reached, with its realm Main open. */
class BackTest {
    private var left = 0
    private val input = DirectNavigationEventInput()
    private val owner = object : NavigationEventDispatcherOwner {
        override val navigationEventDispatcher = NavigationEventDispatcher(onBackCompletedFallback = { left++ }).apply { addInput(input) }
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val home = Home(
        TestPlatform(
            MapPrefs(
                "server" to "https://realm.jo.dev",
                "token" to "t",
                "realms" to """[{"id":"main","name":"Main","count":2}]""",
                "open" to "realm:main",
            ),
        ),
        scope,
        MockEngine { respondError(HttpStatusCode.ServiceUnavailable) },
    )
    private val scene = ImageComposeScene(400, 800) {
        CompositionLocalProvider(LocalNavigationEventDispatcherOwner provides owner) { RealmTheme { Screens(home) } }
    }
    private var ms = 0L

    private fun settle() = repeat(60) {
        scene.render(ms * 1_000_000)
        ms += 16
    }

    private fun back() {
        settle()
        input.backCompleted()
        settle()
    }

    @AfterTest
    fun close() {
        scene.close()
        scope.cancel()
    }

    @Test
    fun backFromARealmShowsTheTabsAndFromThereLeaves() {
        back()
        assertTrue(home.showingTabs)
        assertEquals(0, left)
        back()
        assertTrue(home.showingTabs, "Back in the tabs reopened the realm")
        assertEquals(1, left)
    }

    @Test
    fun backClosesTheSearchBeforeTheRealm() {
        val model = home.model!!
        model.searching = true
        back()
        assertFalse(model.searching)
        assertFalse(home.showingTabs)
        back()
        assertTrue(home.showingTabs)
    }

    @Test
    fun backClosesSettingsOverWhateverOpenedThem() {
        home.settings = true
        back()
        assertFalse(home.settings)
        assertFalse(home.showingTabs)
        back()
        home.settings = true
        back()
        assertFalse(home.settings)
        assertTrue(home.showingTabs)
        assertEquals(0, left)
    }
}

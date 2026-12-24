package realm.ui

import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getAllSemanticsNodes
import androidx.compose.ui.semantics.getOrNull
import io.ktor.client.engine.mock.MockEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancel
import realm.Api
import realm.Bearer
import realm.Item
import realm.MapPrefs
import realm.Model
import realm.TestPlatform
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class EditorTest {
    @OptIn(ExperimentalComposeUiApi::class)
    private fun nodes(scene: ImageComposeScene): List<SemanticsNode> =
        scene.semanticsOwners.toList().flatMap { it.getAllSemanticsNodes(true) }

    private fun said(scene: ImageComposeScene): String =
        nodes(scene).joinToString("\n") { n -> n.config.getOrNull(SemanticsProperties.Text).orEmpty().joinToString(" ") { it.text } }

    @Test
    fun theFeedIsntReadOutUnderTheOpenEditor() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        val model = Model(TestPlatform(MapPrefs()), scope, Api("https://x/api", Bearer { "t" }, "test", MockEngine { awaitCancellation() }))
        model.items += Item("n", "note", "buy oat milk", created = 1)
        model.startEmpty()
        val scene = ImageComposeScene(400, 800) { RealmTheme { Main(model, "Main") } }
        var ms = 0L
        fun settle() = repeat(60) {
            scene.render(ms * 1_000_000)
            ms += 16
        }
        settle()
        assertTrue("buy oat milk" in said(scene))
        val expand = nodes(scene).first { "Expand composer" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() }
        generateSequence(expand) { it.parent }.firstNotNullOf { it.config.getOrNull(SemanticsActions.OnClick)?.action }()
        settle()
        assertTrue(nodes(scene).any { "Shrink composer" in it.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty() })
        assertFalse("buy oat milk" in said(scene))
        scene.close()
        scope.cancel()
    }
}

// The lab's window: the app, with beside it the scenarios to pick from, the browser, and what's wrong in the world.
package realm.desktop.lab

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import kotlinx.coroutines.Dispatchers
import realm.LocalFile
import realm.jvm.JFile
import realm.ui.RealmTheme
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import javax.swing.JFileChooser

private fun opened(s: Scenario) = s.start().also {
    it.picks = ::choose
    Wire.world = it
}

private fun choose(): List<LocalFile> {
    val chooser = JFileChooser().apply { isMultiSelectionEnabled = true }
    return if (chooser.showOpenDialog(null) == JFileChooser.APPROVE_OPTION) chooser.selectedFiles.map { JFile(it) } else emptyList()
}

/** Opens the lab on [first], until its window is closed. */
internal fun window(first: Scenario) {
    Wire.join(Dispatchers.Main)
    application {
        Window(onCloseRequest = ::exitApplication, title = "realm lab", state = rememberWindowState(width = 1180.dp, height = 860.dp)) {
            Bench(first)
        }
    }
}

/** The app in [first], with the panel beside it to change scenario and what goes on around the app. */
@Composable
internal fun Bench(first: Scenario) {
    var scenario by remember { mutableStateOf(first) }
    var world by remember { mutableStateOf(opened(first)) }
    fun pick(s: Scenario) {
        val was = world
        scenario = s
        world = opened(s)
        was.close()
    }
    DisposableEffect(Unit) { onDispose { world.close() } }
    Row(Modifier.fillMaxSize()) {
        Box(Modifier.weight(1f).fillMaxHeight()) { LabScreen(world) }
        RealmTheme {
            Surface(
                Modifier.width(400.dp).fillMaxHeight(),
                color = MaterialTheme.colorScheme.surfaceContainer,
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                Panel(scenario, world, ::pick)
            }
        }
    }
}

@Composable
private fun Panel(scenario: Scenario, world: World, onPick: (Scenario) -> Unit) = Column(Modifier.fillMaxSize().padding(16.dp)) {
    Text(scenario.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
    Spacer(Modifier.height(4.dp))
    Text(scenario.about, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(Modifier.height(8.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(onClick = { onPick(scenario) }) { Text("Start over") }
        OutlinedButton(onClick = { world.restart() }) { Text("Quit and reopen") }
    }
    Text("Installed: v${world.installed}", Modifier.padding(vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
    Browser(world)
    world.sent?.let { Sent(it) }
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    Troubles(world)
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
        scenarios.forEach { s -> Pick(s, chosen = s === scenario) { onPick(s) } }
    }
    val did = world.events.filter { it.kind == Event.Kind.Device }.takeLast(3)
    if (did.isNotEmpty()) {
        HorizontalDivider(Modifier.padding(vertical = 8.dp))
        did.forEach { Text("The app ${it.what}", style = MaterialTheme.typography.bodySmall, maxLines = 1) }
    }
}

@Composable
private fun Browser(world: World) {
    val page = world.page ?: return
    Surface(Modifier.fillMaxWidth(), shape = MaterialTheme.shapes.medium, color = MaterialTheme.colorScheme.primaryContainer) {
        Column(Modifier.padding(12.dp)) {
            Text("The browser", style = MaterialTheme.typography.labelLarge)
            when (page) {
                is Page.Consent -> {
                    Text("Cloudflare asks: allow realm to use your account?", style = MaterialTheme.typography.bodyMedium)
                    Row {
                        Button(onClick = world::allow) { Text("Allow") }
                        TextButton(onClick = world::refuse) { Text("Refuse") }
                        TextButton(onClick = world::closePage) { Text("Close the tab") }
                    }
                }

                is Page.Site -> {
                    Text(page.url, style = MaterialTheme.typography.bodyMedium)
                    Row {
                        if (world.onR2 && Trouble.R2Off in world.troubles) {
                            Button(onClick = { world.troubles -= Trouble.R2Off }) { Text("Turn on R2") }
                        }
                        TextButton(onClick = world::closePage) { Text("Close the tab") }
                    }
                }
            }
        }
    }
}

@Composable
private fun Sent(link: String) = Column(Modifier.padding(top = 8.dp)) {
    Text("Sam sent you this link:", style = MaterialTheme.typography.labelLarge)
    SelectionContainer { Text(link, style = MaterialTheme.typography.bodyMedium) }
    TextButton(onClick = { Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(link), null) }) { Text("Copy it") }
}

@Composable
private fun Troubles(world: World) = Trouble.entries.forEach { t ->
    Row(Modifier.fillMaxWidth().height(32.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(t.words, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Switch(t in world.troubles, { on -> if (on) world.troubles += t else world.troubles -= t })
    }
}

@Composable
private fun Pick(s: Scenario, chosen: Boolean, onClick: () -> Unit) = Text(
    s.title,
    Modifier.fillMaxWidth()
        .background(if (chosen) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainer)
        .clickable(onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 7.dp),
    style = MaterialTheme.typography.bodyMedium,
)

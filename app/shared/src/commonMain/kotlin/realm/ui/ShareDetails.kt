// One share link up close: what it does, copying it for a person or an agent, and stopping it.
package realm.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import realm.Access
import realm.Api
import realm.Link
import realm.Loaded
import realm.Model
import realm.explain
import realm.value

/** [link] from the realm called [title]; [news] says how the sheet came to it. [onNew] goes to make another. */
@Composable
internal fun ColumnScope.LinkDetails(model: Model, link: Link, title: String?, news: String?, onNew: () -> Unit) {
    val shares = model.shares
    val all = shares.links.state
    val shown = all.value?.firstOrNull { it.token == link.token }
    val l = shown ?: link
    val now = rememberNow(listOf(l))
    val subject = l.subject(title, shares::item)
    val gone = all is Loaded.Known && shown == null

    SubjectRow(subject)
    Spacer(Modifier.height(16.dp))
    if (gone || !l.works(now)) {
        Text(
            if (gone) "This link was stopped. It no longer works." else "${l.ended(now)}. This link no longer works.",
            style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(16.dp))
        Button(onClick = onNew, Modifier.fillMaxWidth().height(ControlHeight), shape = MaterialTheme.shapes.small) {
            Text("Make a new link")
        }
        return
    }
    if (news != null) {
        News(news)
        Spacer(Modifier.height(12.dp))
    }
    Text(subject.allows(Access.of(l.scope)), style = MaterialTheme.typography.bodyMedium)
    Text(
        listOfNotNull("It works ${until(l.expires, now, model.platform)}.", l.usesLeft()?.let { "$it." }).joinToString(" "),
        style = MaterialTheme.typography.bodyMedium,
    )
    l.label?.let { Text("It's for $it.", style = MaterialTheme.typography.bodyMedium) }
    Spacer(Modifier.height(16.dp))
    CopyLink(l.url, model)
    ForAgents(model, subject, l.url)
    Spacer(Modifier.height(8.dp))
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        StopSharing(model, l, subject)
        Spacer(Modifier.weight(1f))
        EndButton("Make another link", onNew)
    }
    Problem(shares.problem)
}

/** Good news, announced by screen readers as it appears. */
@Composable
internal fun News(text: String, modifier: Modifier = Modifier) {
    Row(modifier.semantics { liveRegion = LiveRegionMode.Polite }, verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Check, null, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(8.dp))
        Text(text, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium)
    }
}

/** The address itself, to read or select, and a button that copies it. */
@Composable
internal fun CopyLink(url: String, model: Model) = Column {
    SelectionContainer {
        Text(
            url,
            style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    Spacer(Modifier.height(12.dp))
    val copied = rememberCopied()
    Button(
        onClick = {
            model.platform.copyText(url)
            copied.show()
        },
        modifier = Modifier.fillMaxWidth().height(ControlHeight),
        shape = MaterialTheme.shapes.small,
    ) {
        Icon(if (copied.showing) Icons.Outlined.Check else Icons.Outlined.ContentCopy, null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (copied.showing) "Link copied" else "Copy link")
    }
}

/** Says for a moment that something was copied. */
internal class Copied {
    private var times by mutableIntStateOf(0)
    var showing by mutableStateOf(false)
        private set

    fun show() {
        times++
        showing = true
    }

    @Composable
    fun Fading() {
        LaunchedEffect(times) {
            delay(COPIED_MILLIS)
            showing = false
        }
    }
}

private const val COPIED_MILLIS = 1500L

@Composable
internal fun rememberCopied(): Copied = remember { Copied() }.also { it.Fading() }

/** Asks, then stops [link]. */
@Composable
internal fun StopSharing(model: Model, link: Link, subject: Subject, modifier: Modifier = Modifier) {
    var asking by remember { mutableStateOf(false) }
    val busy = link.token in model.shares.stopping
    TextButton(onClick = { asking = true }, modifier.alignStart(), enabled = !busy) {
        Text("Stop sharing", color = if (busy) Color.Unspecified else MaterialTheme.colorScheme.error)
    }
    if (!asking) return
    Confirm(
        "Stop sharing ${if (subject.count == null) "“${subject.title}”" else subject.title}?",
        "This link stops working straight away for everyone who has it. What it shares stays in your realm.",
        "Stop sharing",
        onDismiss = { asking = false },
        onConfirm = { model.shares.stop(link) },
    )
}

/** Copies the link at [url] as a prompt, for an agent rather than a person. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ForAgents(model: Model, subject: Subject, url: String) {
    val scope = rememberCoroutineScope()
    val prompt = rememberCopied()
    val guide = rememberCopied()
    var fetching by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }

    fun copyGuide() {
        fetching = true
        problem = null
        scope.launch {
            val api = Api(url, null, model.platform.name)
            try {
                model.platform.copyText(api.help())
                guide.show()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = "Couldn't get the guide. ${explain(e).trimEnd('.')}."
            } finally {
                api.close()
                fetching = false
            }
        }
    }

    Column {
        Spacer(Modifier.height(20.dp))
        Text("Giving it to an AI agent?", style = MaterialTheme.typography.labelLarge)
        Spacer(Modifier.height(2.dp))
        Muted(
            if (subject.count == 1) {
                "Copy a prompt that tells it to fetch this."
            } else {
                "Copy a prompt that sends it to the link, or the whole guide it would find there."
            },
        )
        FlowRow {
            TextButton(
                onClick = {
                    model.platform.copyText(subject.prompt(url))
                    prompt.show()
                },
                Modifier.alignStart(),
            ) { Text(if (prompt.showing) "Prompt copied" else "Copy prompt") }
            if (subject.count != 1) {
                TextButton(onClick = ::copyGuide, Modifier.alignStart(), enabled = !fetching) {
                    Text(if (guide.showing) "Guide copied" else "Copy whole guide")
                }
            }
        }
        Problem(problem)
    }
}

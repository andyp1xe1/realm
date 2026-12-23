// Making a share link: what people can do with it, how long it works, and who it's for.
package realm.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import realm.Access
import realm.Item
import realm.Link
import realm.Model

/** How long a share link works; [seconds] is null until it's stopped. */
enum class Ttl(val label: String, val seconds: Long?) {
    Hour("1 hour", 3600L),
    Day("1 day", 86_400L),
    Week("7 days", 604_800L),
    Month("30 days", 2_592_000L),
    Forever("Until you stop it", null),
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ColumnScope.ShareForm(model: Model, subject: Subject, item: Item?, onMake: (Link) -> Unit) {
    val scope = rememberCoroutineScope()
    var access by remember { mutableStateOf(Access.View) }
    var ttl by remember { mutableStateOf(Ttl.Day) }
    var name by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    fun make() {
        if (busy) return
        busy = true
        scope.launch {
            model.shares.create(access, item, ttl.seconds, name)?.let {
                model.platform.copyText(it.url)
                onMake(it)
            }
            busy = false
        }
    }

    Muted("Make a link and send it to someone. It opens in any browser, with no account.")
    Spacer(Modifier.height(16.dp))
    SubjectRow(subject)
    Spacer(Modifier.height(16.dp))
    if (item == null) {
        Choices("People with the link", Access.entries, access, { it.label }) { access = it }
        Muted(subject.allows(access), minLines = 2)
    } else {
        Muted(subject.allows(Access.View))
    }
    Spacer(Modifier.height(16.dp))
    Choices("The link works for", Ttl.entries, ttl, { it.label }) { ttl = it }
    Spacer(Modifier.height(8.dp))
    OutlinedTextField(
        name,
        { name = it.take(MAX_NAME) },
        placeholder = { Text("Who is it for? (optional)") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { make() }),
        modifier = Modifier.fillMaxWidth(),
        shape = MaterialTheme.shapes.small,
    )
    Spacer(Modifier.height(16.dp))
    Button(
        onClick = ::make,
        enabled = !busy,
        modifier = Modifier.fillMaxWidth().height(ControlHeight),
        shape = MaterialTheme.shapes.small,
    ) {
        Text(if (busy) "Creating…" else "Create and copy link")
    }
}

/** The server keeps this much of a link's name. */
private const val MAX_NAME = 40

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choices(title: String, all: List<T>, chosen: T, label: (T) -> String, onChoose: (T) -> Unit) = Column {
    Text(title, style = MaterialTheme.typography.labelLarge)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        all.forEach {
            FilterChip(
                selected = it == chosen,
                onClick = { onChoose(it) },
                label = { Text(label(it)) },
                shape = CircleShape,
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                    selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
            )
        }
    }
}

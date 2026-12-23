package realm.ui

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import realm.Item
import realm.Model

@Composable
internal fun ItemMenu(item: Item, model: Model, open: Boolean, onDismiss: () -> Unit, onView: () -> Unit) {
    var deleting by remember { mutableStateOf(false) }
    DropdownMenu(open, onDismiss, shape = MaterialTheme.shapes.small, containerColor = MaterialTheme.colorScheme.surfaceContainerHigh) {
        fun act(f: () -> Unit) = {
            f()
            onDismiss()
        }
        val isFile = item.name != null
        if (isFile) {
            DropdownMenuItem(text = { Text("Open") }, onClick = act { model.open(item) })
            DropdownMenuItem(text = { Text("Save") }, onClick = act { model.save(item) })
        }
        val text = item.text
        if (!text.isNullOrEmpty()) {
            DropdownMenuItem(text = { Text(if (isFile) "Copy caption" else "Copy") }, onClick = act { model.copy(item) })
            if (!isFile && (text.length > 800 || text.count { it == '\n' } > 20)) {
                DropdownMenuItem(text = { Text("View all") }, onClick = act(onView))
            }
        }
        if (model.isOwner) {
            DropdownMenuItem(
                text = { Text(if (model.shares.linkTo(item, now()) == null) "Share" else "Manage share link") },
                onClick = act { model.sharingItem = item },
            )
        }
        if (model.canChange) {
            DropdownMenuItem(text = { Text(if (isFile) "Edit caption" else "Edit") }, onClick = act { model.editing = item })
            DropdownMenuItem(
                text = { Text("Delete", color = MaterialTheme.colorScheme.error) },
                onClick = act { deleting = true },
            )
        }
    }
    if (deleting) {
        Confirm(
            item.name?.let { "Delete “$it”?" } ?: if (item.kind == "link") "Delete this link?" else "Delete this note?",
            "It's gone for good, and links that share only it stop working.",
            "Delete",
            onDismiss = { deleting = false },
            onConfirm = { model.delete(item) },
        )
    }
}

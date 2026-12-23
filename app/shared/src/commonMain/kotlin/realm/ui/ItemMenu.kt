// The one menu of everything that can be done with an item.
package realm.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.automirrored.outlined.Shortcut
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import realm.Attachment
import realm.Item
import realm.Model
import realm.Pending
import realm.humanSize

internal val ShareIcon = Icons.AutoMirrored.Outlined.Shortcut

/** [onLeave] is run before what takes the user elsewhere: sharing, editing and deleting. */
@Composable
internal fun ItemMenu(item: Item, model: Model, open: Boolean, onDismiss: () -> Unit, onLeave: () -> Unit = {}) {
    var deleting by remember { mutableStateOf(false) }
    val isFile = item.name != null
    Menu(open, onDismiss) {
        fun act(f: () -> Unit) = {
            onDismiss()
            f()
        }
        val from = item.src?.takeIf { it != model.platform.name }
        Head(item.name, listOfNotNull(from, humanSize(item.size).ifEmpty { null }).joinToString(" · "))
        if (model.isOwner) Choice("Share", ShareIcon, act { model.sharingItem = item })
        if (!item.text.isNullOrEmpty()) {
            Choice(if (isFile) "Copy caption" else "Copy", Icons.Outlined.ContentCopy, act { model.copy(item) })
        }
        if (isFile) {
            Choice("Save", Icons.Outlined.Download, act { model.save(item) })
            Choice("Open in another app", Icons.AutoMirrored.Outlined.OpenInNew, act { model.open(item) })
        }
        if (model.canChange) {
            Choice(
                if (isFile) "Edit caption" else "Edit",
                Icons.Outlined.Edit,
                act {
                    onLeave()
                    model.editing = item
                },
            )
            Line()
            Choice("Delete", Icons.Outlined.DeleteOutline, act { deleting = true }, MaterialTheme.colorScheme.error)
        }
    }
    if (deleting) {
        Confirm(
            if (isFile) "Delete this file?" else "Delete this note?",
            "It's gone for good.",
            "Delete",
            onDismiss = { deleting = false },
            onConfirm = {
                onLeave()
                model.delete(item)
            },
        )
    }
}

/** For something on its way up, or that failed to get there, and why. */
@Composable
internal fun PendingMenu(p: Pending, model: Model, open: Boolean, onDismiss: () -> Unit) {
    Menu(open, onDismiss) {
        fun act(f: () -> Unit) = {
            onDismiss()
            f()
        }
        val error = p.error
        Head(p.file?.name, error.orEmpty())
        if (error != null) {
            Choice("Try again", Icons.Outlined.Refresh, act { model.retry(p) })
            Line()
            Choice("Delete", Icons.Outlined.DeleteOutline, act { model.dismiss(p) }, MaterialTheme.colorScheme.error)
        } else {
            Choice("Cancel", Icons.Outlined.Close, act { model.dismiss(p) })
        }
    }
}

/** For a file still on this device, looked at before it's sent. */
@Composable
internal fun WaitingMenu(a: Attachment.Waiting, model: Model, open: Boolean, onDismiss: () -> Unit) {
    Menu(open, onDismiss) {
        Choice(
            "Open in another app",
            Icons.AutoMirrored.Outlined.OpenInNew,
            {
                onDismiss()
                model.attachments.open(a)
            },
        )
    }
}

@Composable
private fun Menu(open: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    DropdownMenu(
        open,
        onDismiss,
        Modifier.widthIn(min = 220.dp),
        shape = MaterialTheme.shapes.medium,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        content = content,
    )
}

@Composable
private fun Head(name: String?, details: String) {
    if (name == null && details.isEmpty()) return
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Column(Modifier.widthIn(max = 260.dp).padding(horizontal = 16.dp, vertical = 6.dp)) {
        if (name != null) {
            Text(name, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
        }
        if (details.isNotEmpty()) Text(details, style = MaterialTheme.typography.bodySmall, color = muted, maxLines = 3)
    }
}

@Composable
private fun Choice(label: String, icon: ImageVector, onClick: () -> Unit, color: Color = MaterialTheme.colorScheme.onSurface) {
    DropdownMenuItem(
        text = { Text(label) },
        onClick = onClick,
        leadingIcon = { Icon(icon, null) },
        colors = MenuDefaults.itemColors(textColor = color, leadingIconColor = color),
    )
}

@Composable
private fun Line() = HorizontalDivider(Modifier.padding(vertical = 4.dp), color = MaterialTheme.colorScheme.outline)

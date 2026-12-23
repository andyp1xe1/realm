// How a dialog covers the whole window, which each device says in its own way.
package realm.ui

import androidx.compose.ui.window.DialogProperties

/** For a dialog that reaches every edge of the window, under the system's bars too. */
internal expect fun edgeToEdge(): DialogProperties

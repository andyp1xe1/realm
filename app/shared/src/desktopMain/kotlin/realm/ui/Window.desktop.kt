package realm.ui

import androidx.compose.ui.window.DialogProperties

internal actual fun edgeToEdge() =
    DialogProperties(usePlatformDefaultWidth = false, usePlatformInsets = false, dismissOnClickOutside = false)

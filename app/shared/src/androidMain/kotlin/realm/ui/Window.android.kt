package realm.ui

import androidx.compose.ui.window.DialogProperties

internal actual fun edgeToEdge() = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)

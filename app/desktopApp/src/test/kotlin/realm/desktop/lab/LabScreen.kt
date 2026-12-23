package realm.desktop.lab

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import realm.ui.App

/** The real app in [world], started afresh each time it restarts there. */
@Composable
internal fun LabScreen(world: World, modifier: Modifier = Modifier) = key(world, world.run) {
    CompositionLocalProvider(LocalUriHandler provides world) { App(world.platform, modifier) }
}

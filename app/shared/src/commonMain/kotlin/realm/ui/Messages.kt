package realm.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull

/** Shows each [message] in [host] once, a newer one replacing it; [onTake] clears it, so the same text can come again. */
@Composable
internal fun Messages(host: SnackbarHostState, message: () -> String?, onTake: () -> Unit) {
    val next by rememberUpdatedState(message)
    val take by rememberUpdatedState(onTake)
    LaunchedEffect(host) {
        snapshotFlow { next() }.filterNotNull().collectLatest {
            take()
            host.showSnackbar(it)
        }
    }
}

/** A message over the screen that takes no taps, so nothing under it is out of reach while it shows. */
@Composable
internal fun Toast(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier.padding(horizontal = 24.dp, vertical = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
            .shadow(6.dp, CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHighest, CircleShape)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        color = MaterialTheme.colorScheme.onSurface,
        style = MaterialTheme.typography.bodyMedium,
        textAlign = TextAlign.Center,
    )
}

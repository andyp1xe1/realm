package realm.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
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

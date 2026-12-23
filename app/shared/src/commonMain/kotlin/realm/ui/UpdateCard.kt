package realm.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import realm.Home
import realm.UpdateNews

/**
 * Says an update is out, or installed and waiting for a restart, until it's started or put off. Updating opens
 * settings, which shows how it goes.
 */
@Composable
internal fun UpdateCard(home: Home, modifier: Modifier = Modifier) {
    val news = home.updating.news
    val last = remember { mutableStateOf(news) }.apply { if (news != null) value = news }
    AnimatedVisibility(
        news != null,
        modifier,
        enter = fadeIn(tween(CARD_MILLIS)) + expandVertically(tween(CARD_MILLIS)), // grows: news that comes once per release
        exit = fadeOut(tween(CARD_MILLIS)) + shrinkVertically(tween(CARD_MILLIS)),
    ) {
        last.value?.let { Card(it, home) }
    }
}

@Composable
private fun Card(news: UpdateNews, home: Home) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.primaryContainer,
        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
        modifier = Modifier.fillMaxWidth().padding(horizontal = PageGutter, vertical = 8.dp),
    ) {
        Column(Modifier.padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 4.dp)) {
            Text(news.title(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(news.details(), Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                TextButton(onClick = home.updating::putOff) { Text("Later", color = MaterialTheme.colorScheme.onPrimaryContainer) }
                Button(
                    onClick = {
                        if (news is UpdateNews.Installed) {
                            home.appUpdates.restart()
                        } else {
                            home.settings = true
                            home.updating.start()
                        }
                    },
                    shape = MaterialTheme.shapes.small,
                ) { Text(if (news is UpdateNews.Installed) "Restart" else "Update") }
            }
        }
    }
}

private fun UpdateNews.title(): String = when (this) {
    is UpdateNews.Installed -> "realm $app is installed"
    is UpdateNews.Out -> if (app != null) "realm $app is out" else "Your server has an update"
}

private fun UpdateNews.details(): String = when (this) {
    is UpdateNews.Installed -> "Restart realm to use it."

    is UpdateNews.Out -> when {
        app != null && server != null -> "This updates the app, then your server to $server."
        server != null -> "It can go to $server. Your notes and files stay as they are."
        else -> "Your notes and files stay as they are."
    }
}

private const val CARD_MILLIS = 250

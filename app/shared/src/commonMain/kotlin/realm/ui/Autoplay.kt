// Films in the feed that play by themselves, without sound, one at a time.
package realm.ui

import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import realm.Attachment
import realm.FileType
import realm.Model
import realm.Row
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

private const val SETTLE_MILLIS = 300L

/** How much of a film must be on screen. */
private const val MOSTLY = 0.6f

/** Plays the film nearest the middle of the feed, unless something covers it, or it costs: data, or a link's use. */
@Composable
internal fun Autoplay(model: Model) {
    val files = model.attachments
    val key by remember(model) {
        derivedStateOf {
            val films = model.rows.filterIsInstance<Row.Posted>().filter { it.item.kind == "video" }.mapTo(HashSet()) { it.key }
            model.listState.layoutInfo.mostly().firstOrNull { it.key in films }?.key
        }
    }
    val may = files.streams && files.viewing == null && model.platform.autoplays && model.voice.take == null
    LaunchedEffect(key, may) {
        val item = model.rows.firstOrNull { it.key == key } as? Row.Posted
        if (!may || item == null) return@LaunchedEffect files.autoplay(null)
        delay(SETTLE_MILLIS)
        files.autoplay(Attachment.Posted(item.item).takeIf { it.type == FileType.Film })
    }
    DisposableEffect(files) { onDispose { files.autoplay(null) } }
}

/** The rows mostly on screen, those nearest its middle first. */
private fun LazyListLayoutInfo.mostly(): List<LazyListItemInfo> {
    val from = viewportStartOffset + beforeContentPadding
    val to = viewportEndOffset
    val middle = (from + to) / 2
    return visibleItemsInfo
        .filter { min(it.offset + it.size, to) - max(it.offset, from) >= min(it.size, to - from) * MOSTLY }
        .sortedBy { abs(it.offset + it.size / 2 - middle) }
}

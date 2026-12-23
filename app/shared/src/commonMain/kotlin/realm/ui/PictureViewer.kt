// Pictures one at a time over the whole window, to zoom into and to leaf through.
package realm.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import realm.Attachment
import realm.FileType
import realm.Model
import realm.Picture

/** Starts at [first]; the feed's other pictures follow, newest first, as further pages load. */
@Composable
internal fun PictureViewer(first: Attachment, model: Model, onClose: () -> Unit) {
    val pictures by remember {
        derivedStateOf {
            val all = if (first is Attachment.Posted) {
                model.items.map(Attachment::Posted).filter {
                    it.type == FileType.Picture
                }
            } else {
                emptyList()
            }
            if (all.any { it.item.id == (first as? Attachment.Posted)?.item?.id }) all else listOf(first)
        }
    }
    fun keyOf(a: Attachment): Any = (a as? Attachment.Posted)?.item?.id ?: "waiting"
    val pager = rememberPagerState(pictures.indexOfFirst { keyOf(it) == keyOf(first) }) { pictures.size }
    val scope = rememberCoroutineScope()
    var bars by remember { mutableStateOf(true) }
    var zoomed by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(pager.currentPage, pictures.size) {
        if (first is Attachment.Posted && pager.currentPage >= pictures.size - 2) model.loadMore()
    }

    fun turn(by: Int) {
        val to = pager.currentPage + by
        if (to in pictures.indices) scope.launch { pager.animateScrollToPage(to) }
    }

    Box(
        Modifier.fillMaxSize().focusRequester(focus).focusable().onKeyEvent { e ->
            val by = when (e.key) {
                Key.DirectionLeft -> -1
                Key.DirectionRight -> 1
                else -> return@onKeyEvent false
            }
            if (e.type == KeyEventType.KeyDown) turn(by)
            true
        },
    ) {
        HorizontalPager(pager, Modifier.fillMaxSize(), key = {
            keyOf(pictures[it])
        }, pageSpacing = 16.dp, userScrollEnabled = !zoomed) { i ->
            val current = i == pager.settledPage
            Page(pictures[i], model, current, onZoom = { if (current) zoomed = it }, onTap = { bars = !bars })
        }
        val shown = pictures.getOrNull(pager.currentPage) ?: first
        if (model.platform.name == "desktop") {
            if (pager.currentPage >
                0
            ) {
                Turn(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Newer picture", Alignment.CenterStart) { turn(-1) }
            }
            if (pager.currentPage < pictures.lastIndex) {
                Turn(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Older picture", Alignment.CenterEnd) { turn(1) }
            }
        }
        Bars(shown, model, bars, onClose)
    }
}

@Composable
private fun BoxScope.Turn(icon: ImageVector, label: String, at: Alignment, onClick: () -> Unit) {
    IconButton(onClick, Modifier.align(at).padding(12.dp).background(Color.Black.copy(alpha = 0.4f), CircleShape)) { Icon(icon, label) }
}

@Composable
private fun Page(a: Attachment, model: Model, current: Boolean, onZoom: (Boolean) -> Unit, onTap: () -> Unit) {
    val files = model.attachments
    val scope = rememberCoroutineScope()
    var picture by remember { mutableStateOf<Picture?>(null) }
    LaunchedEffect(current) {
        if (picture != null || !(current || files.streams)) return@LaunchedEffect
        picture = files.picture(a)
        if (a is Attachment.Posted) model.loadImage(a.item)
    }
    val zoom = remember { Zoom() }
    val zoomChanged by rememberUpdatedState(onZoom)
    LaunchedEffect(current, zoom.zoomed) {
        if (current) zoomChanged(zoom.zoomed) else zoom.reset()
    }

    val image = picture?.image ?: (a as? Attachment.Posted)?.let { model.image(it.item.id) }
    val alpha by animateFloatAsState(if (image != null) 1f else 0f, tween(ARRIVE_MILLIS))
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().zoomable(zoom, scope, onTap)) {
            if (image != null) {
                LaunchedEffect(image, zoom.box) {
                    val fit = minOf(zoom.box.width / image.width, zoom.box.height / image.height)
                    zoom.fitted = Size(image.width * fit, image.height * fit)
                }
                Image(image, a.name, Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha }, contentScale = ContentScale.Fit)
            }
        }
        val problem = picture?.problem
        if (problem != null && image == null) {
            Refusal(problem, a, model)
        } else if (image == null) {
            WaitRing()
        }
    }
}

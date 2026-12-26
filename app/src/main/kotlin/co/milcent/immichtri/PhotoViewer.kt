package co.milcent.immichtri

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import co.milcent.immichtri.engine.Advice
import kotlinx.coroutines.launch

/** Zoom shared by all the photos of a scene: the same face stays in view from one photo to the next. */
private class Zoom {
    var scale by mutableFloatStateOf(1f)
        private set
    var offset by mutableStateOf(Offset.Zero)
        private set

    fun change(
        factor: Float,
        pan: Offset,
        size: IntSize,
    ) {
        scale = (scale * factor).coerceIn(1f, 6f)
        val limitX = size.width * (scale - 1) / 2
        val limitY = size.height * (scale - 1) / 2
        offset =
            Offset(
                (offset.x + pan.x).coerceIn(-limitX, limitX),
                (offset.y + pan.y).coerceIn(-limitY, limitY),
            )
    }

    fun reset() {
        scale = 1f
        offset = Offset.Zero
    }

    /** Twice on the photo: closer to that point, or back to the whole photo. */
    fun toggle(
        point: Offset,
        size: IntSize,
    ) {
        if (scale > 1f) {
            change(0f, Offset.Zero, size)
        } else {
            val center = Offset(size.width / 2f, size.height / 2f)
            change(DOUBLE_TAP, (center - point) * (DOUBLE_TAP - 1), size)
        }
    }

    private companion object {
        const val DOUBLE_TAP = 2.5f
    }
}

/**
 * The photos one by one, full screen: slide from one to the next, then to the next scene; pinch or tap twice to zoom.
 * The arrows do the same for a hand that does not slide well, and keep the zoom.
 */
@Composable
internal fun PhotoViewer(
    series: List<Advice>,
    /** The scene, and the photo in it. */
    first: Pair<Int, Int>,
    kept: (Advice) -> Set<String>,
    picture: suspend (String, Boolean) -> Bitmap?,
    onToggle: (Advice, String) -> Unit,
    onClose: (scene: Int) -> Unit,
) {
    val pages = remember(series) { series.flatMapIndexed { s, scene -> scene.photos.indices.map { s to it } } }
    val pager = rememberPagerState(pages.indexOf(first)) { pages.size }
    val (scene, photo) = pages[pager.currentPage]
    val advice = series[scene]
    val id = advice.photos[photo].id
    val zoom = remember { Zoom() }
    val scope = rememberCoroutineScope()
    val go: (Int) -> Unit = { page ->
        scope.launch { pager.animateScrollToPage(page) }
    }
    // Another scene is another place: the zoomed detail means nothing there.
    LaunchedEffect(scene) { zoom.reset() }
    BackHandler { onClose(scene) }
    Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (series.size > 1) Text(stringResource(R.string.scene_position, scene + 1, series.size))
                Text(stringResource(R.string.viewer_position, photo + 1, advice.photos.size))
            }
            HorizontalPager(
                pager,
                Modifier.weight(1f).clipToBounds(),
                beyondViewportPageCount = 1,
                // Zoomed in, a finger moves inside the photo.
                userScrollEnabled = zoom.scale == 1f,
                key = { pages[it].let { (s, p) -> series[s].photos[p].id } },
            ) { page ->
                val (s, p) = pages[page]
                ZoomablePhoto(series[s].photos[p].id, p + 1, zoom, picture)
            }
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Arrow(R.drawable.ic_previous, R.string.viewer_previous, pager.currentPage > 0) {
                        go(pager.currentPage - 1)
                    }
                    Button({ onToggle(advice, id) }, Modifier.weight(1f).heightIn(min = 56.dp)) {
                        val mark = if (id in kept(advice)) "✓ " else ""
                        Text(
                            mark +
                                stringResource(
                                    if (id in
                                        kept(advice)
                                    ) {
                                        R.string.photo_kept
                                    } else {
                                        R.string.viewer_keep
                                    },
                                ),
                        )
                    }
                    Arrow(R.drawable.ic_next, R.string.viewer_next, pager.currentPage < pages.lastIndex) {
                        go(pager.currentPage + 1)
                    }
                }
                Button(
                    { onClose(scene) },
                    Modifier.fillMaxWidth().heightIn(min = 52.dp),
                ) { Text(stringResource(R.string.close)) }
            }
        }
    }
}

@Composable
internal fun Arrow(
    icon: Int,
    name: Int,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val description = stringResource(name)
    Button(
        onClick,
        Modifier.heightIn(min = 56.dp).semantics { contentDescription = description },
        enabled = enabled,
    ) { Icon(painterResource(icon), null) }
}

@Composable
private fun ZoomablePhoto(
    id: String,
    number: Int,
    zoom: Zoom,
    picture: suspend (String, Boolean) -> Bitmap?,
) {
    val name = stringResource(R.string.photo_name, number)
    Box(
        Modifier
            .fillMaxSize()
            .semantics { contentDescription = name }
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoom.toggle(it, size) }) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        // One finger on a whole photo is left to the pager: it slides to the next one.
                        if (zoom.scale > 1f || event.changes.count { it.pressed } > 1) {
                            zoom.change(event.calculateZoom(), event.calculatePan(), size)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
    ) {
        Photo(
            id,
            true,
            picture,
            ContentScale.Fit,
            Modifier.graphicsLayer {
                scaleX = zoom.scale
                scaleY = zoom.scale
                translationX = zoom.offset.x
                translationY = zoom.offset.y
            },
        )
    }
}

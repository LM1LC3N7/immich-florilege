package co.milcent.florilege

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import co.milcent.florilege.engine.Advice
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

    val isClose: Boolean get() = scale > 1f

    /** Twice on the photo: closer to that point, or back to the whole photo. */
    fun toggle(
        point: Offset,
        size: IntSize,
    ) {
        if (isClose) {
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
    /** On the main button, for each photo. */
    words: ((id: String) -> Int)? = null,
    trouble: Int? = null,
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
    NewPlace()
    val haptics = LocalHapticFeedback.current
    var room by remember { mutableStateOf(IntSize.Zero) }
    val photos: @Composable (Modifier) -> Unit = { modifier ->
        HorizontalPager(
            pager,
            modifier.clipToBounds().onSizeChanged { room = it },
            beyondViewportPageCount = 1,
            // Zoomed in, a finger moves inside the photo.
            userScrollEnabled = !zoom.isClose,
            key = { pages[it].let { (s, p) -> series[s].photos[p].id } },
        ) { page ->
            val (s, p) = pages[page]
            ZoomablePhoto(series[s].photos[p].id, p + 1, zoom, picture)
        }
    }
    val position: @Composable (Modifier) -> Unit = {
        Column(it.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            if (series.size > 1) Text(stringResource(R.string.scene_position, scene + 1, series.size))
            Text(stringResource(R.string.viewer_position, photo + 1, advice.photos.size))
            // What it is now; the button says what a touch does.
            if (words == null) {
                val isKept = id in kept(advice)
                Text(
                    if (isKept) "✓ " + stringResource(R.string.photo_kept) else stringResource(R.string.photo_not_kept),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
    val low = isWide()
    val keep: @Composable (Modifier) -> Unit = { modifier ->
        val isKept = id in kept(advice)
        Button(
            {
                haptics.performHapticFeedback(toggleFeedback(!isKept))
                onToggle(advice, id)
            },
            modifier.heightIn(min = 56.dp),
        ) {
            val word = words?.invoke(id) ?: if (isKept) R.string.viewer_drop else R.string.viewer_keep
            Text((if (isKept && words != null) "✓ " else "") + stringResource(word))
        }
    }
    val controls: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            trouble?.let { Trouble(it) }
            if (low) keep(Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)) {
                Arrow(R.drawable.ic_previous, R.string.viewer_previous, pager.currentPage > 0) {
                    go(pager.currentPage - 1)
                }
                if (low) Spacer(Modifier.weight(1f)) else keep(Modifier.weight(1f))
                Arrow(R.drawable.ic_next, R.string.viewer_next, pager.currentPage < pages.lastIndex) {
                    go(pager.currentPage + 1)
                }
            }
            // For who does not know that a photo can be tapped twice or pinched.
            SmallButton(
                R.drawable.ic_enlarge,
                if (zoom.isClose) R.string.viewer_whole else R.string.viewer_zoom,
                Modifier.fillMaxWidth(),
            ) { zoom.toggle(Offset(room.width / 2f, room.height / 2f), room) }
        }
    }
    // Where all the ways back are, and far from the buttons of the scene below.
    val back = @Composable { BackButton(R.string.back) { onClose(scene) } }
    Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
        if (low) {
            Row(Modifier.fillMaxSize().safeDrawingPadding(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    photos(Modifier.fillMaxSize())
                    Box(Modifier.padding(12.dp)) { back() }
                }
                Column(
                    Modifier.width(SIDE).verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    position(Modifier)
                    controls(Modifier)
                }
            }
        } else {
            Column(
                Modifier.fillMaxSize().safeDrawingPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    back()
                    position(Modifier.weight(1f))
                    // As wide as the way back: the words stay in the middle.
                    Spacer(Modifier.width(48.dp))
                }
                photos(Modifier.weight(1f))
                controls(Modifier.widthIn(max = WIDEST))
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
    // Paler than the main button of the screen.
    FilledTonalButton(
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
            // The zoom is common to all the photos: without this the next one, enlarged too, covers this one.
            .clipToBounds()
            .semantics { contentDescription = name }
            .pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoom.toggle(it, size) }) }
            .pointerInput(Unit) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        // One finger on a whole photo is left to the pager: it slides to the next one.
                        if (zoom.isClose || event.changes.count { it.pressed } > 1) {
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

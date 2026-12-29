package co.milcent.florilege

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import co.milcent.florilege.engine.Advice
import kotlinx.coroutines.delay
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
 * The arrows do the same for a hand that does not slide well, and keep the zoom. A frame holds the photos of a scene
 * together: sliding out of it is seen.
 */
@Composable
internal fun PhotoViewer(
    series: List<Advice>,
    /** The scene, and the photo in it. */
    first: Pair<Int, Int>,
    kept: (Advice) -> Set<String>,
    toTrash: Boolean,
    picture: suspend (String, Boolean) -> Bitmap?,
    onToggle: (Advice, String) -> Unit,
    /** For photos that are not to be kept or not: on the only button, for each one. */
    words: ((id: String) -> Int)? = null,
    trouble: Int? = null,
    onClose: (scene: Int) -> Unit,
) {
    val pages = remember(series) { series.flatMapIndexed { s, scene -> scene.photos.indices.map { s to it } } }
    val pager = rememberPagerState(pages.indexOf(first).coerceAtLeast(0)) { pages.size }
    // Android may bring this screen back on other scenes.
    val (scene, photo) = pages[pager.currentPage.coerceAtMost(pages.lastIndex)]
    val advice = series[scene]
    val id = advice.photos[photo].id
    val zoom = remember { Zoom() }
    val scope = rememberCoroutineScope()
    val go: (Int) -> Unit = { page ->
        scope.launch { pager.animateScrollToPage(page) }
    }
    val haptics = LocalHapticFeedback.current
    var before by rememberSaveable { mutableIntStateOf(scene) }
    var isNew by remember { mutableStateOf(false) }
    LaunchedEffect(scene) {
        // Another scene is another place: the zoomed detail means nothing there.
        zoom.reset()
        if (scene == before) return@LaunchedEffect
        before = scene
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
        isNew = true
        delay(ANNOUNCED)
        isNew = false
    }
    BackHandler { onClose(scene) }
    NewPlace()
    val photos: @Composable (Modifier) -> Unit = { modifier ->
        Box(modifier) {
            HorizontalPager(
                pager,
                Modifier.fillMaxSize().clipToBounds(),
                beyondViewportPageCount = 1,
                // Zoomed in, a finger moves inside the photo.
                userScrollEnabled = !zoom.isClose,
                key = { pages[it].let { (s, p) -> series[s].photos[p].id } },
            ) { page ->
                val (s, p) = pages[page]
                val frame =
                    if (series.size > 1) {
                        Modifier.sceneFrame(sceneColor(s), p == 0, p == series[s].photos.lastIndex)
                    } else {
                        Modifier
                    }
                ZoomablePhoto(series[s].photos[p].id, p + 1, zoom, picture, frame)
            }
            NewScene(isNew, scene, series.size, Modifier.align(Alignment.TopCenter))
        }
    }
    val position: @Composable (Modifier) -> Unit = {
        if (series.size > 1) {
            Text(
                stringResource(R.string.scene_position, scene + 1, series.size),
                it.padding(12.dp).semantics { liveRegion = LiveRegionMode.Polite },
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.titleMedium,
            )
        } else {
            Spacer(it)
        }
    }
    val controls: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            trouble?.let { Trouble(it) }
            val isKept = id in kept(advice)
            if (words == null) {
                KeepOrNot(isKept, toTrash) {
                    haptics.performHapticFeedback(toggleFeedback(!isKept))
                    onToggle(advice, id)
                }
            } else {
                Button({
                    haptics.performHapticFeedback(toggleFeedback(!isKept))
                    onToggle(advice, id)
                }, Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                    Text((if (isKept) "✓ " else "") + stringResource(words(id)))
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arrow(R.drawable.ic_previous, R.string.viewer_previous, pager.currentPage > 0) {
                    go(pager.currentPage - 1)
                }
                Text(
                    stringResource(R.string.viewer_position, photo + 1, advice.photos.size),
                    Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                )
                Arrow(R.drawable.ic_next, R.string.viewer_next, pager.currentPage < pages.lastIndex) {
                    go(pager.currentPage + 1)
                }
            }
        }
    }
    // Where all the ways back are, and far from the buttons of the scene below.
    val back = @Composable { BackButton(R.string.back) { onClose(scene) } }
    Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
        if (isWide()) {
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
                photos(Modifier.weight(1f).fillMaxWidth())
                controls(Modifier.widthIn(max = WIDEST))
            }
        }
    }
}

/** The same in the light and in the dark: the screen is black in both. One after the other, they differ. */
@Composable
private fun sceneColor(scene: Int): Color {
    val colors = MaterialTheme.colorScheme
    return if (scene % 2 == 0) colors.primaryFixedDim else colors.tertiaryFixedDim
}

/** Around all the photos of a scene, side by side: closed only before the first one and after the last one. */
private fun Modifier.sceneFrame(
    color: Color,
    isFirst: Boolean,
    isLast: Boolean,
) = drawWithContent {
    drawContent()
    val line = 3.dp.toPx()
    val gap = 4.dp.toPx()
    val beyond = 48.dp.toPx()
    val left = if (isFirst) gap else -beyond
    val right = if (isLast) size.width - gap else size.width + beyond
    clipRect {
        drawRoundRect(
            color,
            Offset(left, gap),
            Size(right - left, size.height - 2 * gap),
            CornerRadius(24.dp.toPx()),
            Stroke(line),
        )
    }
}.padding(horizontal = 10.dp, vertical = 10.dp)

/** Said over the photos for a moment: the eyes are there, not on the title. */
@Composable
private fun NewScene(
    isShown: Boolean,
    scene: Int,
    count: Int,
    modifier: Modifier,
) = AnimatedVisibility(isShown, modifier.padding(top = 24.dp), enter = fadeIn(), exit = fadeOut()) {
    val colors = MaterialTheme.colorScheme
    Text(
        stringResource(R.string.scene_position, scene + 1, count),
        Modifier
            // Read out by the title already.
            .clearAndSetSemantics {}
            .background(sceneColor(scene), CircleShape)
            .padding(horizontal = 24.dp, vertical = 12.dp),
        color = if (scene % 2 == 0) colors.onPrimaryFixed else colors.onTertiaryFixed,
        style = MaterialTheme.typography.titleLarge,
    )
}

/** Both always in sight, the one in force filled: what the photo becomes is read where it is changed. */
@Composable
private fun KeepOrNot(
    isKept: Boolean,
    toTrash: Boolean,
    onChange: () -> Unit,
) = Row(Modifier.fillMaxWidth().selectableGroup(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
    val colors = MaterialTheme.colorScheme
    Choice(
        if (isKept) R.string.photo_kept else R.string.viewer_keep,
        R.drawable.ic_check,
        isKept,
        colors.primary,
        colors.onPrimary,
        onChange,
    )
    Choice(
        if (toTrash) R.string.viewer_trash else R.string.viewer_drop,
        if (toTrash) R.drawable.ic_trash else R.drawable.ic_close,
        !isKept,
        Color.White,
        Color.Black,
        onChange,
    )
}

@Composable
private fun RowScope.Choice(
    text: Int,
    icon: Int,
    isOn: Boolean,
    color: Color,
    onColor: Color,
    onChange: () -> Unit,
) {
    val ink = if (isOn) onColor else Color.White
    Row(
        Modifier
            .weight(1f)
            .heightIn(min = 56.dp)
            .clip(CircleShape)
            .then(if (isOn) Modifier.background(color) else Modifier.border(1.dp, Color.White, CircleShape))
            .selectable(isOn, role = Role.RadioButton) { if (!isOn) onChange() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = ink)
        val style = MaterialTheme.typography.labelLarge
        Text(
            stringResource(text),
            color = ink,
            // One word on one line, even with the largest text of Android.
            autoSize = TextAutoSize.StepBased(10.sp / LocalDensity.current.fontScale.coerceAtLeast(1f), style.fontSize),
            fontWeight = if (isOn) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            style = style,
        )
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
    modifier: Modifier,
) {
    val name = stringResource(R.string.photo_name, number)
    // No button for it: who cannot pinch nor tap twice finds it in the menu of the screen reader.
    var room by remember { mutableStateOf(IntSize.Zero) }
    val zooms =
        CustomAccessibilityAction(stringResource(if (zoom.isClose) R.string.viewer_whole else R.string.viewer_zoom)) {
            zoom.toggle(Offset(room.width / 2f, room.height / 2f), room)
            true
        }
    Box(
        Modifier
            .fillMaxSize()
            .then(modifier)
            .onSizeChanged { room = it }
            // The zoom is common to all the photos: without this the next one, enlarged too, covers this one.
            .clipToBounds()
            .semantics {
                contentDescription = name
                customActions = listOf(zooms)
            }.pointerInput(Unit) { detectTapGestures(onDoubleTap = { zoom.toggle(it, size) }) }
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

/** How long the number of a new scene stays over the photos, in milliseconds. */
private const val ANNOUNCED = 1_200L

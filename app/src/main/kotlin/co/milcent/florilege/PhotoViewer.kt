package co.milcent.florilege

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import co.milcent.florilege.engine.Advice
import kotlinx.coroutines.launch

/** Zoom shared by all the photos of a scene: the same face stays in view from one photo to the next. */
internal class Zoom {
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
 * The arrows do the same for a hand that does not slide well, and keep the zoom. A line passes between two scenes.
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
    films: Films? = null,
    /** See [FileFacts]; null where nothing is known of the files. */
    albums: (suspend (id: String) -> List<String>?)? = null,
    onClose: (scene: Int) -> Unit,
) = DarkTheme {
    LightSystemIcons()
    Viewer(series, first, kept, toTrash, picture, onToggle, words, trouble, films, albums, onClose)
}

@Composable
private fun Viewer(
    series: List<Advice>,
    first: Pair<Int, Int>,
    kept: (Advice) -> Set<String>,
    toTrash: Boolean,
    picture: suspend (String, Boolean) -> Bitmap?,
    onToggle: (Advice, String) -> Unit,
    words: ((id: String) -> Int)?,
    trouble: Int?,
    films: Films?,
    albums: (suspend (id: String) -> List<String>?)?,
    onClose: (scene: Int) -> Unit,
) {
    // Still there for the next photo: that is how two of them are compared.
    var tells by rememberSaveable { mutableStateOf(false) }
    val pages = remember(series) { series.flatMapIndexed { s, scene -> scene.photos.indices.map { s to it } } }
    val pager = rememberPagerState(pages.indexOf(first).coerceAtLeast(0)) { pages.size }
    // Android may bring this screen back on other scenes.
    val (scene, photo) = pages[pager.currentPage.coerceAtMost(pages.lastIndex)]
    val advice = series[scene]
    val id = advice.photos[photo].id
    val zoom = remember { Zoom() }
    val haptics = LocalHapticFeedback.current
    var before by rememberSaveable { mutableIntStateOf(scene) }
    LaunchedEffect(scene) {
        // Another scene is another place: the zoomed detail means nothing there.
        zoom.reset()
        if (scene == before) return@LaunchedEffect
        before = scene
        haptics.performHapticFeedback(HapticFeedbackType.SegmentTick)
    }
    BackHandler { onClose(scene) }
    NewPlace()
    val border = MaterialTheme.colorScheme.primary
    val photos: @Composable (Modifier) -> Unit = { modifier ->
        Slides(pager, zoom, { pages[it].let { (s, p) -> series[s].photos[p].id } }, modifier) { page ->
            val (s, p) = pages[page]
            val shown = series[s].photos[p]
            if (shown.isVideo) {
                return@Slides FilmPage(shown, p + 1, page == pager.settledPage, films, picture)
            }
            val before = if (s > 0 && p == 0) Modifier.sceneBorder(border) else Modifier
            ZoomablePhoto(series[s].photos[p].id, p + 1, zoom, picture, before)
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
            if (tells && albums != null) {
                Box(Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState())) {
                    FileFacts(advice.photos[photo], albums)
                }
            }
            val isKept = id in kept(advice)
            if (words == null) {
                KeepOrNot(id, isKept, toTrash) {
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
            val place = if (advice.photos[photo].isVideo) R.string.film_position else R.string.viewer_position
            Arrows(pager, stringResource(place, photo + 1, advice.photos.size))
        }
    }
    val corner = @Composable {
        if (albums != null) {
            FilledTonalIconToggleButton(tells, { tells = it }, Modifier.size(48.dp)) {
                Icon(painterResource(R.drawable.ic_info), stringResource(R.string.facts))
            }
        }
    }
    FullScreen({ onClose(scene) }, photos, position, corner, controls)
}

/** One photo after the other; zoomed in, a finger moves inside the photo. */
@Composable
internal fun Slides(
    pager: PagerState,
    zoom: Zoom,
    key: (Int) -> Any,
    modifier: Modifier,
    photo: @Composable (page: Int) -> Unit,
) = HorizontalPager(
    pager,
    modifier.clipToBounds(),
    beyondViewportPageCount = 1,
    pageSpacing = SPACE,
    userScrollEnabled = !zoom.isClose,
    key = key,
) { photo(it) }

/** The same as sliding, for a hand that does not slide well. */
@Composable
internal fun Arrows(
    pager: PagerState,
    position: String,
) {
    val scope = rememberCoroutineScope()
    val go: (Int) -> Unit = { page ->
        scope.launch { pager.animateScrollToPage(page) }
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Arrow(R.drawable.ic_previous, R.string.viewer_previous, pager.currentPage > 0) { go(pager.currentPage - 1) }
        Text(position, Modifier.weight(1f), textAlign = TextAlign.Center)
        Arrow(R.drawable.ic_next, R.string.viewer_next, pager.currentPage < pager.pageCount - 1) {
            go(pager.currentPage + 1)
        }
    }
}

/** A photo as large as it can be, and what goes with it: below, or beside when the screen is on its side. */
@Composable
internal fun FullScreen(
    onBack: () -> Unit,
    photos: @Composable (Modifier) -> Unit,
    position: @Composable (Modifier) -> Unit,
    /** On the other side of the way back. */
    corner: @Composable () -> Unit = {},
    controls: @Composable (Modifier) -> Unit,
) {
    // Where all the ways back are, and far from the buttons of the scene below.
    val back = @Composable { BackButton(R.string.back, onBack) }
    Surface(Modifier.fillMaxSize(), color = Color.Black, contentColor = Color.White) {
        if (isWide()) {
            Row(Modifier.fillMaxSize().safeDrawingPadding(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f).fillMaxHeight()) {
                    photos(Modifier.fillMaxSize())
                    Box(Modifier.padding(12.dp)) { back() }
                    Box(Modifier.align(Alignment.TopEnd).padding(12.dp)) { corner() }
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
                    Box(Modifier.width(48.dp)) { corner() }
                }
                photos(Modifier.weight(1f).fillMaxWidth())
                controls(Modifier.widthIn(max = WIDEST))
            }
        }
    }
}

/** In the space before the first photo of a scene, so out of sight until the finger goes from one scene to the other. */
private fun Modifier.sceneBorder(color: Color) =
    drawBehind {
        val line = 4.dp.toPx()
        drawRoundRect(
            color,
            Offset(-(SPACE.toPx() + line) / 2, size.height * 0.1f),
            Size(line, size.height * 0.8f),
            CornerRadius(line / 2),
        )
    }

/** The clock and the battery of the phone: dark on a light screen, they would not be seen on this black one. */
@Composable
internal fun LightSystemIcons() {
    val window = LocalActivity.current?.window ?: return
    DisposableEffect(window) {
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val before = bars.isAppearanceLightStatusBars to bars.isAppearanceLightNavigationBars
        bars.isAppearanceLightStatusBars = false
        bars.isAppearanceLightNavigationBars = false
        onDispose {
            bars.isAppearanceLightStatusBars = before.first
            bars.isAppearanceLightNavigationBars = before.second
        }
    }
}

/**
 * One button for both: it slides to the other side wherever it is touched. The two words stay in sight, so what the photo
 * is and what it can become are read at once.
 */
@Composable
private fun KeepOrNot(
    id: String,
    isKept: Boolean,
    toTrash: Boolean,
    onChange: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val name = stringResource(R.string.viewer_keep)
    val no = if (toTrash) R.string.viewer_trash else R.string.photo_not_kept
    val state = stringResource(if (isKept) R.string.photo_kept else no)
    // It slides when touched, not by itself for another photo.
    val slide = remember(id) { Animatable(if (isKept) 0f else 1f) }
    LaunchedEffect(slide, isKept) { slide.animateTo(if (isKept) 0f else 1f, tween(SLIDE)) }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .clip(CircleShape)
            .background(colors.surfaceContainerHighest)
            // On its way, a second tap would send it back: old hands tap twice.
            .toggleable(isKept, role = Role.Switch) { if (!slide.isRunning) onChange() }
            .semantics {
                contentDescription = name
                stateDescription = state
            }.drawBehind {
                val gap = 4.dp.toPx()
                val half = Size(size.width / 2 - gap, size.height - 2 * gap)
                drawRoundRect(
                    lerp(colors.primary, colors.onSurface, slide.value),
                    Offset(gap + slide.value * half.width, gap),
                    half,
                    CornerRadius(half.height / 2),
                )
            },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Side(R.string.photo_kept, R.drawable.ic_check, lerp(colors.onPrimary, colors.onSurfaceVariant, slide.value))
        Side(
            no,
            if (toTrash) R.drawable.ic_trash else R.drawable.ic_close,
            lerp(colors.onSurfaceVariant, colors.surface, slide.value),
        )
    }
}

@Composable
private fun RowScope.Side(
    text: Int,
    icon: Int,
    ink: Color,
) = Row(
    Modifier.weight(1f).padding(horizontal = 16.dp, vertical = 8.dp),
    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(painterResource(icon), null, Modifier.size(20.dp), tint = ink)
    val style = MaterialTheme.typography.labelLarge
    Text(
        stringResource(text),
        color = ink,
        // On one line, even with the largest text of Android.
        autoSize = TextAutoSize.StepBased(10.sp / LocalDensity.current.fontScale.coerceAtLeast(1f), style.fontSize),
        maxLines = 1,
        style = style,
    )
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
internal fun ZoomablePhoto(
    id: String,
    number: Int,
    zoom: Zoom,
    picture: suspend (String, Boolean) -> Bitmap?,
    modifier: Modifier = Modifier,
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

/** Between two photos: wide enough for what separates two scenes. */
private val SPACE = 48.dp

/** From one side to the other, in milliseconds. */
private const val SLIDE = 250

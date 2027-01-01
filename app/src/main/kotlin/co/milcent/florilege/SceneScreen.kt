package co.milcent.florilege

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Photo
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

/**
 * One scene on its own, opened to change what is kept: slide to go to the next one. Each touch counts at
 * once, so that leaving in any way never brings the proposal back.
 */
@Composable
internal fun SceneScreen(
    series: List<Advice>,
    first: Int,
    kept: (Advice) -> Set<String>,
    alwaysExplain: Boolean,
    toTrash: Boolean,
    picture: suspend (String, Boolean) -> Bitmap?,
    onChange: (Advice, Set<String>) -> Unit,
    albums: suspend (id: String) -> List<String>?,
    films: Films? = null,
    /** Where each scene is answered on its own: it leaves [series]. */
    onDone: ((Advice) -> Unit)? = null,
    onLeave: (Int) -> Unit,
) {
    val pager = rememberPagerState(first) { series.size }
    val scope = rememberCoroutineScope()
    var explain by rememberSaveable { mutableStateOf(alwaysExplain) }
    // The scene and the photo shown full screen; still there when the phone is turned.
    var enlarged by rememberSaveable { mutableStateOf<Pair<Int, Int>?>(null) }
    val current = pager.currentPage.coerceAtMost(series.lastIndex)
    BackHandler { onLeave(current) }
    val toggle = { scene: Advice, id: String ->
        val now = kept(scene)
        onChange(scene, if (id in now) now - id else now + id)
    }
    val shown = enlarged
    if (shown != null) {
        PhotoViewer(series, shown, kept, toTrash, picture, toggle, films = films, albums = albums) { scene ->
            enlarged = null
            pager.requestScrollToPage(scene)
        }
        return
    }
    val advice = series[current]
    val haptics = LocalHapticFeedback.current
    val taps = LocalTaps.current
    // On to the next scene, as a slide does; after the last one, the series is ready for its OK.
    val decide: (Set<String>) -> Unit = { choice ->
        // The same buttons, but for a scene that nobody has seen yet.
        taps.changed()
        haptics.performHapticFeedback(HapticFeedbackType.Confirm)
        onChange(advice, choice)
        if (onDone != null) {
            onDone(advice)
        } else if (current < series.lastIndex) {
            scope.launch { pager.animateScrollToPage(current + 1) }
        } else {
            onLeave(current)
        }
    }
    val position: @Composable () -> Unit = {
        if (series.size > 1) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Arrow(R.drawable.ic_previous, R.string.scene_previous, current > 0) {
                    scope.launch { pager.animateScrollToPage(current - 1) }
                }
                Text(
                    stringResource(R.string.scene_position, current + 1, series.size),
                    Modifier.weight(1f),
                    textAlign = TextAlign.Center,
                )
                Arrow(R.drawable.ic_next, R.string.scene_next, current < series.lastIndex) {
                    scope.launch { pager.animateScrollToPage(current + 1) }
                }
            }
        }
    }
    val wide = isWide()
    // Then the photos need all the room: only what goes on stays in sight.
    val isLarge = !wide && LocalDensity.current.fontScale > LARGE
    val header = @Composable { Header(R.string.vote_title, R.string.back) { onLeave(current) } }
    val done: @Composable () -> Unit = {
        val none = kept(advice).isEmpty()
        BigButton(if (none) R.string.vote_done_none else R.string.vote_done) { decide(kept(advice)) }
    }
    val all: @Composable (Modifier) -> Unit = {
        SmallButton(
            R.drawable.ic_keep_all,
            R.string.vote_all,
            it,
        ) { decide(advice.photos.mapTo(HashSet()) { p -> p.id }) }
    }
    val none: @Composable (Modifier) -> Unit = {
        SmallButton(R.drawable.ic_trash, R.string.vote_none, it) { decide(emptySet()) }
    }
    val photos: @Composable (Modifier) -> Unit = { modifier ->
        HorizontalPager(pager, modifier, pageSpacing = 16.dp, key = { series[it].key }) { page ->
            SceneGrid(
                series[page],
                kept(series[page]),
                explain,
                isLarge,
                series.size > 1,
                isAtOnce = onDone != null,
                picture,
                albums,
                onToggle = { toggle(series[page], it) },
                onEnlarge = { enlarged = page to it },
                onExplain = {
                    // The button stays where it is: tapped twice, it would close at once what it opens.
                    taps.changed()
                    explain = !explain
                },
                // On its side the height is for the photos: it goes up with them.
                header = { if (wide || isLarge) header() },
                footer = {
                    if (isLarge) {
                        all(Modifier.fillMaxWidth())
                        none(Modifier.fillMaxWidth())
                    }
                },
            )
        }
    }
    Framed(content = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (!wide && !isLarge) header()
            photos(Modifier.weight(1f))
        }
    }) {
        position()
        done()
        if (wide) {
            all(Modifier.fillMaxWidth())
            none(Modifier.fillMaxWidth())
        } else if (!isLarge) {
            Pair(all, none)
        }
    }
}

@Composable
private fun SceneGrid(
    advice: Advice,
    kept: Set<String>,
    explain: Boolean,
    isLarge: Boolean,
    canSlide: Boolean,
    isAtOnce: Boolean,
    picture: suspend (String, Boolean) -> Bitmap?,
    albums: suspend (id: String) -> List<String>?,
    onToggle: (String) -> Unit,
    onEnlarge: (Int) -> Unit,
    onExplain: () -> Unit,
    header: @Composable () -> Unit,
    footer: @Composable () -> Unit,
) {
    val isFilm = advice.photos.first().isVideo
    // Versions of a photo or of a video: its file is all there is to compare.
    val areFiles = isFilm || advice.isCopies
    val toggle = @Composable {
        if (!isFilm) {
            SmallButton(
                R.drawable.ic_info,
                if (explain) R.string.explain_hide else R.string.explain_show,
                Modifier.fillMaxWidth(),
                onExplain,
            )
        }
    }
    LazyVerticalGrid(
        Across(150.dp, maxOf(2, minOf(advice.photos.size, 4))),
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // This goes up with the photos: with a large text they need the room.
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                header()
                Text(moment(advice.photos.first().takenAt), style = MaterialTheme.typography.titleLarge)
                val text = stringResource(if (isFilm) R.string.vote_text_films else R.string.vote_text)
                val more =
                    listOfNotNull(R.string.vote_at_once.takeIf { isAtOnce }, R.string.vote_slide.takeIf { canSlide })
                Text((listOf(text) + more.map { stringResource(it) }).joinToString(" "))
                // Above the photos: below them, what it opens would push it out of sight.
                if (!isLarge) toggle()
            }
        }
        itemsIndexed(advice.photos, key = { _, photo -> photo.id }) { index, photo ->
            Column {
                PhotoTile(
                    number = index + 1,
                    photo = photo,
                    ratio =
                        if (photo.width > 0 &&
                            photo.height > 0
                        ) {
                            photo.width.toFloat() / photo.height
                        } else {
                            1f
                        },
                    kept = photo.id in kept,
                    picture = picture,
                    onToggle = { onToggle(photo.id) },
                    onEnlarge = { onEnlarge(index) },
                )
                // Without them, nothing would tell two versions apart.
                if (areFiles) FileFacts(photo, albums, Modifier.padding(8.dp))
                if (explain && !isFilm) PhotoDetail(photo, advice, albums, hasFile = !areFiles)
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                // The photos first.
                if (isLarge) toggle()
                footer()
            }
        }
    }
}

/** "14 July 2019, 7 years ago": the date is what brings the memory back. */
@Composable
internal fun moment(takenAt: Long): String {
    val years = ChronoUnit.YEARS.between(dayOf(takenAt), LocalDate.now()).toInt()
    return if (years <
        1
    ) {
        fullDate(takenAt)
    } else {
        fullDate(takenAt) + pluralStringResource(R.plurals.years_ago, years, years)
    }
}

/** "14 July 2019". */
@Composable
internal fun fullDate(takenAt: Long): String =
    firstOfMonth(DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).format(dayOf(takenAt)))

/** The library gives the local time of the photo as if it were UTC. */
private fun dayOf(takenAt: Long) = Instant.ofEpochMilli(takenAt).atZone(ZoneOffset.UTC).toLocalDate()

/** In French, "1er juin": Android writes "1 juin". */
@Composable
internal fun firstOfMonth(date: String): String =
    if (LocalConfiguration.current.locales[0].language == "fr") {
        date.replace(Regex("(^|\\s)1(?=\\s\\p{L})")) { it.value + "er" }
    } else {
        date
    }

internal val Photo.called: Int get() = if (isVideo) R.string.film_name else R.string.photo_name

@Composable
private fun PhotoTile(
    number: Int,
    photo: Photo,
    ratio: Float,
    kept: Boolean,
    picture: suspend (String, Boolean) -> Bitmap?,
    onToggle: () -> Unit,
    onEnlarge: () -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val name = stringResource(photo.called, number)
    val state = stringResource(if (kept) R.string.photo_kept else R.string.photo_not_kept)
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // The mark goes around and below: the photo itself is seen whole.
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(if (kept) colors.primary else colors.surfaceContainerHigh)
                .toggleable(kept, role = Role.Checkbox) {
                    haptics.performHapticFeedback(toggleFeedback(it))
                    onToggle()
                }.semantics {
                    contentDescription = name
                    stateDescription = state
                }.padding(6.dp),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(ratio.coerceIn(0.5f, 2f))
                    .clip(RoundedCornerShape(16.dp)),
            ) {
                Photo(photo.id, false, picture, ContentScale.Crop)
                if (photo.isVideo) FilmMark(photo, Modifier.align(Alignment.BottomStart).padding(8.dp))
            }
            // A word as well as a color.
            Text(
                if (kept) "✓ $state" else state,
                Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                color = if (kept) colors.onPrimary else colors.onSurfaceVariant,
            )
        }
        // Read out with the number: the same word under each photo says nothing without the picture.
        val open = if (photo.isVideo) R.string.film_play else R.string.photo_zoom
        val enlarge = stringResource(open) + ", " + name
        SmallButton(
            if (photo.isVideo) R.drawable.ic_play else R.drawable.ic_enlarge,
            open,
            Modifier.fillMaxWidth().semantics { contentDescription = enlarge },
            onEnlarge,
        )
    }
}

@Composable
internal fun Photo(
    id: String,
    large: Boolean,
    picture: suspend (String, Boolean) -> Bitmap?,
    scale: ContentScale,
    modifier: Modifier = Modifier,
) {
    var missing by remember(id) { mutableStateOf(false) }
    val bitmap by produceState<Bitmap?>(null, id, large) {
        // The network may be back in a moment: tried again as long as the photo is on screen.
        while (true) {
            value = picture(id, large) ?: value
            missing = value == null
            if (!missing) break
            delay(RETRY)
        }
    }
    // Most photos are ready: a spinner for an instant would only flicker.
    val slow by produceState(false, id) {
        delay(400)
        value = true
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val loaded = bitmap
        if (loaded == null) {
            if (missing) {
                Text(stringResource(R.string.photo_missing), Modifier.padding(8.dp), textAlign = TextAlign.Center)
            } else if (slow) {
                CircularProgressIndicator()
            }
        } else {
            val image = remember(loaded) { loaded.asImageBitmap() }
            Image(image, null, Modifier.fillMaxSize(), contentScale = scale)
        }
    }
}

private const val RETRY = 5_000L

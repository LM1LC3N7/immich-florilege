package co.milcent.florilege

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Reason
import kotlinx.coroutines.delay

/**
 * The next scenes with the choice already made: one OK for all of them. Touching a scene opens it, for the
 * few times the person would rather keep another photo.
 */
@Composable
internal fun SeriesScreen(
    state: UiState,
    actions: Actions,
    onHome: () -> Unit,
) {
    val series = state.series
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val haptics = LocalHapticFeedback.current
    val list = remember(series.first().key) { LazyGridState() }
    // The next series comes at the same place: a hand that taps twice must not accept it unseen. Coming back from a
    // scene is not another series: there the OK counts at once.
    var seen by remember(series.first().key) { mutableStateOf(false) }
    LaunchedEffect(series.first().key) {
        delay(LOOK)
        seen = true
    }
    // The last scenes of a library: the search may go on for long without finding another one.
    var hasWaited by remember(series.first().key) { mutableStateOf(false) }
    LaunchedEffect(series.first().key) {
        delay(PATIENCE)
        hasWaited = true
    }
    val canAccept = state.canAccept || hasWaited
    NewPlace(series.first().key)
    // The photo shown full screen from here, by its scene and its place in it.
    var enlarged by rememberSaveable { mutableStateOf<Pair<Int, Int>?>(null) }
    enlarged?.takeIf { it.first <= series.lastIndex }?.let { shown ->
        val toggle = { scene: Advice, id: String ->
            val now = state.kept(scene)
            actions.change(scene, if (id in now) now - id else now + id)
        }
        PhotoViewer(series, shown, state::kept, state.trash, actions.picture, toggle, albums = actions.albumsOf) {
            if (it != shown.first) list.requestScrollToItem(it + 1)
            enlarged = null
        }
        return
    }
    val scene = series.indexOfFirst { it.key == opened }
    if (scene >= 0) {
        SceneScreen(
            series,
            scene,
            state::kept,
            state.alwaysExplain,
            state.trash,
            actions.picture,
            actions.change,
            actions.albumsOf,
            onLeave = {
                // Back to the scene last seen, below the title.
                if (it != scene) list.requestScrollToItem(it + 1)
                opened = null
            },
        )
        return
    }
    BackHandler(onBack = onHome)
    val wide = isWide()
    // The way back stays in sight, unless the height is all for the photos.
    val header = @Composable { Header(R.string.series_title, R.string.home, onHome) }
    // Those the person has not come to yet: the OK is for them too.
    var end by remember(series.first().key) { mutableStateOf<Int?>(null) }
    LaunchedEffect(list) {
        snapshotFlow { list.lastSeen() }.collect { if (it != null) end = maxOf(end ?: 0, it) }
    }
    // Nothing is said for the instant before the list is laid out.
    val unseen = end?.let { series.size - it } ?: 0
    Framed(content = { modifier ->
        Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (!wide) header()
            LazyVerticalGrid(
                GridCells.Adaptive(CARD),
                Modifier.weight(1f),
                list,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (wide) header()
                        state.selection?.let {
                            Text(partName(it, state.isLocal), style = MaterialTheme.typography.titleLarge)
                        }
                        Text(stringResource(R.string.series_text))
                        if (state.albumGone) Trouble(R.string.album_gone)
                        if (state.tellsLater) Trouble(R.string.series_later)
                        if (state.notSaved) Trouble(R.string.not_saved)
                        state.trashTrouble?.let { Trouble(it.message()) }
                        if (state.connectionLost) Trouble(R.string.series_lost)
                        val renew: @Composable (Modifier) -> Unit = {
                            SmallButton(R.drawable.ic_renew, R.string.series_renew, it, actions.renew)
                        }
                        if (state.canGoBack) {
                            Pair(renew) {
                                SmallButton(R.drawable.ic_undo, R.string.vote_back, it, actions.goBack)
                            }
                        } else {
                            renew(Modifier.fillMaxWidth())
                        }
                    }
                }
                itemsIndexed(series, key = { _, it -> it.key }) { index, advice ->
                    val position = stringResource(R.string.scene_position, index + 1, series.size)
                    SceneCard(advice, position, state.kept(advice), state.trash, actions.picture, {
                        enlarged = index to it
                    }) { opened = advice.key }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    // The trial says it by the OK already.
                    if (state.trash) SafetyNote(state)
                }
            }
        }
    }) {
        if (!state.seriesReady) {
            LinearProgressIndicator({ series.size.toFloat() / state.seriesSize }, Modifier.fillMaxWidth())
            if (canAccept) Text(stringResource(R.string.series_more), style = MaterialTheme.typography.bodyMedium)
        }
        if (canAccept) {
            // Said before the OK, not after.
            if (unseen > 0) Text(pluralStringResource(R.plurals.series_unseen, unseen, unseen))
            if (!state.trash) Text(stringResource(R.string.series_trial))
            val spare = series.sumOf { it.photos.size - state.kept(it).size }
            if (state.trash && spare > 0) Text(pluralStringResource(R.plurals.series_to_trash, spare, spare))
            BigButton(
                if (series.size == 1) {
                    stringResource(R.string.series_ok_one)
                } else {
                    pluralStringResource(R.plurals.series_ok, series.size, series.size)
                },
            ) {
                if (seen) {
                    haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                    actions.accept(series)
                }
            }
        } else {
            // Not a disabled button, too pale to be read.
            Box(Modifier.fillMaxWidth().heightIn(min = 56.dp), contentAlignment = Alignment.Center) {
                Text(stringResource(R.string.series_wait, series.size, state.seriesSize))
            }
        }
    }
}

/** Most often others come by then, and one OK is enough for all of them. */
internal const val PATIENCE = 5_000L

/** What goes wrong, without stopping anything. */
@Composable
internal fun Trouble(text: Int) =
    Text(
        stringResource(text),
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.tertiaryContainer, RoundedCornerShape(20.dp))
            .padding(16.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.onTertiaryContainer,
    )

@Composable
internal fun SceneCard(
    advice: Advice,
    position: String,
    kept: Set<String>,
    toTrash: Boolean,
    picture: suspend (String, Boolean) -> Bitmap?,
    onEnlarge: (Int) -> Unit,
    onOpen: () -> Unit,
) {
    val photos = advice.photos
    val isFilm = photos.first().isVideo
    // The same picture each time: only its size tells the versions apart.
    val areVersions = isFilm || advice.isCopies
    val change = stringResource(R.string.series_change)
    val colors = MaterialTheme.colorScheme
    Card(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = change, role = Role.Button, onClick = onOpen),
        shape = RoundedCornerShape(32.dp),
        colors =
            CardDefaults.cardColors(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                MaterialTheme.colorScheme.onSurface,
            ),
    ) {
        Column(Modifier.padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Slides(advice, position, kept, toTrash, picture, onEnlarge)
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(position, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                if (advice.isNarrow) {
                    Text(
                        stringResource(R.string.series_check),
                        Modifier
                            .background(colors.tertiaryContainer, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        color = colors.onTertiaryContainer,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                val title =
                    if (areVersions && !isFilm) {
                        stringResource(R.string.series_copies)
                    } else {
                        moment(photos.first().takenAt)
                    }
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(
                    if (kept.isEmpty()) {
                        stringResource(R.string.series_none, photos.size)
                    } else {
                        pluralStringResource(R.plurals.series_kept, kept.size, kept.size, photos.size)
                    } +
                        (if (advice.isNarrow) tipping(advice) else "") +
                        (if (advice.isVaried) stringResource(R.string.series_varied) else "") +
                        if (advice.isRare) stringResource(R.string.series_rare) else "",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (areVersions) photos.forEach { Version(it, it.id in kept, toTrash) }
            }
            // The whole card opens it too, but nothing says so.
            val compare =
                pluralStringResource(
                    when {
                        !areVersions -> R.plurals.series_compare
                        advice.isCopies -> R.plurals.videos_compare
                        else -> R.plurals.videos_compare_takes
                    },
                    photos.size,
                    photos.size,
                )
            val said = "$compare, $position"
            SmallButton(
                R.drawable.ic_compare,
                compare,
                // Read out with the set: the same words are on each card.
                Modifier.padding(horizontal = 14.dp).fillMaxWidth().semantics { contentDescription = said },
                onOpen,
            )
        }
    }
}

/** One version of a photo or of a video, and what becomes of it. */
@Composable
private fun Version(
    film: Photo,
    isKept: Boolean,
    toTrash: Boolean,
) = Row(
    Modifier.semantics(mergeDescendants = true) {},
    horizontalArrangement = Arrangement.spacedBy(8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    val state = stringResource(if (isKept) R.string.photo_kept else R.string.photo_not_kept)
    val mark = Modifier.semantics { contentDescription = state }
    if (isKept) Tick(24.dp, mark) else Leaving(24.dp, toTrash, mark)
    Column {
        Text(fileSize(film), fontWeight = if (isKept) FontWeight.SemiBold else null)
        // A copy often has the date when it was received.
        if (!film.isVideo) Text(fullDate(film.takenAt), style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * The photos of a scene, to be slid in the card itself, the kept one first in sight; the next one shows at the edge.
 * Below, all of them, small: the OK is for these too.
 */
@Composable
private fun Slides(
    advice: Advice,
    position: String,
    kept: Set<String>,
    toTrash: Boolean,
    picture: suspend (String, Boolean) -> Bitmap?,
    onEnlarge: (Int) -> Unit,
) {
    val photos = advice.photos
    val first = photos.indexOfFirst { it.id in kept }.coerceAtLeast(0)
    val pager = rememberPagerState(first) { photos.size }
    // Upright photos get an upright place: cut to a square, they often lose a head.
    val isTall = photos[first].isTall
    val enlarge = stringResource(if (photos[first].isVideo) R.string.film_play else R.string.photo_zoom)
    val tile: @Composable (Int, Modifier, Dp, Boolean?) -> Unit = { index, modifier, corner, isPlaceTall ->
        val photo = photos[index]
        val name = stringResource(photo.called, index + 1) + ", " + position
        val state = stringResource(if (photo.id in kept) R.string.photo_kept else R.string.photo_not_kept)
        val touched =
            modifier
                .clip(RoundedCornerShape(corner))
                .clickable(onClickLabel = enlarge, role = Role.Button) { onEnlarge(index) }
                .semantics {
                    contentDescription = name
                    stateDescription = state
                }
        Tile(photo, photo.id in kept, toTrash, picture, touched, isPlaceTall)
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val width = maxWidth * if (isTall) 0.64f else 0.82f
        HorizontalPager(
            pager,
            Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(horizontal = (maxWidth - width) / 2),
            pageSize = PageSize.Fixed(width),
            beyondViewportPageCount = 1,
            pageSpacing = 8.dp,
            key = { photos[it].id },
        ) { tile(it, Modifier.fillMaxWidth().aspectRatio(if (isTall) 0.8f else 1.4f), 24.dp, isTall) }
    }
    FlowRow(
        // The same photos: read out once is enough.
        Modifier.padding(horizontal = 14.dp).fillMaxWidth().clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        for (index in photos.indices.take(MOST)) {
            val isShown = index == pager.currentPage
            val line = if (isShown) MaterialTheme.colorScheme.primary else Color.Transparent
            tile(index, Modifier.size(SMALL).border(3.dp, line, RoundedCornerShape(16.dp)), 16.dp, null)
        }
    }
}

@Composable
private fun Tile(
    photo: Photo,
    kept: Boolean,
    toTrash: Boolean,
    picture: suspend (String, Boolean) -> Bitmap?,
    modifier: Modifier,
    isPlaceTall: Boolean?,
) {
    val colors = MaterialTheme.colorScheme
    // Whole when its place has another shape. Small, it is only there to be told from the others.
    val scale = if (isPlaceTall == null || photo.isTall == isPlaceTall) ContentScale.Crop else ContentScale.Fit
    Box(modifier.background(colors.surfaceContainerHighest)) {
        Photo(photo.id, false, picture, scale, Modifier.alpha(if (kept) 1f else PALE))
        val mark = Modifier.align(Alignment.BottomEnd).padding(if (isPlaceTall == null) 5.dp else 8.dp)
        val size = if (isPlaceTall == null) 22.dp else 32.dp
        if (kept) Tick(size, mark) else Leaving(size, toTrash, mark)
        if (photo.isVideo && isPlaceTall != null) FilmMark(photo, Modifier.align(Alignment.BottomStart).padding(8.dp))
    }
}

internal val Photo.isTall: Boolean get() = height > width

/** How many scenes were on screen up to now, the title being the first line; null before the list is laid out. */
private fun LazyGridState.lastSeen(): Int? {
    val end = layoutInfo.viewportEndOffset
    val items = layoutInfo.visibleItemsInfo
    if (items.isEmpty()) return null
    // The photos are at the top of the card, up to nine of them: most of it must have been there.
    return items.lastOrNull { it.offset.y + it.size.height * 3 / 4 <= end }?.index ?: 0
}

/** Photos that are not kept: pale, but still to be judged. */
internal const val PALE = 0.6f

/** Photos shown for a scene without opening it: nothing goes to the trash unseen. */
private const val MOST = 15

/** Of the small ones, large enough for a finger: five side by side on most phones. */
private val SMALL = 58.dp

/** Time to see that the photos have changed, in milliseconds. Old hands tap twice slowly. */
internal const val LOOK = 1_000L

/** Two scenes side by side on a phone on its side, one when it is upright. */
internal val CARD = 240.dp

package co.milcent.florilege

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Photo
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
    NewPlace(series.first().key)
    val scene = series.indexOfFirst { it.key == opened }
    if (scene >= 0) {
        SceneScreen(
            series,
            scene,
            state::kept,
            state.alwaysExplain,
            actions.picture,
            actions.change,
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
                    SceneCard(advice, position, state.kept(advice), state.trash, actions.picture) {
                        opened = advice.key
                    }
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
        }
        if (state.canAccept) {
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
private fun SceneCard(
    advice: Advice,
    position: String,
    kept: Set<String>,
    toTrash: Boolean,
    picture: suspend (String, Boolean) -> Bitmap?,
    onOpen: () -> Unit,
) {
    // The kept ones first: they are what the person has to look at.
    val photos = advice.photos.sortedBy { it.id !in kept }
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
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // The first one is larger, so that it can be judged without opening the scene. Upright photos get an upright
            // place: cut to a square, they often lose a head.
            val isTall = photos[0].isTall
            val beside = photos.subList(1, minOf(1 + BESIDE, photos.size))
            val under = photos.drop(1 + BESIDE).take(MOST - 1 - BESIDE)
            val shape = Modifier.fillMaxWidth().aspectRatio(if (isTall) 1.125f else 1.6f)
            Row(shape, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val large = Modifier.weight(if (isTall) 2f else 2.1f).fillMaxHeight()
                Tile(photos[0], photos[0].id in kept, toTrash, picture, large, 24.dp, isTall)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    beside.forEach { photo ->
                        val small = Modifier.weight(1f).fillMaxWidth()
                        Tile(photo, photo.id in kept, toTrash, picture, small, 16.dp, isTall)
                    }
                }
            }
            // The OK is for these too: they are all here.
            under.chunked(ACROSS).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { photo ->
                        val small = Modifier.weight(1f).aspectRatio(if (isTall) 0.8f else 1.25f)
                        Tile(photo, photo.id in kept, toTrash, picture, small, 16.dp, isTall)
                    }
                    repeat(ACROSS - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
            // Too many for a card: a real button, for a small number in a corner is easily missed.
            if (photos.size > MOST) {
                SmallButton(
                    R.drawable.ic_enlarge,
                    pluralStringResource(R.plurals.series_all, photos.size, photos.size),
                    Modifier.fillMaxWidth(),
                    onOpen,
                )
            }
            Column(Modifier.padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
                Text(moment(advice.photos.first().takenAt), fontWeight = FontWeight.SemiBold)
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
            }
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
    corner: Dp,
    isPlaceTall: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    // Whole when its place has another shape.
    val scale = if (photo.isTall == isPlaceTall) ContentScale.Crop else ContentScale.Fit
    Box(modifier.clip(RoundedCornerShape(corner)).background(colors.surfaceContainerHighest)) {
        Photo(photo.id, false, picture, scale, Modifier.alpha(if (kept) 1f else PALE))
        val mark = Modifier.align(Alignment.BottomEnd).padding(8.dp)
        val size = if (corner > 20.dp) 32.dp else 24.dp
        if (kept) Tick(size, mark) else Leaving(size, toTrash, mark)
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
private const val MOST = 9

/** Of these, beside the large one, then across in the rows below. */
private const val BESIDE = 2
private const val ACROSS = 3

/** Time to see that the photos have changed, in milliseconds. Old hands tap twice slowly. */
internal const val LOOK = 1_000L

/** Two scenes side by side on a phone on its side, one when it is upright. */
private val CARD = 240.dp

package co.milcent.florilege

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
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
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import co.milcent.florilege.engine.Advice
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
    Framed(content = { modifier ->
        LazyVerticalGrid(
            GridCells.Adaptive(CARD),
            modifier,
            list,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Header(R.string.series_title, R.string.home, onHome)
                    if (state.answered > 0) {
                        Text(
                            pluralStringResource(R.plurals.series_total, state.answered, state.answered),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Text(stringResource(R.string.series_text))
                    if (state.notSaved) Trouble(R.string.not_saved)
                    state.trashTrouble?.let { Trouble(it.message()) }
                    if (state.connectionLost) Trouble(R.string.series_lost)
                    val renew: @Composable (Modifier) -> Unit = {
                        SmallButton(R.drawable.ic_renew, R.string.series_renew, it, actions.renew)
                    }
                    if (state.canGoBack) {
                        Pair(renew) { SmallButton(R.drawable.ic_undo, R.string.vote_back, it, actions.goBack) }
                    } else {
                        renew(Modifier.fillMaxWidth())
                    }
                }
            }
            itemsIndexed(series, key = { _, it -> it.key }) { index, advice ->
                val position = stringResource(R.string.scene_position, index + 1, series.size)
                SceneCard(advice, position, state.kept(advice), actions.picture) { opened = advice.key }
            }
            item(span = { GridItemSpan(maxLineSpan) }) {
                SafetyNote(state)
            }
        }
    }) {
        if (!state.seriesReady) {
            LinearProgressIndicator({ series.size.toFloat() / state.seriesSize }, Modifier.fillMaxWidth())
        }
        if (state.canAccept) {
            // Said before the OK, not after.
            val spare = series.sumOf { it.photos.size - state.kept(it).size }
            if (state.trash && spare > 0) Text(pluralStringResource(R.plurals.series_to_trash, spare, spare))
            BigButton(pluralStringResource(R.plurals.series_ok, series.size, series.size)) {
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
    /** Only read out: two scenes of the same day would sound the same. */
    position: String,
    kept: Set<String>,
    picture: suspend (String, Boolean) -> Bitmap?,
    onOpen: () -> Unit,
) {
    // The kept ones first: they are what the person has to look at.
    val photos = advice.photos.sortedBy { it.id !in kept }
    val change = stringResource(R.string.series_change)
    Card(
        Modifier
            .fillMaxWidth()
            .clickable(onClickLabel = change, role = Role.Button, onClick = onOpen)
            .semantics { stateDescription = position },
        shape = RoundedCornerShape(32.dp),
        colors =
            CardDefaults.cardColors(
                MaterialTheme.colorScheme.surfaceContainerHigh,
                MaterialTheme.colorScheme.onSurface,
            ),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            // The first one is larger, so that it can be judged without opening the scene.
            Row(Modifier.fillMaxWidth().aspectRatio(1.6f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tile(photos[0].id, photos[0].id in kept, 0, picture, Modifier.weight(2.1f).fillMaxHeight(), 24.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    photos.subList(1, minOf(TILES, photos.size)).forEachIndexed { index, photo ->
                        val more = if (index == TILES - 2) photos.size - TILES else 0
                        Tile(photo.id, photo.id in kept, more, picture, Modifier.weight(1f).fillMaxWidth(), 16.dp)
                    }
                }
            }
            Column(Modifier.padding(horizontal = 6.dp)) {
                Text(moment(advice.photos.first().takenAt), fontWeight = FontWeight.SemiBold)
                Text(
                    if (kept.isEmpty()) {
                        stringResource(R.string.series_none, photos.size)
                    } else {
                        pluralStringResource(R.plurals.series_kept, kept.size, kept.size, photos.size)
                    } +
                        (if (advice.isNarrow) stringResource(R.string.series_narrow) + tipping(advice) else "") +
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
    id: String,
    kept: Boolean,
    more: Int,
    picture: suspend (String, Boolean) -> Bitmap?,
    modifier: Modifier,
    corner: Dp,
) {
    val colors = MaterialTheme.colorScheme
    Box(modifier.clip(RoundedCornerShape(corner))) {
        Photo(id, false, picture, ContentScale.Crop, Modifier.alpha(if (kept) 1f else 0.4f))
        if (kept) Tick(if (corner > 20.dp) 32.dp else 24.dp, Modifier.align(Alignment.BottomEnd).padding(8.dp))
        if (more > 0) {
            Text(
                "+$more",
                Modifier
                    .align(Alignment.TopEnd)
                    .background(colors.surface, RoundedCornerShape(bottomStart = 12.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                color = colors.onSurface,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

/** Photos shown for a scene without opening it. */
private const val TILES = 3

/** Time to see that the photos have changed, in milliseconds. Old hands tap twice slowly. */
internal const val LOOK = 1_000L

/** Two scenes side by side on a phone on its side, one when it is upright. */
private val CARD = 240.dp

package co.milcent.immichtri

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import co.milcent.immichtri.engine.Advice
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.temporal.ChronoUnit

/** One scene. The advice stays hidden unless asked for: the answer must be the person's own. */
@Composable
internal fun VoteScreen(
    advice: Advice,
    state: UiState,
    actions: Actions,
    onResults: () -> Unit,
    onOptions: () -> Unit,
) = key(advice.photos.first().id) {
    var kept by remember { mutableStateOf(emptySet<String>()) }
    var explain by remember { mutableStateOf(state.alwaysExplain) }
    // Once seen, it still counts as seen after being hidden again.
    var seen by remember { mutableStateOf(explain) }
    var enlarged by remember { mutableStateOf<Int?>(null) }
    val grid = rememberLazyGridState()
    val toggle = { id: String -> kept = if (id in kept) kept - id else kept + id }
    val first = enlarged
    if (first != null) {
        PhotoViewer(advice.photos.map { it.id }, first, kept, actions.picture, toggle) { enlarged = null }
    } else {
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LazyVerticalGrid(
                GridCells.Adaptive(150.dp),
                Modifier.weight(1f),
                state = grid,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                // Only the two buttons stay in place: with a large text the photos need the room.
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                stringResource(
                                    R.string.vote_progress,
                                    state.seriesDone + 1,
                                    state.seriesSize,
                                ),
                                Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            TextButton(onResults) { Text(stringResource(R.string.results)) }
                        }
                        Title(R.string.vote_title)
                        Text(moment(advice.photos.first().takenAt), style = MaterialTheme.typography.titleLarge)
                        Text(stringResource(R.string.vote_text))
                    }
                }
                itemsIndexed(advice.photos, key = { _, photo -> photo.id }) { index, photo ->
                    Column {
                        PhotoTile(
                            number = index + 1,
                            id = photo.id,
                            ratio =
                                if (photo.width > 0 &&
                                    photo.height > 0
                                ) {
                                    photo.width.toFloat() / photo.height
                                } else {
                                    1f
                                },
                            kept = photo.id in kept,
                            picture = actions.picture,
                            onToggle = { toggle(photo.id) },
                            onEnlarge = { enlarged = index },
                        )
                        if (explain) PhotoDetail(photo, advice)
                    }
                }
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Column {
                        TextButton({
                            explain = !explain
                            seen = true
                        }) { Text(stringResource(if (explain) R.string.explain_hide else R.string.explain_show)) }
                        TextButton(onOptions) { Text(stringResource(R.string.options)) }
                        if (state.canGoBack) TextButton(actions.goBack) { Text(stringResource(R.string.vote_back)) }
                        Text(stringResource(R.string.trial_note), style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            BigButton(R.string.vote_done, enabled = kept.isNotEmpty()) { actions.answer(kept, seen) }
            SecondButton(R.string.vote_all) { actions.answer(advice.photos.mapTo(HashSet()) { it.id }, seen) }
        }
    }
}

/** "14 July 2019, 7 years ago": the date is what brings the memory back. */
@Composable
private fun moment(takenAt: Long): String {
    // The library gives the local time of the photo as if it were UTC.
    val date = Instant.ofEpochMilli(takenAt).atZone(ZoneOffset.UTC).toLocalDate()
    val text = DateTimeFormatter.ofLocalizedDate(FormatStyle.LONG).format(date)
    val years = ChronoUnit.YEARS.between(date, LocalDate.now()).toInt()
    return if (years < 1) text else text + pluralStringResource(R.plurals.years_ago, years, years)
}

@Composable
private fun PhotoTile(
    number: Int,
    id: String,
    ratio: Float,
    kept: Boolean,
    picture: suspend (String, Boolean) -> Bitmap?,
    onToggle: () -> Unit,
    onEnlarge: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val name = stringResource(R.string.photo_name, number)
    val state = stringResource(if (kept) R.string.photo_kept else R.string.photo_not_kept)
    val colors = MaterialTheme.colorScheme
    Column {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(ratio.coerceIn(0.6f, 1.8f))
                .clip(shape)
                .border(if (kept) 6.dp else 1.dp, if (kept) colors.primary else colors.onSurfaceVariant, shape)
                .toggleable(kept, role = Role.Checkbox) { onToggle() }
                .semantics {
                    contentDescription = name
                    stateDescription = state
                },
        ) {
            Photo(id, false, picture, ContentScale.Crop)
            if (kept) {
                // A word as well as a color.
                Text(
                    "✓ " + stringResource(R.string.photo_kept),
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(colors.primary)
                        .padding(8.dp),
                    color = colors.onPrimary,
                )
            }
        }
        TextButton(onEnlarge, Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text(stringResource(R.string.photo_zoom), style = MaterialTheme.typography.bodyMedium)
        }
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
    val bitmap by produceState<Bitmap?>(null, id, large) { value = picture(id, large) }
    // Most photos are ready: a spinner for an instant would only flicker.
    val slow by produceState(false, id) {
        delay(400)
        value = true
    }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val loaded = bitmap
        if (loaded == null) {
            if (slow) CircularProgressIndicator()
        } else {
            val image = remember(loaded) { loaded.asImageBitmap() }
            Image(image, null, Modifier.fillMaxSize(), contentScale = scale)
        }
    }
}

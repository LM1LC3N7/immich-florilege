package co.milcent.immichtri

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import co.milcent.immichtri.engine.Advice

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
    var enlarged by remember { mutableStateOf<String?>(null) }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LazyVerticalGrid(
            GridCells.Adaptive(150.dp),
            Modifier.weight(1f),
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
                                state.answered + 1,
                                maxOf(TriViewModel.GOAL, state.answered + 1),
                            ),
                            Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onResults) { Text(stringResource(R.string.results)) }
                    }
                    Title(R.string.vote_title)
                    Text(stringResource(R.string.vote_text))
                }
            }
            itemsIndexed(advice.photos, key = { _, photo -> photo.id }) { index, photo ->
                Column {
                    PhotoTile(
                        number = index + 1,
                        id = photo.id,
                        ratio = if (photo.width > 0 && photo.height > 0) photo.width.toFloat() / photo.height else 1f,
                        kept = photo.id in kept,
                        picture = actions.picture,
                        onToggle = { kept = if (photo.id in kept) kept - photo.id else kept + photo.id },
                        onEnlarge = { enlarged = photo.id },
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
    enlarged?.let { Enlarged(it, actions.picture) { enlarged = null } }
}

@Composable
private fun PhotoTile(
    number: Int,
    id: String,
    ratio: Float,
    kept: Boolean,
    picture: suspend (String) -> Bitmap?,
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
            Photo(id, picture, ContentScale.Crop)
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
private fun Photo(
    id: String,
    picture: suspend (String) -> Bitmap?,
    scale: ContentScale,
    modifier: Modifier = Modifier,
) {
    val bitmap by produceState<Bitmap?>(null, id) { value = picture(id) }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val loaded = bitmap
        if (loaded == null) {
            CircularProgressIndicator()
        } else {
            val image = remember(loaded) { loaded.asImageBitmap() }
            Image(image, null, Modifier.fillMaxSize(), contentScale = scale)
        }
    }
}

@Composable
private fun Enlarged(
    id: String,
    picture: suspend (String) -> Bitmap?,
    onClose: () -> Unit,
) {
    var zoom by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    BackHandler(onBack = onClose)
    Box(
        Modifier.fillMaxSize().background(Color.Black).pointerInput(Unit) {
            detectTransformGestures { _, pan, change, _ ->
                zoom = (zoom * change).coerceIn(1f, 6f)
                val limitX = size.width * (zoom - 1) / 2
                val limitY = size.height * (zoom - 1) / 2
                offset =
                    Offset(
                        (offset.x + pan.x).coerceIn(-limitX, limitX),
                        (offset.y + pan.y).coerceIn(-limitY, limitY),
                    )
            }
        },
    ) {
        Photo(
            id,
            picture,
            ContentScale.Fit,
            Modifier.graphicsLayer {
                scaleX = zoom
                scaleY = zoom
                translationX = offset.x
                translationY = offset.y
            },
        )
        Button(
            onClose,
            Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(24.dp)
                .fillMaxWidth()
                .heightIn(min = 64.dp),
        ) { Text(stringResource(R.string.close)) }
    }
}

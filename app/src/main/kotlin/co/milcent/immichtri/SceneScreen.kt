package co.milcent.immichtri

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import co.milcent.immichtri.engine.Advice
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
    picture: suspend (String, Boolean) -> Bitmap?,
    onChange: (Advice, Set<String>) -> Unit,
    onLeave: (Int) -> Unit,
) {
    val pager = rememberPagerState(first) { series.size }
    val scope = rememberCoroutineScope()
    var explain by remember { mutableStateOf(alwaysExplain) }
    // The scene and the photo shown full screen.
    var enlarged by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val current = pager.currentPage.coerceAtMost(series.lastIndex)
    BackHandler { onLeave(current) }
    val toggle = { scene: Advice, id: String ->
        val now = kept(scene)
        onChange(scene, if (id in now) now - id else now + id)
    }
    val shown = enlarged
    if (shown != null) {
        PhotoViewer(series, shown, kept, picture, toggle) { scene ->
            enlarged = null
            pager.requestScrollToPage(scene)
        }
        return
    }
    val advice = series[current]
    val decide = { choice: Set<String> ->
        onChange(advice, choice)
        onLeave(current)
    }
    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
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
        HorizontalPager(pager, Modifier.weight(1f), pageSpacing = 16.dp, key = { series[it].key }) { page ->
            SceneGrid(
                series[page],
                kept(series[page]),
                explain,
                picture,
                onToggle = { toggle(series[page], it) },
                onEnlarge = { enlarged = page to it },
                onExplain = { explain = !explain },
            )
        }
        val none = kept(advice).isEmpty()
        BigButton(if (none) R.string.vote_done_none else R.string.vote_done) { decide(kept(advice)) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SmallButton(R.drawable.ic_show, R.string.vote_all, Modifier.weight(1f)) {
                decide(advice.photos.mapTo(HashSet()) { it.id })
            }
            SmallButton(R.drawable.ic_hide, R.string.vote_none, Modifier.weight(1f)) { decide(emptySet()) }
        }
    }
}

@Composable
private fun SceneGrid(
    advice: Advice,
    kept: Set<String>,
    explain: Boolean,
    picture: suspend (String, Boolean) -> Bitmap?,
    onToggle: (String) -> Unit,
    onEnlarge: (Int) -> Unit,
    onExplain: () -> Unit,
) {
    LazyVerticalGrid(
        GridCells.Adaptive(150.dp),
        Modifier.fillMaxSize(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Only the two buttons stay in place: with a large text the photos need the room.
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    picture = picture,
                    onToggle = { onToggle(photo.id) },
                    onEnlarge = { onEnlarge(index) },
                )
                if (explain) PhotoDetail(photo, advice)
            }
        }
        item(span = { GridItemSpan(maxLineSpan) }) {
            SmallButton(
                R.drawable.ic_info,
                if (explain) R.string.explain_hide else R.string.explain_show,
                onClick = onExplain,
            )
        }
    }
}

/** "14 July 2019, 7 years ago": the date is what brings the memory back. */
@Composable
internal fun moment(takenAt: Long): String {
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
    val shape = RoundedCornerShape(24.dp)
    val name = stringResource(R.string.photo_name, number)
    val state = stringResource(if (kept) R.string.photo_kept else R.string.photo_not_kept)
    val colors = MaterialTheme.colorScheme
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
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
        SmallButton(R.drawable.ic_enlarge, R.string.photo_zoom, Modifier.fillMaxWidth(), onEnlarge)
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

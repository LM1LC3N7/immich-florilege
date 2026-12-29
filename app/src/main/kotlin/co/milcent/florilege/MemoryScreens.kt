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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.day
import java.time.format.TextStyle

/** "June, over the years": the same month in three past years, others each time. */
@Composable
internal fun MonthBlock(
    photos: List<Photo>,
    picture: suspend (String, Boolean) -> Bitmap?,
    onOpen: (id: String) -> Unit,
) = Column(
    Modifier
        .fillMaxWidth()
        .background(MaterialTheme.colorScheme.surfaceContainerHigh, RoundedCornerShape(28.dp))
        .padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    val locale = LocalConfiguration.current.locales[0]
    // The one of the photos: the phone may be left on this screen until the next month.
    val month =
        photos
            .first()
            .day.month
            .getDisplayName(TextStyle.FULL_STANDALONE, locale)
            .replaceFirstChar { it.titlecase(locale) }
    Text(stringResource(R.string.memory_month, month), fontWeight = FontWeight.SemiBold)
    Row(Modifier.fillMaxWidth().aspectRatio(2.08f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Tile(photos.first(), picture, onOpen, Modifier.weight(1.7f).fillMaxHeight())
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            photos.drop(1).forEach { Tile(it, picture, onOpen, Modifier.weight(1f).fillMaxWidth()) }
        }
    }
}

@Composable
private fun Tile(
    photo: Photo,
    picture: suspend (String, Boolean) -> Bitmap?,
    onOpen: (id: String) -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val year = photo.day.year
    val name = stringResource(R.string.memory_year, year)
    Box(
        modifier
            .clip(RoundedCornerShape(18.dp))
            .background(colors.surfaceContainerHighest)
            .clickable(role = Role.Button) { onOpen(photo.id) }
            .semantics { contentDescription = name },
        contentAlignment = Alignment.BottomStart,
    ) {
        Photo(photo.id, false, picture, ContentScale.Crop)
        Text(
            "$year",
            Modifier
                .padding(8.dp)
                .background(colors.surface, CircleShape)
                .padding(horizontal = 10.dp, vertical = 3.dp)
                .clearAndSetSemantics {},
            color = colors.onSurface,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

/** An old photo on the whole screen. Nothing is sorted here: it is only looked at, or not shown again. */
@Composable
internal fun MemoryViewer(
    memories: MemoryState,
    first: String,
    /** There is an Immich to see it in. */
    canOpen: Boolean,
    actions: Actions,
    onClose: () -> Unit,
) = DarkTheme {
    LightSystemIcons()
    BackHandler(onBack = onClose)
    // What was just hidden can be taken back: not by a second tap at the same place.
    NewPlace(memories.hidden)
    val photos = memories.photos
    val pager = rememberPagerState(photos.indexOfFirst { it.id == first }.coerceAtLeast(0)) { photos.size }
    val photo = photos[pager.currentPage.coerceAtMost(photos.lastIndex)]
    val settled = photos[pager.settledPage.coerceAtMost(photos.lastIndex)].id
    LaunchedEffect(settled) { actions.seeMemory(settled) }
    val zoom = remember { Zoom() }
    LaunchedEffect(photo.id) { zoom.reset() }
    FullScreen(
        onClose,
        { modifier ->
            Slides(pager, zoom, { photos[it].id }, modifier) {
                ZoomablePhoto(photos[it].id, it + 1, zoom, actions.picture)
            }
        },
        { Spacer(it) },
    ) { modifier ->
        Column(modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                Text(moment(photo.takenAt), style = MaterialTheme.typography.titleMedium)
                memories.places[photo.id]?.let { Text(it) }
            }
            if (canOpen) BigButton(R.string.memory_open) { actions.openInImmich(photo.id) }
            if (photo.id in memories.hidden) {
                Text(
                    stringResource(R.string.memory_hidden),
                    Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                )
                SmallButton(R.drawable.ic_undo, R.string.cancel, Modifier.fillMaxWidth()) {
                    actions.hideMemory(photo.id, false)
                }
            } else {
                SmallButton(R.drawable.ic_hide, R.string.memory_hide, Modifier.fillMaxWidth()) {
                    actions.hideMemory(photo.id, true)
                }
            }
            if (photos.size > 1) {
                Arrows(pager, stringResource(R.string.viewer_position, pager.currentPage + 1, photos.size))
            }
        }
    }
}

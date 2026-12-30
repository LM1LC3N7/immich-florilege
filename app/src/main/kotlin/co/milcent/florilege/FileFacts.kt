package co.milcent.florilege

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import co.milcent.florilege.engine.Photo

/** What is known of the file itself, and the albums it is in: enough to tell two versions of the same thing apart. */
@Composable
internal fun FileFacts(
    photo: Photo,
    /** Their names; null when they are not known. */
    albums: suspend (id: String) -> List<String>?,
    modifier: Modifier = Modifier,
) = Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
    // Forgotten at once for another photo: its albums are not those.
    val there by key(photo.id) { produceState<List<String>?>(null) { value = albums(photo.id) } }
    val style = MaterialTheme.typography.bodyMedium
    val pale = MaterialTheme.colorScheme.onSurfaceVariant
    Text(fileSize(photo), style = MaterialTheme.typography.labelLarge)
    // The library gives the local time of the photo as if it were UTC.
    val minutes = photo.takenAt.floorDiv(60_000L).mod(24 * 60)
    val hour = "${minutes / 60}:${(minutes % 60).toString().padStart(2, '0')}"
    Text(moment(photo.takenAt) + ", " + hour, color = pale, style = style)
    photo.camera?.let { Text(it, color = pale, style = style) }
    there?.let {
        val text =
            if (it.isEmpty()) {
                stringResource(R.string.facts_no_album)
            } else {
                stringResource(R.string.facts_albums, it.joinToString())
            }
        Text(text, color = pale, style = style)
    }
    if (photo.fileName.isNotEmpty()) {
        Text(photo.fileName, color = pale, style = style, maxLines = 1, overflow = TextOverflow.MiddleEllipsis)
    }
}

/** "1:05 · 1920 × 1080 · 85 MB", without what is not known. */
@Composable
internal fun fileSize(photo: Photo): String {
    val context = LocalContext.current
    return listOfNotNull(
        filmLength(photo.duration).takeIf { photo.isVideo && photo.duration > 0 },
        "${photo.width} × ${photo.height}".takeIf { photo.pixels > 0 },
        photo.fileSize.takeIf { it > 0 }?.let { Formatter.formatShortFileSize(context, it) },
    ).joinToString(" · ")
}

/** "1:05". */
internal fun filmLength(milliseconds: Long): String {
    val seconds = (milliseconds + 500) / 1_000
    return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
}

/** On the still picture of a video: that it is one, and its length. */
@Composable
internal fun FilmMark(
    film: Photo,
    modifier: Modifier,
) = Row(
    modifier.background(MaterialTheme.colorScheme.surface, CircleShape).padding(6.dp).clearAndSetSemantics {},
    verticalAlignment = Alignment.CenterVertically,
) {
    Icon(painterResource(R.drawable.ic_play), null, Modifier.size(20.dp))
    if (film.duration > 0) {
        Text(
            filmLength(film.duration),
            Modifier.padding(start = 2.dp, end = 4.dp),
            style = MaterialTheme.typography.labelLarge,
        )
    }
}

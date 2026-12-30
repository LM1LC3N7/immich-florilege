package co.milcent.florilege

import android.graphics.Bitmap
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.ContentScale
import co.milcent.florilege.engine.Photo

/** Not here yet: a page has no way to the videos of Immich with its key. */
class Films

@Composable
internal fun FilmPage(
    photo: Photo,
    @Suppress("unused") number: Int,
    @Suppress("unused") isShown: Boolean,
    @Suppress("unused") films: Films?,
    picture: suspend (String, Boolean) -> Bitmap?,
) = Photo(photo.id, true, picture, ContentScale.Fit)

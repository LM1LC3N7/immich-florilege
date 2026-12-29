@file:Suppress("ktlint:standard:package-name")

package android.graphics

import androidx.compose.ui.graphics.ImageBitmap

/** A decoded picture, by the name that the screens know. */
class Bitmap(
    val image: ImageBitmap,
) {
    val width get() = image.width
    val height get() = image.height
}

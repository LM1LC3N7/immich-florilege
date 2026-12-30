package co.milcent.florilege.immich

import kotlinx.coroutines.await
import kotlin.js.Promise

/** The points of a picture, as a canvas gives them. */
class Points(
    val width: Int,
    val height: Int,
    /** Red, green, blue, alpha. */
    val bytes: JsAny,
)

/** Read by the browser itself, which has the fastest decoder; null for a format that it does not know. */
suspend fun decode(
    file: ByteArray,
    isHalf: Boolean = false,
): Points? =
    try {
        draw(file.toJs(), if (isHalf) 2 else 1).await<ImageData>().run { Points(width, height, data) }
    } catch (_: JsException) {
        null
    }

private external interface ImageData : JsAny {
    val width: Int
    val height: Int
    val data: JsAny
}

private fun draw(
    file: JsAny,
    reduction: Int,
): Promise<ImageData> =
    js(
        """createImageBitmap(new Blob([file])).then((picture) => {
            const width = Math.ceil(picture.width / reduction);
            const canvas = new OffscreenCanvas(width, Math.ceil(picture.height / reduction));
            const pen = canvas.getContext("2d", { willReadFrequently: true });
            pen.drawImage(picture, 0, 0, canvas.width, canvas.height);
            picture.close();
            return pen.getImageData(0, 0, canvas.width, canvas.height);
        })""",
    )

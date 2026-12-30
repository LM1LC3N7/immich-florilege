package co.milcent.florilege.engine

/** What the library knows about a photo without downloading it. */
data class Photo(
    val id: String,
    val fileName: String,
    /** Local capture time, milliseconds. */
    val takenAt: Long,
    val width: Int,
    val height: Int,
    val mimeType: String = "image/jpeg",
    val fileSize: Long = 0,
    val checksum: String? = null,
    val camera: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val focalLength: Double? = null,
    val fNumber: Double? = null,
    val exposureSeconds: Double? = null,
    val iso: Int? = null,
    val isFavorite: Boolean = false,
    val rating: Int? = null,
    val isEdited: Boolean = false,
    /** Somebody wrote a few words about it. */
    val hasCaption: Boolean = false,
    val isStacked: Boolean = false,
    val isPanorama: Boolean = false,
    val thumbHash: ThumbHash? = null,
    /** Group already found by the server, whatever the dates. */
    val serverGroup: String? = null,
    /** Albums it is in: somebody chose it for them. */
    val albums: Set<String> = emptySet(),
    /** Somebody with a name is on it, and on few others. */
    val isRare: Boolean = false,
    /** Of a video, in milliseconds; 0 when it is not known. */
    val duration: Long = 0,
) {
    val pixels: Long get() = width.toLong() * height
    val stem: String get() = fileName.substringBeforeLast('.').lowercase()
    val isRaw: Boolean get() = mimeType.contains("dng") || RAW_EXTENSIONS.contains(extension)
    val isVideo: Boolean get() = mimeType.startsWith("video/")
    private val extension: String get() = fileName.substringAfterLast('.', "").lowercase()

    /** What a screen showed: made to be read, so the smallest change of content counts. */
    val isScreenshot: Boolean
        get() = camera == null && (SCREEN_NAME.containsMatchIn(stem) || mimeType == "image/png")

    /** The person already said this photo matters: never proposed for removal. */
    val isProtected: Boolean
        get() = isFavorite || isEdited || hasCaption || (rating ?: 0) > 0 || EDITED_NAME.containsMatchIn(stem)

    private companion object {
        val RAW_EXTENSIONS = setOf("dng", "cr2", "cr3", "nef", "arw", "raf", "orf", "rw2", "pef", "srw", "raw")
        val SCREEN_NAME =
            Regex("screen[-_ ]?(shot|capture)|capture[-_ ]d.[ée]cran|capture[-_ ]d[ée]cran|bildschirmfoto")
        val EDITED_NAME = Regex("[-_ ~](edit|edited|modifi[eé]e?|retouch[eé]e?)(ed)?\\d*$")
    }
}

/** A face, in fractions (0..1) of the picture. */
data class FaceBox(
    val left: Double,
    val top: Double,
    val right: Double,
    val bottom: Double,
    val personId: String? = null,
) {
    val width: Double get() = right - left
    val height: Double get() = bottom - top

    /** The same face, seen twice: the middle of each is in the other. */
    internal fun isOver(other: FaceBox) = holds(other) && other.holds(this)

    private fun holds(other: FaceBox) =
        (other.left + other.right) / 2 in left..right && (other.top + other.bottom) / 2 in top..bottom

    val isCut: Boolean get() = left <= EDGE || top <= EDGE || right >= 1 - EDGE || bottom >= 1 - EDGE

    private companion object {
        const val EDGE = 0.004
    }
}

/** What the face model reads on one face, every value in 0..1 but [turn]. */
data class FaceReading(
    val eyesOpen: Double,
    val smile: Double,
    val frontal: Double,
    val sharpness: Double,
    /** -1 when it looks to the left of the picture, 1 to the right, 0 straight ahead. */
    val turn: Double = 0.0,
)

/** Reads a face; null when the model is not sure that it sees one. */
fun interface FaceReader {
    fun read(
        image: Raster,
        box: FaceBox,
    ): FaceReading?
}

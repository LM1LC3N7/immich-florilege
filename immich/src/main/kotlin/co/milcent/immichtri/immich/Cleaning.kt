package co.milcent.immichtri.immich

import co.milcent.immichtri.engine.Photo
import co.milcent.immichtri.engine.Quality
import java.io.IOException
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Photos that seldom matter, whatever they look like. */
enum class Clutter { SCREENSHOTS, RECEIPTS, BLURRED }

/** What was found so far, and where to go on from; null at the end of the library. */
class Finds(
    val photos: List<Photo>,
    val next: String?,
)

/**
 * Looks for photos that may go without being compared to any other. Only ever reads.
 *
 * As nothing better stays in their place, whatever says that somebody cares about a photo leaves it out: favorite,
 * rated, edited, in an album, showing somebody that Immich knows, or already looked at here.
 */
class Cleaning(
    private val api: ImmichApi,
    private val userId: String,
    private val pictures: PictureReader,
    private val now: () -> Instant = Instant::now,
) {
    /** One page of candidates, looked at more closely: often fewer photos than asked, or none. */
    @Throws(IOException::class)
    fun look(
        clutter: Clutter,
        cursor: String?,
        sortedTag: String?,
    ): Finds {
        val filter =
            when (clutter) {
                Clutter.SCREENSHOTS -> {
                    filter(sortedTag, SCREENSHOT_AGE, hasCamera = false, or = SCREENSHOT_NAMES)
                }

                Clutter.RECEIPTS -> {
                    filter(sortedTag, RECEIPT_AGE, or = RECEIPT_WORDS.map { SearchBranch(ocr = Matches(it)) })
                }

                Clutter.BLURRED -> {
                    filter(sortedTag, 0, hasCamera = true, below = Below(SMALL_FILE))
                }
            }
        val page = api.search(filter, cursor, if (clutter == Clutter.SCREENSHOTS) 100 else 20)
        val photos =
            page.items
                .filter { it.ownerId == userId && !it.isTrashed && !it.isOffline && it.hasDate }
                .map { it.toPhoto() }
                .filter { !it.isProtected && !it.isStacked }
        return Finds(photos.filter { isClutter(it, clutter) }, page.nextCursor)
    }

    private fun filter(
        sortedTag: String?,
        age: Long,
        hasCamera: Boolean? = null,
        below: Below? = null,
        or: List<SearchBranch>? = null,
    ) = SearchFilter(
        takenAt = Until(now().minus(age, ChronoUnit.DAYS).toString()),
        tagIds = sortedTag?.let { Among(none = listOf(it)) },
        trashedAt = IsNull(true),
        isFavorite = Is(false),
        hasAlbums = Is(false),
        hasPeople = Is(false),
        make = hasCamera?.let { IsNull(!it) },
        fileSizeInBytes = below,
        or = or,
    )

    private fun isClutter(
        photo: Photo,
        clutter: Clutter,
    ) = when (clutter) {
        Clutter.SCREENSHOTS -> photo.isScreenshot
        Clutter.RECEIPTS -> isReceipt(read { api.text(photo.id) }.orEmpty().map { it.text })
        Clutter.BLURRED -> isDull(photo) && read { pictures.read(photo.id) }?.let { Quality.of(it).isBlurred } == true
    }

    /** A blurred picture has little to write down: most sharp ones are left out without downloading them. */
    private fun isDull(photo: Photo) = photo.pixels > 0 && photo.fileSize < DULL * photo.pixels

    /** Null for the one photo that cannot be read; a lost network still stops everything. */
    private fun <T> read(call: () -> T): T? =
        try {
            call()
        } catch (e: ImmichException) {
            if (e.status == 401 || e.status == 403) throw e
            null
        } catch (_: OutOfMemoryError) {
            // Android refused one large picture: the others can still be looked at.
            null
        }

    companion object {
        /** Days: a screenshot of this month may still be of use. */
        private const val SCREENSHOT_AGE = 30L

        /** Two years: the time a receipt serves as a guarantee in Europe. */
        private const val RECEIPT_AGE = 730L

        /** Bytes for each pixel, under which a photo of a camera may be blurred. */
        private const val DULL = 0.15
        private const val SMALL_FILE = 3_000_000L

        private val SCREENSHOT_NAMES =
            listOf("screenshot", "screen shot", "screen_shot", "capture d", "capture_d", "bildschirmfoto")
                .map { SearchBranch(Pattern(like = it)) } +
                // The iPhone.
                SearchBranch(Pattern(startsWith = "IMG_", endsWith = ".PNG"))

        /** For the search, which is a loose one: [isReceipt] then reads the whole text. */
        private val RECEIPT_WORDS = listOf("TTC", "TVA", "SIRET", "ticket", "facture", "receipt", "subtotal")

        private val PRICE = Regex("""\b\d{1,5}[.,]\d{2}\b""")
        private val WORDS =
            Regex(
                """\b(ttc|tva|siret|ticket|facture|carte bancaire|cb|montant|total|a payer|à payer|especes|espèces|""" +
                    """rendu|vat|receipt|subtotal|tax|cash|change|visa|mastercard)\b""",
                RegexOption.IGNORE_CASE,
            )

        /** Several prices and several words of a till: a menu or a price tag has the first, a letter the second. */
        internal fun isReceipt(lines: List<String>): Boolean {
            val text = lines.joinToString("\n")
            val words = WORDS.findAll(text).mapTo(HashSet()) { it.value.lowercase() }
            return words.size >= 3 && PRICE.findAll(text).count() >= 3
        }
    }
}

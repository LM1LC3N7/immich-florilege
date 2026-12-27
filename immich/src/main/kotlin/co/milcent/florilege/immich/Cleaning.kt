package co.milcent.florilege.immich

import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Quality
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.Instant
import java.time.temporal.ChronoUnit

/** Photos that seldom matter, whatever they look like. */
enum class Clutter { SCREENSHOTS, RECEIPTS, BLURRED }

/** Where the search is: a page of one of its passes, see [Cleaning]. */
data class Place(
    val pass: Int = 0,
    val cursor: String? = null,
)

/** What one page gave. */
class Finds(
    val photos: List<Photo>,
    /** Where to go on from; null at the end of the library. */
    val next: Place?,
    /** Photos that the server gave, whatever became of them. */
    val seen: Int,
    /** Looked at closely, and nothing to clean: no need to do it again another day. */
    val cleared: Set<String> = emptySet(),
    /** All of the page was known already: the next one may be longer. */
    val wasKnown: Boolean = false,
)

/**
 * Looks for photos that may go without being compared to any other. Only ever reads.
 *
 * As nothing better stays in their place, whatever says that somebody cares about a photo leaves it out: favorite,
 * rated, edited, in an album, showing somebody that Immich knows, or already looked at here.
 *
 * The library may hold 100 000 photos: the server chooses the candidates, the most likely ones come first, and several
 * are looked at together.
 */
class Cleaning(
    private val api: ImmichApi,
    private val userId: String,
    private val pictures: PictureReader,
    private val now: () -> Instant = Instant::now,
) {
    private val looks = Semaphore(TOGETHER)

    /** Whole pictures take a lot of memory, unlike thumbnails. */
    private val pixels = Semaphore(2)

    /** One page of [size] candidates, looked at more closely unless they are [known]: often fewer photos, or none. */
    @Throws(IOException::class)
    suspend fun look(
        clutter: Clutter,
        place: Place,
        sortedTags: List<String>,
        size: Int = PAGE,
        known: (String) -> Boolean = { false },
    ): Finds =
        withContext(Dispatchers.IO) {
            val passes = filters(clutter, sortedTags)
            val page = api.search(passes[place.pass], place.cursor, size)
            val photos =
                page.items
                    .filter { it.ownerId == userId && !it.isTrashed && !it.isOffline && it.hasDate }
                    .map { it.toPhoto() }
                    .filter { !it.isProtected && !it.isStacked }
            val new = photos.filterNot { known(it.id) }
            val answers = new.map { async { looks.withPermit { isClutter(it, clutter) } } }.awaitAll()
            Finds(
                photos = new.filterIndexed { i, _ -> answers[i] == true },
                next =
                    when {
                        page.nextCursor != null -> place.copy(cursor = page.nextCursor)
                        place.pass < passes.lastIndex -> Place(place.pass + 1)
                        else -> null
                    },
                seen = page.items.size,
                cleared = new.filterIndexed { i, _ -> answers[i] == false }.mapTo(HashSet()) { it.id },
                wasKnown = new.isEmpty(),
            )
        }

    /** How many photos [look] will go through. */
    @Throws(IOException::class)
    fun count(
        clutter: Clutter,
        sortedTags: List<String>,
    ): Int = filters(clutter, sortedTags).sumOf(api::count)

    private fun filters(
        clutter: Clutter,
        sortedTags: List<String>,
    ): List<SearchFilter> =
        when (clutter) {
            Clutter.SCREENSHOTS -> {
                listOf(filter(sortedTags, SCREENSHOT_AGE, hasCamera = false, or = SCREENSHOT_NAMES))
            }

            Clutter.RECEIPTS -> {
                listOf(filter(sortedTags, RECEIPT_AGE, or = RECEIPT_WORDS.map { SearchBranch(ocr = Matches(it)) }))
            }

            // A blurred photo makes a small file: the smallest ones first, so that the first page is soon full.
            Clutter.BLURRED -> {
                listOf(Within(lt = TINY_FILE), Within(TINY_FILE, SMALL_FILE)).map {
                    filter(sortedTags, 0, hasCamera = true, fileSize = it)
                }
            }
        }

    private fun filter(
        sortedTags: List<String>,
        age: Long,
        hasCamera: Boolean? = null,
        fileSize: Within? = null,
        or: List<SearchBranch>? = null,
    ) = SearchFilter(
        takenAt = Taken(now().minus(age, ChronoUnit.DAYS).toString()),
        tagIds = sortedTags.ifEmpty { null }?.let { Among(none = it) },
        trashedAt = IsNull(true),
        isFavorite = Is(false),
        hasAlbums = Is(false),
        hasPeople = Is(false),
        make = hasCamera?.let { IsNull(!it) },
        fileSizeInBytes = fileSize,
        or = or,
    )

    /** Null for a photo that cannot be read. */
    private suspend fun isClutter(
        photo: Photo,
        clutter: Clutter,
    ): Boolean? =
        when (clutter) {
            Clutter.SCREENSHOTS -> photo.isScreenshot
            Clutter.RECEIPTS -> read { api.text(photo.id) }?.let { lines -> isReceipt(lines.map { it.text }) }
            Clutter.BLURRED -> if (isDull(photo)) isBlurred(photo) else false
        }

    /** The thumbnail weighs a hundred times less than the preview, and is enough for nearly all of the sharp photos. */
    private suspend fun isBlurred(photo: Photo): Boolean? {
        val isSharp = read { pictures.glance(photo.id)?.let(Quality::isSharp) }
        if (isSharp == true) return false
        return pixels.withPermit { read { pictures.read(photo.id)?.let { Quality.of(it).isBlurred } } }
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
        private const val TINY_FILE = 1_000_000L

        /** Few enough to show something soon. */
        const val PAGE = 100

        /** Photos looked at together: with the rest, no more than [ImmichApi] keeps open. */
        private const val TOGETHER = 8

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

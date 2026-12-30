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
import java.time.YearMonth

/** Photos that seldom matter, whatever they look like. The names are stored with the answers. */
enum class Clutter {
    /** The same photo in a better version stays, whether they were sorted or not: see [CopySearch]. */
    PHOTO_COPIES,
    SCREENSHOTS,
    RECEIPTS,
    BLURRED,

    /** Taken to remember something for a while: a price tag, a screen, a parking space. See [Reminders]. */
    REMINDERS,

    /** Pictures with a few words on them, passed on by a messaging app: jokes, greetings, announcements. */
    RECEIVED,

    /** The same video in a better version stays: see [co.milcent.florilege.engine.FilmCopies]. */
    VIDEO_COPIES,

    /** Several takes of one scene. */
    VIDEO_ALIKE,
    VIDEO_SHORT,

    /** What a screen showed, filmed by the phone itself. */
    VIDEO_SCREENS,
    VIDEO_RECEIVED,

    /** The heaviest first. Nothing says that they are useless. */
    VIDEO_LARGE,

    /** All that is left of one month, in the order it was taken. */
    MONTH,
    ;

    val isVideo: Boolean get() = name.startsWith("VIDEO")

    /** One picture or one video in several versions, of which the best one stays. */
    val isCopies: Boolean get() = this == PHOTO_COPIES || this == VIDEO_COPIES

    /** Shown in sets, to be compared. */
    val isSets: Boolean get() = isCopies || this == VIDEO_ALIKE

    /** Nothing goes unless it is touched; the others go unless they are touched. */
    val isKept: Boolean get() = this == VIDEO_LARGE || this == VIDEO_ALIKE || this == MONTH
}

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
    /** For [Clutter.isSets]: the first video of the set of each photo here, by identifier. For copies, the one that stays. */
    val better: Map<String, Photo> = emptyMap(),
)

/**
 * Looks for photos that may go without being compared to any other. Only ever reads.
 *
 * As nothing better stays in their place, whatever says that somebody cares about a photo leaves it out: favorite,
 * rated, edited, in an album, showing somebody that Immich knows, or already looked at here.
 *
 * The source chooses the candidates, the most likely ones first, and several are looked at together.
 */
class Cleaning(
    private val source: PhotoSource,
    private val pictures: PictureReader,
    /** For [Clutter.MONTH]. */
    private val month: YearMonth? = null,
    /** Null where no video can be read. */
    films: FilmReader? = null,
) {
    private val sets = FilmSearch(source, pictures, films)
    private val copies = CopySearch(source, pictures)

    private val looks = Semaphore(TOGETHER)

    /** Whole pictures take a lot of memory, unlike thumbnails. */
    private val pixels = Semaphore(2)

    /**
     * One page of [size] candidates, looked at more closely unless they are [known] (answered, or about to be), or [isCleared]
     * another day: often fewer photos, or none.
     */
    @Throws(IOException::class)
    suspend fun look(
        clutter: Clutter,
        place: Place,
        size: Int = PAGE,
        isCleared: (String) -> Boolean = { false },
        known: (String) -> Boolean = { false },
    ): Finds =
        withContext(Dispatchers.IO) {
            if (clutter == Clutter.PHOTO_COPIES) return@withContext copies.look(place, isCleared, known)
            if (clutter.isSets) return@withContext sets.look(clutter, place, isCleared, known)
            val page = if (month == null) source.clutter(clutter, place, size) else source.month(month, place, size)
            val photos = page.photos.filter { !it.isProtected && !it.isStacked }
            val new = photos.filterNot { known(it.id) || isCleared(it.id) }
            val answers =
                new.map { async { looks.withPermit { isClutter(it, clutter, page.isPlain) } } }.awaitAll()
            val found = new.filterIndexed { i, _ -> answers[i] == true }
            // What was answered another day was found too, unlike what was ruled out then.
            val isDry = found.isEmpty() && photos.all { isCleared(it.id) || !known(it.id) }
            Finds(
                photos = found,
                next = if (isDry) page.otherwise else page.next,
                seen = page.seen,
                cleared = new.filterIndexed { i, _ -> answers[i] == false }.mapTo(HashSet()) { it.id },
                wasKnown = new.isEmpty(),
            )
        }

    /** How many photos [look] will go through. */
    @Throws(IOException::class)
    fun count(clutter: Clutter): Int = if (month == null) source.count(clutter) else source.count(month)

    /** Null for a photo that cannot be read. */
    private suspend fun isClutter(
        photo: Photo,
        clutter: Clutter,
        isPlain: Boolean,
    ): Boolean? =
        when (clutter) {
            Clutter.SCREENSHOTS -> photo.isScreenshot

            Clutter.RECEIPTS -> read { source.text(photo.id) }?.let(::isReceipt)

            Clutter.BLURRED -> if (isDull(photo)) isBlurred(photo) else false

            Clutter.REMINDERS -> read { source.text(photo.id) }?.let { isReminder(it, isPlain) }

            Clutter.RECEIVED -> read { source.text(photo.id) }?.let(::isPassedOn)

            Clutter.VIDEO_SHORT -> photo.duration in 1 until SHORT_VIDEO

            Clutter.VIDEO_SCREENS, Clutter.VIDEO_RECEIVED, Clutter.VIDEO_LARGE, Clutter.MONTH -> true

            // They have a search of their own.
            Clutter.PHOTO_COPIES, Clutter.VIDEO_COPIES, Clutter.VIDEO_ALIKE -> true
        }

    /** The thumbnail weighs a hundred times less than the preview, and is enough for nearly all of the sharp photos. */
    private suspend fun isBlurred(photo: Photo): Boolean? {
        val isSharp = read { pictures.glance(photo.id)?.let(Quality::isSharp) }
        if (isSharp == true) return false
        return pixels.withPermit { read { pictures.read(photo.id)?.let { Quality.of(it).isBlurred } } }
    }

    /** A blurred picture has little to write down: most sharp ones are left out without downloading them. */
    private fun isDull(photo: Photo) = photo.pixels > 0 && photo.fileSize < DULL * photo.pixels

    companion object {
        /** Days: a screenshot of this month may still be of use. */
        const val SCREENSHOT_AGE = 30L

        /** Milliseconds: the button was touched twice, or by mistake. */
        const val SHORT_VIDEO = 3_000L

        /** Bytes for each pixel, under which a photo of a camera may be blurred. */
        private const val DULL = 0.15

        /** Beyond this many bytes a photo of a camera is seldom blurred. */
        const val SMALL_FILE = 3_000_000L

        /** Few enough to show something soon. */
        const val PAGE = 100

        /** Photos looked at together: with the rest, no more than [ImmichApi] keeps open. */
        private const val TOGETHER = 8

        private val PRICE = Regex("""\b\d{1,5}[.,]\d{2}\b""")
        private val WORDS =
            Regex(
                """\b(ttc|tva|siret|ticket|facture|carte bancaire|cb|montant|total|a payer|à payer|especes|espèces|""" +
                    """rendu|vat|receipt|subtotal|tax|cash|change|visa|mastercard)\b""",
                RegexOption.IGNORE_CASE,
            )

        /** A page: see [co.milcent.florilege.engine.Grouping], which keeps each of them too. */
        private const val PAGE_WORDS = 30

        /** Of use for years, however plain the photo is. */
        private val LASTING =
            Regex(
                """\b(passeport|passport|identit[eéy]|permis|licen[cs]e|ordonnance|prescription|vaccin\w*|""" +
                    """garantie|warranty|mot de passe|password|wi-?fi|wpa2?|code|cl[eé]|key|pin|s[eé]rie|serial|""" +
                    """s/n|iban|contrat|contract|police|assurance|insurance|recette|recipe|né|née|born|""" +
                    """d[eé]c[eé]d[eé]e?|mariage|wedding|souvenir)\b""",
                RegexOption.IGNORE_CASE,
            )

        /**
         * Something to read, but not a page of it: a label, a screen, the number of a parking space. Not a receipt, which
         * may serve longer, nor what one looks for years later. [isPlain]: what it shows is enough, without a word.
         */
        internal fun isReminder(
            lines: List<String>,
            isPlain: Boolean = false,
        ): Boolean {
            val words = words(lines)
            val long = words.count { it.length > 2 }
            val isLegible = long >= 2 || words.any { word -> word.any(Char::isDigit) }
            return (isLegible || isPlain) && long < PAGE_WORDS && !mayServe(lines)
        }

        /** A few words, but none that is said to somebody of the family. */
        internal fun isPassedOn(lines: List<String>): Boolean {
            val words = words(lines)
            return words.count { it.length > 2 } in FEW_WORDS && words.none { it in FAMILY } && !mayServe(lines)
        }

        private fun words(lines: List<String>) =
            WORD.findAll(lines.joinToString("\n")).mapTo(HashSet()) { it.value.lowercase() }

        private fun mayServe(lines: List<String>) =
            LASTING.containsMatchIn(lines.joinToString("\n")) || isReceipt(lines)

        private val WORD = Regex("[\\p{L}\\p{N}]+")
        private val FEW_WORDS = 3 until PAGE_WORDS

        /** A card that somebody wrote may be sent as a picture too. */
        private val FAMILY =
            (
                "maman papa mamie mamy papi papy mémé pépé mémère pépère tata tonton tatie marraine parrain " +
                    "mum mom mommy dad daddy grandma grandpa granny nana auntie uncle anniversaire birthday " +
                    "bébé baby naissance birth"
            ).split(' ').toSet()

        /** Several prices and several words of a till: a menu or a price tag has the first, a letter the second. */
        internal fun isReceipt(lines: List<String>): Boolean {
            val text = lines.joinToString("\n")
            val words = WORDS.findAll(text).mapTo(HashSet()) { it.value.lowercase() }
            return words.size >= 3 && PRICE.findAll(text).count() >= 3
        }
    }
}

/** Null for the one photo that cannot be read; a lost network still stops everything. */
internal inline fun <T> read(call: () -> T): T? =
    try {
        call()
    } catch (e: ImmichException) {
        if (e.status == 401 || e.status == 403) throw e
        null
    } catch (_: OutOfMemoryError) {
        // Android refused one large picture: the others can still be looked at.
        null
    }

package co.milcent.florilege.immich

import co.milcent.florilege.engine.Candidates
import co.milcent.florilege.engine.FaceBox
import co.milcent.florilege.engine.Photo
import java.io.IOException
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.random.Random

/** On the wall where it was taken. */
val Photo.day: LocalDate get() = LocalDate.ofEpochDay(Math.floorDiv(takenAt, 24 * 3_600_000L))

/** Some photos, and where the next ones are. */
class PhotoPage(
    val photos: List<Photo>,
    val next: String? = null,
)

/**
 * Photos taken one after the other, somewhere in the library. What was taken after [until] may be missing: a scene that
 * ends there is not whole.
 */
class Run(
    val photos: List<Photo>,
    val until: Long = Long.MAX_VALUE,
)

/** A face, and whether somebody took the time to name the person. */
class FoundFace(
    val box: FaceBox,
    val isNamed: Boolean = false,
)

/**
 * Where the photos of the person are: an Immich server, or the phone itself. Only ever reads, and blocks: to be called away
 * from the main thread. What a source does not know, it says with an empty answer.
 */
interface PhotoSource {
    /** One page, the latest first, without what was sorted already or belongs to somebody else. The first one is short. */
    @Throws(IOException::class)
    fun photos(
        cursor: String?,
        selection: Selection?,
    ): PhotoPage

    /** The photos taken around a few random ones, to start without the whole list. */
    @Throws(IOException::class)
    fun dips(
        places: Int,
        size: Int,
    ): List<Run> = emptyList()

    /**
     * The photos around those that the server already takes for look-alikes, one place after the other: there is most likely
     * something to choose, long before the whole list is there. The latest ones first, or anywhere with [random].
     * [isKnown]: answered or compared another day.
     */
    @Throws(IOException::class)
    fun promising(
        random: Random? = null,
        isKnown: (String) -> Boolean = { false },
    ): Sequence<Run> = emptySequence()

    /** The same name for the photos that are copies of each other, whatever their dates. */
    @Throws(IOException::class)
    fun copies(): Map<String, String> = emptyMap()

    /** With what takes too long to know for the whole library. */
    @Throws(IOException::class)
    fun detailed(photo: Photo): Photo = photo

    @Throws(IOException::class)
    fun faces(id: String): List<FoundFace> = emptyList()

    /** The text that can be read on the photo, line by line. */
    @Throws(IOException::class)
    fun text(id: String): List<String> = emptyList()

    /** Albums where somebody put the photo. */
    @Throws(IOException::class)
    fun albumsOf(id: String): Set<String> = emptySet()

    @Throws(IOException::class)
    fun countPerson(id: String): Int = 0

    /** Whether [clutter] can be told from the rest here. */
    @Throws(IOException::class)
    fun knows(clutter: Clutter): Boolean

    /** Photos that may be clutter: [Cleaning] then looks closer. */
    @Throws(IOException::class)
    fun clutter(
        clutter: Clutter,
        place: Place,
        size: Int,
    ): ClutterPage

    /** How many photos [clutter] will go through. */
    @Throws(IOException::class)
    fun count(clutter: Clutter): Int

    @Throws(IOException::class)
    fun count(): LibraryCount

    /** A photo of around this day in an earlier year, else any old one, else null. */
    @Throws(IOException::class)
    fun memory(
        today: LocalDate,
        isOut: (String) -> Boolean = { false },
    ): Photo?

    /** Some photos of this month in [years] past years, by year; nothing when there are not as many years. */
    @Throws(IOException::class)
    fun sameMonth(
        today: LocalDate,
        years: Int,
        isOut: (String) -> Boolean,
    ): Map<Int, List<Photo>> = emptyMap()

    /** Where the photo was taken, in words. */
    @Throws(IOException::class)
    fun place(id: String): String? = null

    @Throws(IOException::class)
    fun albums(): List<Album>

    /** How many photos were taken each year; the videos may count too. */
    @Throws(IOException::class)
    fun years(): Map<Int, Int> = emptyMap()

    /** The same for each month. */
    @Throws(IOException::class)
    fun months(): Map<YearMonth, Int> = emptyMap()

    /** The photos of one month that were not sorted yet, the first ones first. */
    @Throws(IOException::class)
    fun month(
        month: YearMonth,
        place: Place,
        size: Int,
    ): ClutterPage = ClutterPage(emptyList(), null, 0)

    /** How many photos [month] will go through, more or less. */
    @Throws(IOException::class)
    fun count(month: YearMonth): Int = 0
}

/** [seen]: photos gone through, whatever became of them. */
class ClutterPage(
    val photos: List<Photo>,
    val next: Place?,
    val seen: Int,
    /** Where to go on from when [Cleaning] finds nothing on this page. */
    val otherwise: Place? = next,
    /** See [Reminders.Subject]. */
    val isPlain: Boolean = false,
)

/** The photos of one user of an Immich server. */
class ImmichSource(
    private val api: ImmichApi,
    /** The library may show the photos of a partner too: they are not ours to sort. */
    private val userId: String,
    private val now: () -> Instant = Instant::now,
    /** Sorted elsewhere, as the checksum of Immich tells: see [Asset.checksum]. */
    private val isSorted: (Asset) -> Boolean = { false },
) : PhotoSource {
    private var tags: List<String>? = null

    /** Sorted already, maybe from another phone or before the app was installed again. */
    private fun sortedTags(): List<String> = tags ?: orNothing { api.sortedTags() }.also { tags = it }

    override fun photos(
        cursor: String?,
        selection: Selection?,
    ): PhotoPage {
        val page = api.photos(cursor, sortedTags(), selection)
        return PhotoPage(own(page.items), page.nextCursor)
    }

    override fun dips(
        places: Int,
        size: Int,
    ) = api
        .randomPhotos(places * 10)
        .filter { it.ownerId == userId && it.hasDate }
        .take(places)
        .mapNotNull { around(it, size, DIP) }

    override fun promising(
        random: Random?,
        isKnown: (String) -> Boolean,
    ): Sequence<Run> =
        sequence {
            // The second of two photos that Immich takes for one, when both are of the same moment.
            val places =
                orNothing { api.duplicates() }.mapNotNull { group ->
                    val left =
                        group.assets
                            .filter { isOurs(it) && it.tags.none { tag -> tag.value in Trash.TAGS } }
                            .sortedBy { it.localDateTime }
                    left
                        .zipWithNext()
                        .filter { (a, b) -> !isKnown(a.id) || !isKnown(b.id) }
                        .lastOrNull { (a, b) -> b.takenAt() - a.takenAt() <= Candidates.SCENE_GAP }
                        ?.second
                }
            val seen = HashSet<String>()
            for (place in random?.let(places::shuffled) ?: places.sortedByDescending { it.takenAt() }) {
                if (place.id in seen) continue
                val run = around(place, PLACE_SIZE, PLACE) ?: continue
                seen += place.id
                run.photos.mapTo(seen) { it.id }
                yield(run)
            }
        }.take(PLACES)

    /** With what comes a little after [asset] too: a burst must be there as a whole. */
    private fun around(
        asset: Asset,
        size: Int,
        after: Duration,
    ): Run? {
        // Immich compares the real time, the scenes have the time of the place.
        val until = asset.created()?.plus(after) ?: return null
        return Run(own(api.photosUntil(until, size, sortedTags())), asset.takenAt() + after.toMillis())
    }

    private fun isOurs(asset: Asset) = isMine(asset) && !isSorted(asset)

    private fun isMine(asset: Asset) = asset.ownerId == userId && !asset.isTrashed && !asset.isOffline && asset.hasDate

    private fun own(assets: List<Asset>) = assets.filter(::isOurs).map { it.toPhoto() }

    override fun faces(id: String) =
        api.faces(id).mapNotNull { face ->
            face.toBox()?.let { FoundFace(it, isNamed = !face.person?.name.isNullOrBlank()) }
        }

    override fun text(id: String) = api.text(id).map { it.text }

    override fun albumsOf(id: String) = api.albums(id)

    override fun countPerson(id: String) = api.countPerson(id)

    override fun count() = api.count()

    override fun memory(
        today: LocalDate,
        isOut: (String) -> Boolean,
    ) = api.memory(userId, today, isOut = isOut)

    override fun sameMonth(
        today: LocalDate,
        years: Int,
        isOut: (String) -> Boolean,
    ) = api.sameMonth(userId, today, years, isOut = isOut)

    override fun place(id: String) = api.place(id)

    override fun albums() = api.albums()

    override fun years() = api.years()

    override fun months() = api.months()

    override fun month(
        month: YearMonth,
        place: Place,
        size: Int,
    ): ClutterPage {
        val page = api.search(of(month), place.cursor, size, SearchOrder("asc", "localDateTime"))
        val photos = own(page.items).filter { YearMonth.from(it.day) == month }
        return ClutterPage(photos, page.nextCursor?.let { Place(cursor = it) }, page.items.size)
    }

    override fun count(month: YearMonth) = api.count(of(month))

    /** Immich compares the real time, the month is the one of the place: a day more on each side. */
    private fun of(month: YearMonth) =
        SearchFilter(
            takenAt =
                Taken(
                    gte = "${month.atDay(1).minusDays(1)}T00:00:00Z",
                    lte = "${month.atEndOfMonth().plusDays(2)}T00:00:00Z",
                ),
            tagIds = unsorted(),
            trashedAt = IsNull(true),
            isFavorite = Is(false),
        )

    /** The reminders need the search by meaning and the reading of the text, which can each be off in Immich. */
    override fun knows(clutter: Clutter): Boolean =
        clutter != Clutter.REMINDERS || api.features().let { it.smartSearch && it.ocr }

    /** Not told for the reminders: the search stops long before the end of the library. */
    override fun count(clutter: Clutter): Int =
        if (clutter == Clutter.REMINDERS) 0 else filters(clutter).sumOf(api::count)

    /** The library may hold 100 000 photos: the server chooses the candidates, and the most likely ones come first. */
    override fun clutter(
        clutter: Clutter,
        place: Place,
        size: Int,
    ): ClutterPage {
        if (clutter == Clutter.REMINDERS) return reminders(place)
        if (clutter == Clutter.PHOTO_COPIES) return everything(place)
        if (clutter.isSets) return allFilms(clutter)
        val passes = filters(clutter)
        if (passes.isEmpty()) return ClutterPage(emptyList(), null, 0)
        // Nothing is looked at more closely there: a long page costs no more than a short one.
        val length = if (clutter == Clutter.VIDEO_SHORT) FILMS else size
        val page = api.search(passes[place.pass], place.cursor, length, order(clutter))
        val next =
            when {
                page.nextCursor != null -> place.copy(cursor = page.nextCursor)
                place.pass < passes.lastIndex -> Place(place.pass + 1)
                else -> null
            }
        val photos = own(page.items)
        return ClutterPage(if (clutter == Clutter.VIDEO_SHORT) alone(photos) else photos, next, page.items.size)
    }

    /**
     * Without those that are the moving part of a photo, filmed with it and called like it. Immich hides them once it has put
     * both together, which it does not do for all the ways to send them.
     */
    private fun alone(films: List<Photo>): List<Photo> {
        val photos =
            films
                .filter { it.duration in 1 until Cleaning.SHORT_VIDEO }
                .map { it.fileName.substringBeforeLast('.') + "." }
                .distinct()
                .chunked(NAMES)
                .flatMap { names ->
                    val called = names.map { SearchBranch(Pattern(startsWith = it)) }
                    own(api.search(SearchFilter(trashedAt = IsNull(true), or = called), null, FILMS).items)
                }.groupBy { it.stem }
        return films.filter { film ->
            photos[film.stem].orEmpty().none { abs(it.takenAt - film.takenAt) <= WITH_PHOTO }
        }
    }

    /** What was sorted too: the poorer version may have been kept before the other one was seen. */
    private fun everything(place: Place): ClutterPage {
        val page = api.search(filters(Clutter.PHOTO_COPIES).single(), place.cursor, FILMS)
        val photos = page.items.filter(::isMine).map { it.toPhoto() }
        return ClutterPage(photos, page.nextCursor?.let { Place(cursor = it) }, page.items.size)
    }

    /** The library holds far fewer videos than photos: [FilmSearch] needs them all together. */
    private fun allFilms(clutter: Clutter): ClutterPage {
        val filter = filters(clutter).single()
        val films = ArrayList<Photo>()
        var cursor: String? = null
        do {
            val page = api.search(filter, cursor, FILMS)
            films += own(page.items)
            cursor = page.nextCursor
        } while (cursor != null)
        return ClutterPage(films, null, films.size)
    }

    private fun order(clutter: Clutter): SearchOrder? =
        when (clutter) {
            Clutter.VIDEO_LARGE -> SearchOrder("desc", "fileSizeInBytes")
            Clutter.VIDEO_SHORT -> SearchOrder("asc", "fileSizeInBytes")
            else -> null
        }

    /** An Immich that does not answer this search, or no longer, has no reminders: it is no failure. */
    private fun reminders(place: Place): ClutterPage {
        val page =
            try {
                // A camera: what was received or saved is another matter.
                Reminders(api).page(place, filter(REMINDER_AGE, hasCamera = true))
            } catch (e: ImmichException) {
                if (e.status == 401 || e.isPassing) throw e
                return ClutterPage(emptyList(), null, 0)
            }
        return ClutterPage(own(page.items), page.next, page.seen, page.otherwise, page.isPlain)
    }

    private fun filters(clutter: Clutter): List<SearchFilter> =
        when (clutter) {
            Clutter.PHOTO_COPIES -> {
                listOf(SearchFilter(trashedAt = IsNull(true)))
            }

            Clutter.SCREENSHOTS -> {
                listOf(filter(Cleaning.SCREENSHOT_AGE, hasCamera = false, or = SCREENSHOT_NAMES))
            }

            Clutter.RECEIPTS -> {
                listOf(filter(RECEIPT_AGE, or = RECEIPT_WORDS.map { SearchBranch(ocr = Matches(it)) }))
            }

            Clutter.RECEIVED -> {
                listOf(filter(REMINDER_AGE, hasCamera = false, or = MESSAGE_NAMES))
            }

            // They have a search of their own.
            Clutter.REMINDERS, Clutter.MONTH -> {
                emptyList()
            }

            // What is left has all that the copy had: its albums too.
            Clutter.VIDEO_COPIES -> {
                listOf(SearchFilter(type = FILM, tagIds = unsorted(), trashedAt = IsNull(true)))
            }

            Clutter.VIDEO_SHORT -> {
                listOf(filter(0, fileSize = Within(lt = SHORT_FILE)).copy(type = FILM))
            }

            Clutter.VIDEO_SCREENS -> {
                listOf(filter(Cleaning.SCREENSHOT_AGE, or = RECORDING_NAMES).copy(type = FILM))
            }

            Clutter.VIDEO_RECEIVED -> {
                listOf(filter(REMINDER_AGE, or = MESSAGE_NAMES).copy(type = FILM))
            }

            // Kept once for another reason, a video is still as heavy, and may have other takes.
            Clutter.VIDEO_LARGE, Clutter.VIDEO_ALIKE -> {
                listOf(SearchFilter(type = FILM, trashedAt = IsNull(true), isFavorite = Is(false)))
            }

            // A blurred photo makes a small file: the smallest ones first, so that the first page is soon full.
            Clutter.BLURRED -> {
                listOf(Within(lt = TINY_FILE), Within(TINY_FILE, Cleaning.SMALL_FILE)).map {
                    filter(0, hasCamera = true, fileSize = it)
                }
            }
        }

    private fun filter(
        age: Long,
        hasCamera: Boolean? = null,
        fileSize: Within? = null,
        or: List<SearchBranch>? = null,
    ) = SearchFilter(
        takenAt = Taken(now().minus(age, ChronoUnit.DAYS).toString()),
        tagIds = unsorted(),
        trashedAt = IsNull(true),
        isFavorite = Is(false),
        hasAlbums = Is(false),
        hasPeople = Is(false),
        make = hasCamera?.let { IsNull(!it) },
        fileSizeInBytes = fileSize,
        or = or,
    )

    private fun unsorted() = sortedTags().ifEmpty { null }?.let { Among(none = it) }

    private companion object {
        val FILM = Equals("VIDEO")
        const val FILMS = 1_000

        /** Asked for together. */
        const val NAMES = 50

        /** A day: many videos give their time in UTC, unlike the photos. The names of a camera come again much later. */
        const val WITH_PHOTO = 86_400_000L

        /** Three seconds, by the best of the phones. */
        const val SHORT_FILE = 60_000_000L

        /** Two years: the time a receipt serves as a guarantee in Europe. */
        const val RECEIPT_AGE = 730L

        /** Six months: the car is no longer parked there, and what the label was for is bought. */
        const val REMINDER_AGE = 182L
        const val TINY_FILE = 1_000_000L

        /** A place where something is likely: just what is around it. */
        const val PLACES = 8
        const val PLACE_SIZE = 100
        val PLACE: Duration = Duration.ofMinutes(30)

        /** Around a random photo, anything will do. */
        val DIP: Duration = Duration.ofHours(6)

        val SCREENSHOT_NAMES =
            listOf("screenshot", "screen shot", "screen_shot", "capture d", "capture_d", "bildschirmfoto")
                .map { SearchBranch(Pattern(like = it)) } +
                // The iPhone.
                SearchBranch(Pattern(startsWith = "IMG_", endsWith = ".PNG"))

        /** Android, Samsung, the iPhone, and the word itself. */
        val RECORDING_NAMES =
            listOf("screen_record", "screen record", "screenrecord", "enregistrement de l").map {
                SearchBranch(Pattern(like = it))
            } + listOf("screen-20", "RPReplay").map { SearchBranch(Pattern(startsWith = it)) }

        /** WhatsApp, Signal, Messenger. The others name the pictures as cameras do. */
        val MESSAGE_NAMES =
            listOf(SearchBranch(Pattern(like = "-WA"))) +
                listOf("signal-", "received_").map { SearchBranch(Pattern(startsWith = it)) }

        /** For the search, which is a loose one: [Cleaning] then reads the whole text. */
        val RECEIPT_WORDS = listOf("TTC", "TVA", "SIRET", "ticket", "facture", "receipt", "subtotal")

        /** A key made by an older version has fewer rights; one that was removed stops everything. */
        fun <T> orNothing(call: () -> List<T>): List<T> =
            try {
                call()
            } catch (e: ImmichException) {
                if (e.status == 401) throw e
                emptyList()
            }
    }
}

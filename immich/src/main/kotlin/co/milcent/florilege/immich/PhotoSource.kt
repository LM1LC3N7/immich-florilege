package co.milcent.florilege.immich

import co.milcent.florilege.engine.FaceBox
import co.milcent.florilege.engine.Photo
import java.io.IOException
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Some photos, and where the next ones are. */
class PhotoPage(
    val photos: List<Photo>,
    val next: String? = null,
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
    ): List<List<Photo>> = emptyList()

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
    fun memory(today: LocalDate): Photo?

    @Throws(IOException::class)
    fun albums(): List<Album>
}

/** [seen]: photos gone through, whatever became of them. */
class ClutterPage(
    val photos: List<Photo>,
    val next: Place?,
    val seen: Int,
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
    ) = api.randomPhotos(userId, places, size, sortedTags()).map(::own)

    private fun own(assets: List<Asset>) =
        assets
            .filter { it.ownerId == userId && !it.isTrashed && !it.isOffline && it.hasDate && !isSorted(it) }
            .map { it.toPhoto() }

    override fun copies() =
        api.duplicates().flatMap { group -> group.assets.map { it.id to group.duplicateId } }.toMap()

    override fun faces(id: String) =
        api.faces(id).mapNotNull { face ->
            face.toBox()?.let { FoundFace(it, isNamed = !face.person?.name.isNullOrBlank()) }
        }

    override fun text(id: String) = api.text(id).map { it.text }

    override fun albumsOf(id: String) = api.albums(id)

    override fun countPerson(id: String) = api.countPerson(id)

    override fun count() = api.count()

    override fun memory(today: LocalDate) = api.memory(userId, today)

    override fun albums() = api.albums()

    override fun count(clutter: Clutter): Int = filters(clutter).sumOf(api::count)

    /** The library may hold 100 000 photos: the server chooses the candidates, and the most likely ones come first. */
    override fun clutter(
        clutter: Clutter,
        place: Place,
        size: Int,
    ): ClutterPage {
        val passes = filters(clutter)
        val page = api.search(passes[place.pass], place.cursor, size)
        val next =
            when {
                page.nextCursor != null -> place.copy(cursor = page.nextCursor)
                place.pass < passes.lastIndex -> Place(place.pass + 1)
                else -> null
            }
        return ClutterPage(own(page.items), next, page.items.size)
    }

    private fun filters(clutter: Clutter): List<SearchFilter> =
        when (clutter) {
            Clutter.SCREENSHOTS -> {
                listOf(filter(Cleaning.SCREENSHOT_AGE, hasCamera = false, or = SCREENSHOT_NAMES))
            }

            Clutter.RECEIPTS -> {
                listOf(filter(RECEIPT_AGE, or = RECEIPT_WORDS.map { SearchBranch(ocr = Matches(it)) }))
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
        tagIds = sortedTags().ifEmpty { null }?.let { Among(none = it) },
        trashedAt = IsNull(true),
        isFavorite = Is(false),
        hasAlbums = Is(false),
        hasPeople = Is(false),
        make = hasCamera?.let { IsNull(!it) },
        fileSizeInBytes = fileSize,
        or = or,
    )

    private companion object {
        /** Two years: the time a receipt serves as a guarantee in Europe. */
        const val RECEIPT_AGE = 730L
        const val TINY_FILE = 1_000_000L

        val SCREENSHOT_NAMES =
            listOf("screenshot", "screen shot", "screen_shot", "capture d", "capture_d", "bildschirmfoto")
                .map { SearchBranch(Pattern(like = it)) } +
                // The iPhone.
                SearchBranch(Pattern(startsWith = "IMG_", endsWith = ".PNG"))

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

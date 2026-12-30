package co.milcent.florilege

import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.Album
import co.milcent.florilege.immich.Applied
import co.milcent.florilege.immich.Bin
import co.milcent.florilege.immich.Cleaning
import co.milcent.florilege.immich.Clutter
import co.milcent.florilege.immich.ClutterPage
import co.milcent.florilege.immich.Decision
import co.milcent.florilege.immich.LibraryCount
import co.milcent.florilege.immich.PhotoPage
import co.milcent.florilege.immich.PhotoSource
import co.milcent.florilege.immich.Place
import co.milcent.florilege.immich.Selection
import co.milcent.florilege.immich.day
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.util.Base64

/** The photos of the phone, for who has no Immich. Faces, text and people are not known there. */
class PhoneSource(
    private val gallery: Gallery,
    private val now: () -> Long = System::currentTimeMillis,
) : PhotoSource {
    /** Read once: Android gives them all in a moment. */
    private val all by lazy { gallery.all() }

    override fun photos(
        cursor: String?,
        selection: Selection?,
    ): PhotoPage {
        val album = selection?.album
        val photos = all.filter { album == null || it.folder == album.id }.map { it.photo }
        // The first ones apart: something shows up while the copies are looked for.
        val from = cursor?.toInt() ?: 0
        val to = if (cursor == null) minOf(FIRST, photos.size) else photos.size
        return PhotoPage(photos.subList(from, to), if (to < photos.size) "$to" else null)
    }

    /** The same file twice, in two folders for instance. Only those of the same size are read. */
    override fun copies(): Map<String, String> =
        all
            .groupBy { it.photo.fileSize }
            .values
            .filter { it.size > 1 }
            .flatten()
            .mapNotNull { copy -> gallery.sha1(copy.photo.id)?.let { copy.photo.id to it.text() } }
            .toMap()

    override fun detailed(photo: Photo) = gallery.detailed(photo)

    /** Nothing reads text here, nor knows what a photo shows. */
    override fun knows(clutter: Clutter) = clutter == Clutter.SCREENSHOTS || clutter == Clutter.BLURRED

    override fun clutter(
        clutter: Clutter,
        place: Place,
        size: Int,
    ): ClutterPage {
        val candidates = candidates(clutter)
        val from = place.cursor?.toInt() ?: 0
        val to = minOf(from + size, candidates.size)
        val next = if (to < candidates.size) Place(cursor = "$to") else null
        return ClutterPage(candidates.subList(from, to), next, to - from)
    }

    override fun count(clutter: Clutter) = candidates(clutter).size

    private fun candidates(clutter: Clutter): List<Photo> {
        val photos = all.map { it.photo }
        return when (clutter) {
            Clutter.SCREENSHOTS -> {
                photos.filter { it.isScreenshot && it.takenAt < now() - Cleaning.SCREENSHOT_AGE * DAY }
            }

            // A blurred photo makes a small file.
            Clutter.BLURRED -> {
                photos.filter { it.camera != null && it.fileSize < Cleaning.SMALL_FILE }.sortedBy { it.fileSize }
            }

            else -> {
                emptyList()
            }
        }
    }

    override fun count() = LibraryCount(all.size, videos = 0)

    override fun memory(
        today: LocalDate,
        isOut: (String) -> Boolean,
    ): Photo? {
        val last = today.minusYears(1).plusDays(1).toEpochDay()
        val old = all.map { it.photo }.filter { it.camera != null && it.takenAt < last * DAY && !isOut(it.id) }

        // Around the same day, a few days early at most.
        fun isNear(photo: Photo): Boolean =
            (0..NEAR).any { photo.day.plusDays(it).let { near -> near.dayOfYear == today.dayOfYear } }
        val near = old.filter(::isNear)
        return near
            .filter { it.isFavorite }
            .ifEmpty { near }
            .ifEmpty { old }
            .randomOrNull()
    }

    override fun sameMonth(
        today: LocalDate,
        years: Int,
        isOut: (String) -> Boolean,
    ): Map<Int, List<Photo>> =
        all
            .map { it.photo }
            .filter { it.camera != null && it.day.month == today.month && it.day.year < today.year && !isOut(it.id) }
            .shuffled()
            .groupBy { it.day.year }
            .takeIf { it.size >= years }
            .orEmpty()

    /** The folders: the camera, the pictures received... */
    override fun albums() =
        all.groupBy { it.folder }.map { (id, photos) ->
            val latest = photos.maxOf { it.photo.takenAt }
            // The highest identifier tells when a photo was added.
            val added =
                photos.maxOf {
                    it.photo.id
                        .substringAfterLast('/')
                        .padStart(12, '0')
                }
            Album(
                id,
                photos.first().folderName,
                photos.size,
                Instant.ofEpochMilli(latest).toString(),
                added,
                photos.maxBy { it.photo.takenAt }.photo.id,
            )
        }

    override fun years() =
        all
            .groupingBy { it.photo.day.year }
            .eachCount()

    override fun months() =
        all
            .groupingBy { YearMonth.from(it.photo.day) }
            .eachCount()

    override fun month(
        month: YearMonth,
        place: Place,
        size: Int,
    ): ClutterPage {
        val photos = all.map { it.photo }.filter { YearMonth.from(it.day) == month }.sortedBy { it.takenAt }
        return ClutterPage(photos, null, photos.size)
    }

    override fun count(month: YearMonth) = months()[month] ?: 0

    private companion object {
        const val FIRST = 250
        const val NEAR = 3L
        const val DAY = 24 * 3_600_000L
    }
}

/**
 * The trash of the phone, when it holds the only copy. Android has the last word: [apply] only tells what may go, and the
 * model then asks Android for it.
 */
class PhoneBin(
    private val gallery: Gallery,
    private val sums: SortedSums,
) : Bin {
    /** As with Immich: the whole scene stays as it is when a photo to keep is gone. */
    override fun apply(decision: Decision): Applied {
        val now = gallery.get(decision.kept + decision.spare).filterValues { !it.isTrashed }
        val spare = decision.spare.filter { it in now && it !in decision.kept }
        val isWhole = now.keys.containsAll(decision.kept)
        val removable = spare.filter { isWhole && !now.getValue(it).isDear }
        // First: Immich must know them one day, even if the app is closed in the middle.
        remember(now.keys - removable.toSet(), isKept = true)
        remember(removable, isKept = false)
        return Applied(removable.toSet(), spare.size - removable.size)
    }

    override fun undo(decision: Decision) = sums.forget(sumsOf(decision.kept + decision.spare))

    override fun recover(id: String) = remember(listOf(id), isKept = true)

    override fun stillThere(ids: List<String>): List<String> =
        gallery.get(ids).let { now -> ids.filter { now[it]?.isTrashed == true } }

    /**
     * What Android is to be asked for, looked at again: the answers may be days old. [keptWith] gives the photos that were
     * kept in place of one: without them, it may be the last of its scene.
     */
    fun move(
        ids: Collection<String>,
        toTrash: Boolean,
        keptWith: (String) -> Collection<String>,
    ): PhoneMove {
        val kept = if (toTrash) ids.associateWith(keptWith) else emptyMap()
        val now = gallery.get(ids + kept.values.flatten())
        val movable =
            ids.filter { id ->
                val photo = now[id]
                val stays = kept[id].orEmpty().all { now[it]?.isTrashed == false }
                photo != null && photo.isTrashed != toTrash && stays && !(toTrash && photo.isDear)
            }
        return PhoneMove(toTrash, movable.associateWith(::listOf))
    }

    private val PhonePhoto.isDear get() = photo.isProtected

    private fun remember(
        ids: Collection<String>,
        isKept: Boolean,
    ) = sums.add(sumsOf(ids), isKept)

    private fun sumsOf(ids: Collection<String>) = ids.mapNotNull { gallery.sha1(it)?.text() }
}

/** As Immich writes it. */
private fun ByteArray.text(): String = Base64.getEncoder().encodeToString(this)

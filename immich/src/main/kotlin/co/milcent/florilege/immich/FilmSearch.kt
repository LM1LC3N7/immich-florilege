package co.milcent.florilege.immich

import co.milcent.florilege.engine.FilmCopies
import co.milcent.florilege.engine.Fingerprint
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Raster
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.IOException

/** Opens a video without taking all of it from the server; null for one that the device does not read. */
fun interface FilmReader {
    @Throws(IOException::class)
    fun open(id: String): FilmPictures?
}

/** The pictures of one video. */
interface FilmPictures : AutoCloseable {
    /** The one shown at [time], in milliseconds. */
    @Throws(IOException::class)
    fun at(time: Long): Raster?
}

/**
 * Videos that go together: copies of one another, or takes of one scene. The library holds far fewer videos than photos:
 * all of them are listed at once, then compared a few at a time.
 */
internal class FilmSearch(
    private val source: PhotoSource,
    private val pictures: PictureReader,
    private val reader: FilmReader?,
) {
    private var films: List<Photo>? = null
    private var candidates: List<FilmCopies.Candidate> = emptyList()
    private var runs: List<List<Photo>> = emptyList()
    private val copied = HashSet<String>()

    /** Of the run at hand only: those of a whole library would not fit in the memory. */
    private val thumbnails = HashMap<String, Fingerprint?>()

    /** One set at most, or none after a few tries: something shows up as soon as it is found. */
    suspend fun look(
        clutter: Clutter,
        place: Place,
        isCleared: (String) -> Boolean,
        known: (String) -> Boolean,
    ): Finds {
        val all =
            films ?: source
                .clutter(clutter, Place(), Cleaning.PAGE)
                .photos
                .filter { !it.isStacked }
                .also(::prepare)
        val isCopies = clutter == Clutter.VIDEO_COPIES
        val size = if (isCopies) candidates.size else runs.size
        var at = place.pass
        val cleared = HashSet<String>()
        var found = emptyList<List<Photo>>()
        while (at < size && at < place.pass + TRIES && found.isEmpty()) {
            found =
                if (isCopies) {
                    val copies = copies(candidates[at], { isCleared(it) || it in cleared }, known) { cleared += it }
                    listOfNotNull(copies)
                } else {
                    takes(runs[at], isCleared, known)
                }
            at++
            thumbnails.clear()
        }
        return Finds(
            photos = found.flatMap { it.drop(1) },
            next = Place(at).takeIf { at < size },
            // What takes the time is to compare: the videos count as they are gone through.
            seen = share(all.size, at, size) - if (place.pass == 0) 0 else share(all.size, place.pass, size),
            cleared = cleared,
            better = found.flatMap { set -> set.drop(1).map { it.id to set.first() } }.toMap(),
        )
    }

    private fun share(
        films: Int,
        at: Int,
        size: Int,
    ) = if (size == 0) films else (films.toLong() * at / size).toInt()

    private fun prepare(all: List<Photo>) {
        films = all
        candidates = FilmCopies.candidates(all)
        // What Immich already put together is not looked at again.
        val free = all.filter { !it.isProtected && it.duration >= FilmCopies.SHORTEST }
        val groups =
            free
                .filter { it.serverGroup != null }
                .groupBy { it.serverGroup }
                .values
                .filter { it.size > 1 }
        val grouped = groups.flatten().mapTo(HashSet()) { it.id }
        runs = groups.map { group -> group.sortedBy { it.takenAt } } +
            FilmCopies.neighbours(free.filter { it.id !in grouped })
    }

    /** The better one first; null when nothing is a copy of it. */
    private suspend fun copies(
        candidate: FilmCopies.Candidate,
        isCleared: (String) -> Boolean,
        known: (String) -> Boolean,
        clear: (String) -> Unit,
    ): List<Photo>? {
        val better = candidate.better
        if (better.id in copied) return null
        val copies =
            Opened(better).use { best ->
                candidate.others.filter { other ->
                    val pair = "${better.id} ${other.id}"
                    if (other.id in copied || known(other.id) || isCleared(pair)) return@filter false
                    // Seen to be the same another day: the files never change, and the person looks at both.
                    if (isCleared(SAME + pair)) return@filter true
                    val isSame = Opened(other).use { isSame(best, it) }
                    if (isSame == false) clear(pair)
                    if (isSame == true) clear(SAME + pair)
                    isSame ?: FilmCopies.isSureUnseen(better, other)
                }
            }
        copies.mapTo(copied) { it.id }
        return if (copies.isEmpty()) null else listOf(better) + copies
    }

    /** Null when one of them cannot be read. */
    private suspend fun isSame(
        a: Opened,
        b: Opened,
    ): Boolean? {
        for (places in FilmCopies.places(a.film, b.film)) {
            var isSame = true
            for ((inA, inB) in places) {
                // Leaving the screen stops it: each picture takes a while.
                currentCoroutineContext().ensureActive()
                val (first, second) =
                    coroutineScope {
                        val other = async { b.at(inB) }
                        a.at(inA) to other.await()
                    }
                // Two at once may be too much for the phone: once more, alone.
                val one = first ?: a.at(inA) ?: return null
                val two = second ?: b.at(inB) ?: return null
                isSame = FilmCopies.isSamePicture(one, two)
                if (!isSame) break
            }
            if (isSame) return true
        }
        return false
    }

    /** Opened only when a picture is needed that was not seen yet. */
    private inner class Opened(
        val film: Photo,
    ) : AutoCloseable {
        private var pictures: FilmPictures? = null
        private var isTried = false
        private val seen = HashMap<Long, Fingerprint?>()

        fun at(time: Long): Fingerprint? =
            seen.getOrPut(time) {
                if (!isTried) pictures = read { reader?.open(film.id) }
                isTried = true
                read { pictures?.at(time) }?.let(Fingerprint::of)
            }

        override fun close() {
            pictures?.close()
        }
    }

    /** Sets of videos of one scene. Nothing goes there unless it is touched: a small doubt is no harm. */
    private suspend fun takes(
        run: List<Photo>,
        isCleared: (String) -> Boolean,
        known: (String) -> Boolean,
    ): List<List<Photo>> {
        val left = run.filterNot { known(it.id) }
        if (left.size < 2 || left.all { isCleared(it.id) }) return emptyList()
        val sets =
            if (FilmCopies.isOneForServer(left[0], left[1])) {
                listOf(left)
            } else {
                val sets = ArrayList<MutableList<Photo>>()
                for (film in left) {
                    currentCoroutineContext().ensureActive()
                    val own = picture(film) ?: continue
                    val set =
                        sets.firstOrNull { set ->
                            set.any {
                                FilmCopies.isSameShape(it, film) &&
                                    picture(it)?.let { p -> FilmCopies.isAlike(p, own) } == true
                            }
                        }
                    if (set != null) set += film else sets += mutableListOf(film)
                }
                sets
            }
        // A camera that films the same place all year: a card for each few of them.
        return sets.flatMap { it.chunked(TOGETHER) }.filter { set -> set.size > 1 && !set.all { isCleared(it.id) } }
    }

    /** The one that stands for the video, made by Immich: nothing of the video itself is downloaded. */
    @Suppress("RedundantSuspendModifier") // Not on the web.
    private suspend fun picture(film: Photo): Fingerprint? =
        thumbnails.getOrPut(film.id) { read { pictures.glance(film.id) }?.let(Fingerprint::of) }

    private companion object {
        /** Candidates gone through before the progress moves. */
        const val TRIES = 5
        const val TOGETHER = 6

        /** Before a pair that is not to be compared again, although it is one. */
        const val SAME = "="
    }
}

package co.milcent.florilege.immich

import co.milcent.florilege.engine.Candidates
import co.milcent.florilege.engine.Fingerprint
import co.milcent.florilege.engine.Grouping
import co.milcent.florilege.engine.Measures
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Ranking
import co.milcent.florilege.engine.Shot
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException

/**
 * The same photo twice, at any date: sent by a message, exported, compressed. The sorting only compares what was not
 * sorted yet, so that a poor version kept one day never meets the good one: here, all the photos are gone through.
 *
 * What the library tells chooses the groups to look at, then the thumbnails rule most of them out.
 */
class CopySearch(
    private val source: PhotoSource,
    private val pictures: PictureReader,
) {
    private val listed = ArrayList<Photo>()

    /** Null until everything is listed. */
    private var groups: List<List<Photo>>? = null

    /** Photos to be counted while the groups are compared: the listing counts for one half. */
    private var left = 0
    private val looks = Semaphore(TOGETHER)

    /** Whole pictures take a lot of memory. */
    private val pixels = Semaphore(2)

    /** One page of the listing, then a few groups. */
    @Throws(IOException::class)
    suspend fun look(
        place: Place,
        isCleared: (String) -> Boolean,
        known: (String) -> Boolean,
    ): Finds {
        val all = groups ?: return list(place)
        val until = minOf(place.pass + TRIES, all.size)
        val looked =
            coroutineScope {
                all
                    .subList(place.pass, until)
                    .map { group ->
                        async { looks.withPermit { Look(isCleared).at(group.filterNot { known(it.id) }) } }
                    }.awaitAll()
            }
        val sets = looked.flatMap { it.sets }
        return Finds(
            photos = sets.flatMap { it.drop(1) },
            next = Place(until).takeIf { until < all.size },
            seen = share(until, all.size) - share(place.pass, all.size),
            cleared = looked.flatMapTo(HashSet()) { it.cleared },
            better = sets.flatMap { set -> set.drop(1).map { it.id to set.first() } }.toMap(),
        )
    }

    private fun share(
        at: Int,
        size: Int,
    ) = (left.toLong() * at / size).toInt()

    private fun list(place: Place): Finds {
        val page = source.clutter(Clutter.PHOTO_COPIES, place, Cleaning.PAGE)
        val half = page.seen / 2
        val next = page.next
        if (next != null) {
            listed += page.photos
            left += page.seen - half
            return Finds(emptyList(), next, half)
        }
        val copies = source.copies()
        val photos =
            (listed + page.photos).map { photo ->
                copies[photo.id]?.let { photo.copy(serverGroup = it) }
                    ?: photo
            }
        val found = Candidates.copies(photos)
        listed.clear()
        left += page.seen - half
        groups = found
        // Nothing to compare: that half is done too.
        return if (found.isEmpty()) Finds(emptyList(), null, half + left) else Finds(emptyList(), Place(), half)
    }

    /** At one group. */
    private inner class Look(
        private val isCleared: (String) -> Boolean,
    ) {
        val sets = ArrayList<List<Photo>>()
        val cleared = HashSet<String>()
        private val glances = HashMap<String, Fingerprint?>()
        private val shots = HashMap<String, Shot?>()

        /** Finds the [sets], the better version first in each. */
        suspend fun at(group: List<Photo>): Look {
            var left = group
            while (left.size > 1) {
                // Two poor versions may have nothing to tell that one comes from the other: each is compared to the best one.
                val best = Ranking.bestCopy(left)
                val others = left.filter { it.id != best.id && isSame(best, it) }
                val going = others.filter { !it.isProtected }
                if (going.isNotEmpty()) sets += listOf(best) + going
                left = left - best - others.toSet()
            }
            return this
        }

        /** False in doubt, and when one cannot be read: then it is looked at again another day. */
        private suspend fun isSame(
            a: Photo,
            b: Photo,
        ): Boolean {
            val pair = pair(a.id, b.id)
            if (isCleared(pair)) return false
            if (isCleared(SAME + pair)) return true
            val answer = compare(a, b) ?: return false
            cleared += if (answer) SAME + pair else pair
            return answer
        }

        private suspend fun compare(
            a: Photo,
            b: Photo,
        ): Boolean? {
            if (!Grouping.isSavedAgain(a, b)) return false
            val one = glances.getOrPut(a.id) { glance(a) } ?: return null
            val two = glances.getOrPut(b.id) { glance(b) } ?: return null
            if (Grouping.isOther(one, two)) return false
            val first = shots.getOrPut(a.id) { shot(a) } ?: return null
            val second = shots.getOrPut(b.id) { shot(b) } ?: return null
            return Grouping.isCopy(first, second) || Grouping.isPoorCopy(first, second)
        }
    }

    @Suppress("RedundantSuspendModifier") // Not on the web.
    private suspend fun glance(photo: Photo): Fingerprint? =
        read { pictures.glance(photo.id) }?.let(Fingerprint::of)

    private suspend fun shot(photo: Photo): Shot? {
        // Two pages of one form look the same, down to most of their words.
        val text = read { source.text(photo.id) }.orEmpty().joinToString(" ")
        return pixels.withPermit {
            read { pictures.read(photo.id) }?.let { image ->
                val measures = Measures.of(image)
                Shot(photo, measures.fingerprint, measures.quality, text = text, isPaper = measures.isPaper)
            }
        }
    }

    companion object {
        /** Groups gone through before the progress moves. */
        private const val TRIES = 8
        private const val TOGETHER = 4

        /** Before a pair that is one picture, and is not to be compared again. */
        private const val SAME = "="

        /** How the log calls two photos. */
        fun pair(
            a: String,
            b: String,
        ) = if (a < b) "$a $b" else "$b $a"
    }
}

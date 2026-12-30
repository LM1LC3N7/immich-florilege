package co.milcent.florilege.immich

import co.milcent.florilege.engine.Advice
import co.milcent.florilege.engine.Candidates
import co.milcent.florilege.engine.Fingerprint
import co.milcent.florilege.engine.Grouping
import co.milcent.florilege.engine.Measures
import co.milcent.florilege.engine.Photo
import co.milcent.florilege.engine.Ranking
import co.milcent.florilege.engine.Shot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException

/** Some groups were compared. */
class Copies(
    val scenes: List<Advice>,
    /** Pairs that need no other look, see [CopySearch.pair]. */
    val cleared: Set<String>,
)

/**
 * The same photo twice, at any date: sent by a message, exported, compressed. [Simulation] only compares what was not
 * sorted yet, so that a poor version kept one day never meets the good one: here, all the photos are gone through.
 *
 * What the library tells chooses the groups to look at, then the thumbnails rule most of them out.
 */
class CopySearch(
    private val source: PhotoSource,
    private val pictures: PictureReader,
    private val pace: Pace = object : Pace {},
) {
    private val looks = Semaphore(TOGETHER)

    /** Whole pictures take a lot of memory. */
    private val pixels = Semaphore(2)

    /** Without the photos that are [taken]: answered, or shown elsewhere. [onListed] gets all that the library holds. */
    fun run(
        isCleared: (String) -> Boolean = { false },
        taken: (String) -> Boolean = { false },
        onListed: suspend (Set<String>) -> Unit = {},
    ): Flow<Copies> =
        flow {
            val photos = ArrayList<Photo>()
            var cursor: String? = null
            do {
                pace.awake()
                val page = source.everything(cursor)
                photos += page.photos
                cursor = page.next
            } while (cursor != null)
            onListed(photos.mapTo(HashSet()) { it.id })
            val groups = Candidates.copies(photos)
            // 100 000 photos would take the memory that the comparisons need.
            photos.clear()
            for (some in groups.chunked(TRIES)) {
                pace.hungry()
                pace.awake()
                val looked =
                    coroutineScope {
                        some
                            .map { group ->
                                async {
                                    looks.withPermit { Look(isCleared).at(group.filterNot { taken(it.id) }) }
                                }
                            }.awaitAll()
                    }
                emit(Copies(looked.flatMap { it.scenes }, looked.flatMapTo(HashSet()) { it.cleared }))
            }
        }.flowOn(Dispatchers.IO)

    /** At one group. */
    private inner class Look(
        private val isCleared: (String) -> Boolean,
    ) {
        val scenes = ArrayList<Advice>()
        val cleared = HashSet<String>()
        private val glances = HashMap<String, Fingerprint?>()
        private val shots = HashMap<String, Shot?>()

        /** Finds the [scenes], the better version first in each. */
        suspend fun at(group: List<Photo>): Look {
            var left = group
            while (left.size > 1) {
                // Two poor versions may have nothing to tell that one comes from the other: each is compared to the best one.
                val best = Ranking.bestCopy(left)
                val others = left.filter { it.id != best.id && isSame(best, it) }
                val going = others.filter { !it.isProtected }
                if (going.isNotEmpty()) scenes += Ranking.adviseCopies(listOf(best) + going).copy(isCopies = true)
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

    private fun glance(photo: Photo): Fingerprint? = read { pictures.glance(photo.id) }?.let(Fingerprint::of)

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
        /** Groups compared before anything is told. */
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

package co.milcent.florilege.engine

import kotlin.math.abs

/**
 * The same video twice: once as it was filmed, once as a messaging app or an export made it again. What the library tells
 * only chooses the pairs to look at: pictures taken in both videos decide.
 */
object FilmCopies {
    /** Shorter ones look too much alike, and are looked at elsewhere. */
    const val SHORTEST = 1_000L

    /** Of the same moment, or one video for the server: the cut may differ a little. */
    private const val MOMENT = 2_000L
    private const val MOMENT_CUT = 1_000L
    private const val MOMENT_HASH = 0.2

    /** At another date only the picture and the length tell. */
    private const val CUT = 200L
    private const val HASH = 0.12

    /**
     * Measured on 6 films of 10 seconds: at least 0.985 between a film and its copy, however small and compressed, and 0.55
     * at most between two films that have nothing in common.
     */
    private const val SAME = 0.96

    /** The resemblance needed by two photos taken a few minutes one after the other, see [Grouping]. */
    private const val ALIKE = 0.75

    /** Of the length: the start and the end are often a pocket, or a blur. */
    private val PLACES = listOf(0.15, 0.5, 0.85)

    /** A video, and those that may be poorer copies of it. */
    class Candidate(
        val better: Photo,
        val others: List<Photo>,
    )

    /** The best videos first: one that turned out to be a copy has no copies of its own. */
    fun candidates(videos: List<Photo>): List<Candidate> {
        val byLength = videos.filter { it.duration >= SHORTEST }.sortedBy { it.duration }
        val best =
            byLength.indices.sortedWith(
                compareByDescending<Int> { byLength[it].pixels }.thenByDescending { byLength[it].fileSize },
            )
        val rank = IntArray(byLength.size)
        best.forEachIndexed { place, index -> rank[index] = place }
        return best.mapNotNull { index ->
            val better = byLength[index]
            val others = ArrayList<Photo>()
            // Around it, as long as the lengths are close.
            for (step in intArrayOf(-1, 1)) {
                var at = index + step
                while (at in byLength.indices && abs(byLength[at].duration - better.duration) <= MOMENT_CUT) {
                    val other = byLength[at]
                    if (rank[at] > rank[index] && !other.isProtected && mayBeCopy(other, better)) others += other
                    at += step
                }
            }
            if (others.isEmpty()) null else Candidate(better, others)
        }
    }

    private fun mayBeCopy(
        a: Photo,
        b: Photo,
    ): Boolean {
        if (!Grouping.sameShape(a, b)) return false
        val cut = abs(a.duration - b.duration)

        fun isNear(limit: Double) =
            a.thumbHash != null && b.thumbHash != null && a.thumbHash.isWithin(limit, b.thumbHash)
        val isOne = isOneForServer(a, b)
        if (abs(a.takenAt - b.takenAt) <= MOMENT) {
            return cut <= MOMENT_CUT && (isOne || a.thumbHash == null || b.thumbHash == null || isNear(MOMENT_HASH))
        }
        // A camera at the door films the same view for the same time, day after day: those are not copies. Made again,
        // a video is smaller, or keeps its name.
        val isAgain = a.pixels != b.pixels || a.stem == b.stem
        return isAgain && (isOne || (cut <= CUT && isNear(HASH)))
    }

    /** Immich compares one picture of each by its meaning: a good hint, but only a hint. */
    fun isOneForServer(
        a: Photo,
        b: Photo,
    ) = a.serverGroup != null && a.serverGroup == b.serverGroup

    /** When nothing of the videos can be read: only what the server takes for one, of the very same length. */
    fun isSureUnseen(
        a: Photo,
        b: Photo,
    ) = isOneForServer(a, b) && abs(a.duration - b.duration) <= CUT

    /**
     * Where to look in [a] and in [b], in milliseconds. The end of one may be missing, or its start: either way, one of these
     * lists shows the same instants.
     */
    fun places(
        a: Photo,
        b: Photo,
    ): List<List<Pair<Long, Long>>> {
        val common = minOf(a.duration, b.duration)
        val fromStart = PLACES.map { (it * common).toLong() }.map { it to it }
        if (abs(a.duration - b.duration) <= CUT) return listOf(fromStart)
        return listOf(fromStart, fromStart.map { (at, _) -> at + a.duration - common to at + b.duration - common })
    }

    fun isSamePicture(
        a: Fingerprint,
        b: Fingerprint,
    ) = a.similarity(b) >= SAME

    fun isSameShape(
        a: Photo,
        b: Photo,
    ) = Grouping.sameShape(a, b)

    /** Two takes of one scene, on the picture that stands for each. */
    fun isAlike(
        a: Fingerprint,
        b: Fingerprint,
    ) = a.similarity(b) >= ALIKE

    /** Videos filmed a few minutes one after the other, the latest first: there may be takes among them. */
    fun neighbours(videos: List<Photo>): List<List<Photo>> {
        val runs = ArrayList<MutableList<Photo>>()
        for (film in videos.filter { it.duration >= SHORTEST }.sortedBy { it.takenAt }) {
            val last = runs.lastOrNull()
            if (last != null && film.takenAt - last.last().takenAt <= Grouping.SCENE_GAP) {
                last += film
            } else {
                runs += mutableListOf(film)
            }
        }
        return runs.filter { it.size > 1 }.reversed()
    }
}

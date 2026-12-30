package co.milcent.florilege.engine

import kotlin.math.abs

/**
 * The same video twice: once as it was filmed, once as a messaging app or an export made it again. On what the library
 * tells only, no video is downloaded.
 */
object FilmCopies {
    /** Shorter ones look too much alike, and are looked at elsewhere. */
    private const val SHORTEST = 1_000L

    /** Of the same moment: the cut may differ a little. */
    private const val MOMENT = 2_000L
    private const val MOMENT_CUT = 1_000L
    private const val MOMENT_HASH = 0.2

    /** At another date only the picture and the length tell. */
    private const val CUT = 200L
    private const val HASH = 0.12

    /** Each copy that may go, and the better one that stays. */
    fun find(videos: List<Photo>): Map<Photo, Photo> {
        val byLength = videos.filter { it.duration >= SHORTEST }.sortedBy { it.duration }
        val found = LinkedHashMap<Photo, Photo>()
        val best =
            byLength.indices.sortedWith(
                compareByDescending<Int> {
                    byLength[it].pixels
                }.thenByDescending { byLength[it].fileSize },
            )
        val rank =
            IntArray(byLength.size).also { ranks ->
                best.forEachIndexed { place, index -> ranks[index] = place }
            }
        for (index in best) {
            val better = byLength[index]
            if (better in found) continue
            // Around it, as long as the lengths are close.
            for (step in intArrayOf(-1, 1)) {
                var at = index + step
                while (at in byLength.indices && abs(byLength[at].duration - better.duration) <= MOMENT_CUT) {
                    val other = byLength[at]
                    if (rank[at] > rank[index] && other !in found && !other.isProtected && isCopy(other, better)) {
                        found[other] = better
                    }
                    at += step
                }
            }
        }
        return found
    }

    internal fun isCopy(
        a: Photo,
        b: Photo,
    ): Boolean {
        if (!Grouping.sameShape(a, b)) return false
        val cut = abs(a.duration - b.duration)
        if (abs(a.takenAt - b.takenAt) <= MOMENT) {
            return cut <= MOMENT_CUT &&
                (a.thumbHash == null || b.thumbHash == null || a.thumbHash.isWithin(MOMENT_HASH, b.thumbHash))
        }
        // A camera at the door films the same view for the same time, day after day: those are not copies. Made again,
        // a video is smaller, or keeps its name.
        val isAgain = a.pixels != b.pixels || a.stem == b.stem
        return isAgain && cut <= CUT && a.thumbHash != null && b.thumbHash != null &&
            a.thumbHash.isWithin(HASH, b.thumbHash)
    }
}

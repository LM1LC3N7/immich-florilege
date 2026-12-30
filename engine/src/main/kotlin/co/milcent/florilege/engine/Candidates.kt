package co.milcent.florilege.engine

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * First pass, on metadata only: which photos deserve a download and a real comparison.
 * It is generous on purpose, the pixels decide in [Grouping].
 */
object Candidates {
    /** The same moment: people move, the phone too. */
    private const val BURST_GAP = 2 * 60_000L

    /** Beyond this, two photos are linked only as copies. */
    const val SCENE_GAP = 5 * 60_000L

    // Distances between thumbhashes. Beyond the first one, two shots seconds apart show another scene.
    private const val BURST_HASH = 1.2
    private const val SCENE_HASH = 0.9
    private const val COPY_HASH = 0.12

    /** One scene taken again by hand: 0.16 at most, when two pictures without a link are at 0.3 for one half of them. */
    private const val LIKELY_HASH = 0.2

    /** Without a thumbhash, only the time tells. */
    private const val LIKELY_GAP = 10_000L
    private const val BRIGHTNESS_STEPS = 63

    /** Photos compared after each one, in time order: enough for a long burst. */
    private const val LOOK_AHEAD = 12

    /** Beyond this a component is cut in time: complete comparisons grow with the square. */
    private const val MAX_SIZE = 40

    fun find(library: List<Photo>): List<List<Photo>> {
        val photos = eligible(library).sortedWith(compareBy({ it.takenAt }, { it.fileName }))
        val links = UnionFind(photos.size)
        linkNeighbours(photos, links)
        linkCopies(photos, links, ::mayBeOne)
        linkSame(photos, links) { it.serverGroup }
        return groups(photos, links)
    }

    /** What may be one picture saved twice, whatever the dates, and nothing else: the latest first. */
    fun copies(library: List<Photo>): List<List<Photo>> {
        val photos = eligible(library).sortedWith(compareBy({ it.takenAt }, { it.fileName }))
        val links = UnionFind(photos.size)
        linkCopies(photos, links, Grouping::isSavedAgain)
        // The server puts look-alikes together too: only those where something was lost on the way.
        photos.indices.filter { photos[it].serverGroup != null }.groupBy { photos[it].serverGroup }.values.forEach {
            for (i in it) for (j in it) if (i < j && Grouping.isSavedAgain(photos[i], photos[j])) links.union(i, j)
        }
        return groups(photos, links).sortedByDescending { group -> group.maxOf { it.takenAt } }
    }

    private fun groups(
        photos: List<Photo>,
        links: UnionFind,
    ) = photos.indices
        .groupBy(links::find)
        .values
        .filter { it.size > 1 }
        .flatMap { group -> cut(group.map(photos::get)) }
        .filter { it.size > 1 }

    /**
     * Two of these photos look like one scene, as far as can be told without a download. The other groups may hold one too,
     * but few do: they come last, or the person would wait for minutes in a library that was already sorted.
     */
    fun isLikely(group: List<Photo>): Boolean {
        val photos = group.sortedBy { it.takenAt }
        return photos.indices.any { i ->
            (i + 1..minOf(i + LOOK_AHEAD, photos.lastIndex)).any { j -> isLikely(photos[i], photos[j]) }
        }
    }

    private fun isLikely(
        a: Photo,
        b: Photo,
    ): Boolean {
        if (a.checksum != null && a.checksum == b.checksum) return true
        if (a.serverGroup != null && a.serverGroup == b.serverGroup) return true
        if (!Grouping.sameShape(a, b)) return false
        val gap = b.takenAt - a.takenAt
        if (a.thumbHash == null || b.thumbHash == null) return gap <= LIKELY_GAP
        return (gap <= SCENE_GAP || Grouping.isSavedAgain(a, b)) && a.thumbHash.isWithin(LIKELY_HASH, b.thumbHash)
    }

    /** Where the most time passes: cut after a fixed number of photos, a scene of a party would end up in two groups. */
    private fun cut(photos: List<Photo>): List<List<Photo>> {
        if (photos.size <= MAX_SIZE) return listOf(photos)
        val at = (1..photos.lastIndex).maxBy { photos[it].takenAt - photos[it - 1].takenAt }
        return cut(photos.subList(0, at)) + cut(photos.subList(at, photos.size))
    }

    /** Leaves out what must stay whole or was already sorted by the person. */
    private fun eligible(library: List<Photo>): List<Photo> {
        val rawTwins =
            library
                .groupBy { it.stem }
                .values
                .flatMap { twins ->
                    twins.filter { p ->
                        twins.any { it.isRaw != p.isRaw && abs(it.takenAt - p.takenAt) <= 2_000 }
                    }
                }.mapTo(HashSet()) { it.id }
        return library.filter { !it.isStacked && !it.isPanorama && it.id !in rawTwins }
    }

    private fun linkNeighbours(
        photos: List<Photo>,
        links: UnionFind,
    ) {
        for (i in photos.indices) {
            for (j in i + 1..minOf(i + LOOK_AHEAD, photos.lastIndex)) {
                val gap = photos[j].takenAt - photos[i].takenAt
                if (gap > SCENE_GAP) break
                val limit = if (gap <= BURST_GAP) BURST_HASH else SCENE_HASH
                // Two shapes are never one scene: no need to download them to know.
                if (Grouping.sameShape(photos[i], photos[j]) && hashDistance(photos[i], photos[j]) <= limit) {
                    links.union(i, j)
                }
            }
        }
    }

    /** The same picture received twice (messaging, export): any date. */
    private fun linkCopies(
        photos: List<Photo>,
        links: UnionFind,
        mayBeOne: (Photo, Photo) -> Boolean,
    ) {
        linkSame(photos, links) { it.checksum }
        // In boxes of brightness and tint: two copies are in the same one or side by side. Comparing all the photos
        // of about the same brightness took ten seconds for 55 000 photos.
        val boxes = HashMap<Box, MutableList<Int>>()
        for (i in photos.indices) {
            val hash = photos[i].thumbHash ?: continue
            val box = Box(hash)
            box.around { near ->
                boxes[near]?.forEach { j ->
                    if (photos[j].thumbHash!!.isWithin(COPY_HASH, hash) && mayBeOne(photos[j], photos[i])) {
                        links.union(j, i)
                    }
                }
            }
            boxes.getOrPut(box) { ArrayList() } += i
        }
    }

    /** The same moment, or saved again: a blue sky looks like that of another year without being its copy. */
    private fun mayBeOne(
        a: Photo,
        b: Photo,
    ) = Grouping.isSavedAgain(a, b) ||
        (abs(a.takenAt - b.takenAt) <= Grouping.SCENE_GAP && Grouping.sameShape(a, b))

    private data class Box(
        val brightness: Int,
        val tint: Int,
        val warmth: Int,
    ) {
        constructor(hash: ThumbHash) : this(
            (hash.brightness * BRIGHTNESS_STEPS).roundToInt(),
            floor(hash.tint / COPY_HASH).toInt(),
            floor(hash.warmth / COPY_HASH).toInt(),
        )

        inline fun around(action: (Box) -> Unit) {
            for (b in -1..1) for (t in -1..1) for (w in -1..1) action(Box(brightness + b, tint + t, warmth + w))
        }
    }

    private fun linkSame(
        photos: List<Photo>,
        links: UnionFind,
        key: (Photo) -> String?,
    ) {
        val first = HashMap<String, Int>()
        for (i in photos.indices) key(photos[i])?.let { links.union(first.getOrPut(it) { i }, i) }
    }

    /** Without a thumbhash the date alone selects: 0 means "go and look". */
    private fun hashDistance(
        a: Photo,
        b: Photo,
    ): Double {
        val ha = a.thumbHash ?: return 0.0
        val hb = b.thumbHash ?: return 0.0
        return ha.distance(hb)
    }
}

internal class UnionFind(
    size: Int,
) {
    private val parent = IntArray(size) { it }

    fun find(i: Int): Int {
        var root = i
        while (parent[root] != root) {
            parent[root] = parent[parent[root]]
            root = parent[root]
        }
        return root
    }

    fun union(
        a: Int,
        b: Int,
    ) {
        parent[find(b)] = find(a)
    }
}

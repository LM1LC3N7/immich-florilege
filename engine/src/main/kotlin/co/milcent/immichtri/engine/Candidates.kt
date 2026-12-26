package co.milcent.immichtri.engine

import kotlin.math.abs

/**
 * First pass, on metadata only: which photos deserve a download and a real comparison.
 * It is generous on purpose, the pixels decide in [Grouping].
 */
object Candidates {
    private const val BURST_GAP = 30_000L

    /** Beyond this, two photos are linked only as copies. */
    const val SCENE_GAP = 5 * 60_000L

    // Distances between thumbhashes. Beyond the first one, two shots seconds apart show another scene.
    private const val BURST_HASH = 1.2
    private const val SCENE_HASH = 0.6
    private const val COPY_HASH = 0.12
    private const val BRIGHTNESS_STEP = 1 / 63f

    /** Photos compared after each one, in time order: enough for a long burst. */
    private const val LOOK_AHEAD = 12

    /** Beyond this a component is cut in time: complete comparisons grow with the square. */
    private const val MAX_SIZE = 40

    fun find(library: List<Photo>): List<List<Photo>> {
        val photos = eligible(library).sortedWith(compareBy({ it.takenAt }, { it.fileName }))
        val links = UnionFind(photos.size)
        linkNeighbours(photos, links)
        linkCopies(photos, links)
        linkSame(photos, links) { it.serverGroup }
        return photos.indices
            .groupBy(links::find)
            .values
            .filter { it.size > 1 }
            .flatMap { group -> group.map(photos::get).chunked(MAX_SIZE) }
            .filter { it.size > 1 }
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
                if (hashDistance(photos[i], photos[j]) <= limit) links.union(i, j)
            }
        }
    }

    /** The same picture received twice (messaging, export): any date. */
    private fun linkCopies(
        photos: List<Photo>,
        links: UnionFind,
    ) {
        linkSame(photos, links) { it.checksum }
        val byBrightness = photos.indices.filter { photos[it].thumbHash != null }.sortedBy { brightness(photos[it]) }
        for (i in byBrightness.indices) {
            val a = byBrightness[i]
            for (k in i + 1..byBrightness.lastIndex) {
                val b = byBrightness[k]
                if (brightness(photos[b]) - brightness(photos[a]) > 1.5f * BRIGHTNESS_STEP) break
                if (hashDistance(photos[a], photos[b]) <= COPY_HASH) links.union(a, b)
            }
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

    private fun brightness(photo: Photo) = photo.thumbHash?.brightness ?: 0f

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

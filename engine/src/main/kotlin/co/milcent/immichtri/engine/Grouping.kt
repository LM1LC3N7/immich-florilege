package co.milcent.immichtri.engine

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.sqrt

/** A photo with everything measured on its pixels. */
class Shot(
    val photo: Photo,
    val fingerprint: Fingerprint,
    val quality: Quality,
    val faces: List<FaceBox> = emptyList(),
    /** Same order as [faces]; null when the model could not read that face. */
    val readings: List<FaceReading?> = emptyList(),
    val text: String = "",
    val composition: Composition = Composition(),
) {
    /**
     * With the eyes and the smiles. They only serve to choose inside a scene, and reading them takes longer
     * than all the rest: do it once the scenes are known. The faces that do not count are left out.
     */
    fun read(
        image: Raster,
        reader: FaceReader,
    ): Shot {
        val main = mainFaces()
        val read = faces.mapIndexed { index, face -> if (index in main) reader.read(image, face) else null }
        return Shot(photo, fingerprint, quality, faces, read, text, composition)
    }
}

/** Why two look-alikes do not tell the same thing, so that both stay. */
enum class Difference { CONTENT, MOMENT, SHAPE, PEOPLE, FRAMING, PLACE, TEXT }

/**
 * Splits candidates into scenes: inside a scene one photo can stand for all the others.
 *
 * Complete linkage: a photo joins a scene only if it matches every photo of it. This avoids the
 * chains where each shot looks like the next one but the first and the last have nothing in common.
 */
object Grouping {
    private const val BURST_GAP = 10_000L
    private const val SCENE_GAP = 10 * 60_000L
    private const val SAME_FRAME = 0.97
    private const val COPY = 0.985

    /** Measured on drawings laid on one table: at most 0.5 for two drawings, at least 0.6 for one shot twice. */
    private const val SAME_DETAILS = 0.55
    private const val COPY_DETAILS = 0.8
    private const val SMALL = 2_000_000L

    /** From this ratio on, one is a reduced version, or at least a much poorer file. */
    const val UNLIKE_SIZES = 4

    /**
     * Copies count as one picture, seen through its largest file: a small version received later has its own
     * date, which would otherwise cut the scene of its original in two.
     */
    fun scenes(shots: List<Shot>): List<List<Shot>> {
        val pictures = pictures(shots).associateBy { copies -> copies.maxBy { it.photo.pixels } }
        return link(pictures.keys.toList()).map { scene ->
            scene.flatMap(pictures::getValue).sortedBy { it.photo.takenAt }
        }
    }

    /** The shots, with the copies of one picture together. */
    fun pictures(shots: List<Shot>): List<List<Shot>> {
        val pictures = mutableListOf<MutableList<Shot>>()
        for (shot in shots) {
            val same = pictures.firstOrNull { picture -> picture.all { isCopy(it, shot) } }
            if (same != null) same += shot else pictures += mutableListOf(shot)
        }
        return pictures
    }

    private fun link(shots: List<Shot>): List<List<Shot>> {
        val n = shots.size
        val score = Array(n) { DoubleArray(n) { Double.NEGATIVE_INFINITY } }
        for (i in 0 until n) {
            for (j in i + 1 until n) {
                val similarity = shots[i].fingerprint.similarity(shots[j].fingerprint)
                if (difference(shots[i], shots[j], similarity) == null) {
                    score[i][j] = similarity
                    score[j][i] = similarity
                }
            }
        }
        val scenes = MutableList(n) { mutableListOf(it) }
        while (true) {
            var best = Double.NEGATIVE_INFINITY
            var pair: Pair<Int, Int>? = null
            for (a in scenes.indices) {
                for (b in a + 1 until scenes.size) {
                    val worst = scenes[a].minOf { i -> scenes[b].minOf { j -> score[i][j] } }
                    if (worst > best) {
                        best = worst
                        pair = a to b
                    }
                }
            }
            val (a, b) = pair ?: break
            scenes[a] += scenes.removeAt(b)
        }
        return scenes.map { scene -> scene.map(shots::get) }
    }

    /** Null when both tell the same thing. In doubt it answers a difference: keeping is the safe side. */
    fun difference(
        a: Shot,
        b: Shot,
        similarity: Double = a.fingerprint.similarity(b.fingerprint),
    ): Difference? {
        if (isCopy(a, b, similarity)) return null
        if (otherScreen(a, b)) return Difference.CONTENT
        val gap = abs(a.photo.takenAt - b.photo.takenAt)
        if (gap > SCENE_GAP) return Difference.MOMENT
        if (!sameShape(a.photo, b.photo)) return Difference.SHAPE
        if (similarity < if (gap <= BURST_GAP) 0.72 else 0.85) return Difference.CONTENT
        if (farApart(a.photo, b.photo)) return Difference.PLACE
        if (otherText(a.text, b.text)) return Difference.TEXT
        // On a tripod a missing face is a detection miss, not somebody who left.
        if (similarity < SAME_FRAME && otherPeople(a, b)) return Difference.PEOPLE
        if (otherFraming(a, b)) return Difference.FRAMING
        // People move, a drawing or a page does not.
        if (a.faces.isEmpty() && b.faces.isEmpty() && !sameDetails(a, b, SAME_DETAILS)) return Difference.CONTENT
        return null
    }

    /**
     * The same picture saved twice, not two frames of a burst: burst frames come from the camera with
     * the same size and their own names, copies lost their size or their camera data on the way.
     */
    fun isCopy(
        a: Shot,
        b: Shot,
        similarity: Double = a.fingerprint.similarity(b.fingerprint),
    ): Boolean {
        val pa = a.photo
        val pb = b.photo
        if (pa.checksum != null && pa.checksum == pb.checksum) return true
        if (similarity < COPY || !sameShape(pa, pb) || otherScreen(a, b)) return false
        val resized = pa.pixels != pb.pixels
        val stripped = pa.camera == null || pb.camera == null
        val sameInstant = abs(pa.takenAt - pb.takenAt) < 1_000
        val saved =
            (resized && (stripped || sameInstant)) || (stripped && pa.camera != pb.camera) ||
                (sameInstant && pa.stem == pb.stem) || isReduced(pa, pb)
        return saved && sameDetails(a, b, COPY_DETAILS)
    }

    /** Made for a message or a web page: no camera takes so small a picture next to a large one. */
    private fun isReduced(
        a: Photo,
        b: Photo,
    ): Boolean {
        val small = minOf(a.pixels, b.pixels)
        return small in 1 until SMALL && maxOf(a.pixels, b.pixels) >= UNLIKE_SIZES * small
    }

    private fun otherScreen(
        a: Shot,
        b: Shot,
    ) = (a.photo.isScreenshot || b.photo.isScreenshot) && !a.fingerprint.isSameScreen(b.fingerprint)

    private fun sameDetails(
        a: Shot,
        b: Shot,
        share: Double,
    ): Boolean = (a.fingerprint.commonDetails(b.fingerprint) ?: 1.0) >= share

    /** An exposure bracket: frames made to be merged, none of them is a duplicate. */
    fun isBracket(scene: List<Shot>): Boolean {
        val values = scene.map { exposureValue(it.photo) ?: return false }
        val span = scene.maxOf { it.photo.takenAt } - scene.minOf { it.photo.takenAt }
        return scene.size >= 3 && span <= 5_000 && values.max() - values.min() >= 1.3
    }

    private fun exposureValue(p: Photo): Double? {
        val f = p.fNumber?.takeIf { it > 0 } ?: return null
        val t = p.exposureSeconds?.takeIf { it > 0 } ?: return null
        val iso = p.iso?.takeIf { it > 0 } ?: return null
        return ln(f * f / t * 100 / iso) / ln(2.0)
    }

    private fun sameShape(
        a: Photo,
        b: Photo,
    ): Boolean {
        if (a.width <= 0 || a.height <= 0 || b.width <= 0 || b.height <= 0) return true
        val ratio = (a.width.toDouble() / a.height) / (b.width.toDouble() / b.height)
        return ratio in 0.97..1.03
    }

    private fun farApart(
        a: Photo,
        b: Photo,
    ): Boolean {
        val lat = (a.latitude ?: return false) - (b.latitude ?: return false)
        val lon = (a.longitude ?: return false) - (b.longitude ?: return false)
        return hypot(lat, lon * cos(Math.toRadians(a.latitude))) * 111_000 > 150
    }

    /** Two pages, two signs: short texts are too noisy to say anything. */
    private fun otherText(
        a: String,
        b: String,
    ): Boolean {
        val wa = words(a)
        val wb = words(b)
        if (wa.size < 5 && wb.size < 5) return false
        return wa.intersect(wb).size < 0.5 * wa.union(wb).size
    }

    private fun words(text: String): Set<String> =
        text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filterTo(HashSet()) { it.length > 2 }

    /** Only faces large enough to matter; passers-by in the back change all the time. */
    private fun otherPeople(
        a: Shot,
        b: Shot,
    ): Boolean = mainPeople(a) != mainPeople(b)

    private fun mainPeople(shot: Shot): Set<String> =
        shot.mainFaces().mapNotNullTo(HashSet()) { shot.faces[it].personId }

    private fun otherFraming(
        a: Shot,
        b: Shot,
    ): Boolean {
        val fa = a.photo.focalLength
        val fb = b.photo.focalLength
        if (fa != null && fb != null && fa > 0 && fb > 0 && ratio(fa, fb) > 1.5) return true
        val ha = faceSize(a) ?: return false
        val hb = faceSize(b) ?: return false
        return ratio(ha, hb) > 1.5
    }

    private fun faceSize(shot: Shot): Double? = shot.faces.maxOfOrNull { sqrt(it.width * it.height) }

    private fun ratio(
        a: Double,
        b: Double,
    ) = maxOf(a, b) / minOf(a, b).coerceAtLeast(1e-6)
}

/** Indices of the faces the photo is about. */
internal fun Shot.mainFaces(): List<Int> {
    val largest = faces.maxOfOrNull { it.height } ?: return emptyList()
    return faces.indices.filter { faces[it].height >= 0.4 * largest && faces[it].height >= 0.04 }
}

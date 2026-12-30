package co.milcent.florilege.engine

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
    /** Looks like a page of a document, whether its words were read or not. */
    val isPaper: Boolean = false,
) {
    /** The same shot, with more known of its photo. */
    fun of(photo: Photo) = Shot(photo, fingerprint, quality, faces, readings, text, composition, isPaper)

    internal fun with(faces: List<FaceBox>) =
        Shot(photo, fingerprint, quality, faces, text = text, composition = composition, isPaper = isPaper)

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
        return Shot(photo, fingerprint, quality, faces, read, text, composition, isPaper)
    }
}

/** Why two look-alikes do not tell the same thing, so that both stay. */
enum class Difference { CONTENT, MOMENT, SHAPE, PEOPLE, FRAMING, PLACE, TEXT }

/**
 * Splits candidates into scenes: inside a scene one photo can stand for all the others.
 *
 * Average linkage: a photo joins a scene if it is close enough to its photos on the whole, and tells nothing
 * else than any of them. One weak pair does not cut a scene in two, and there are no chains where each shot
 * looks like the next one but the first and the last have nothing in common.
 */
object Grouping {
    private const val BURST_GAP = 10_000L
    internal const val SCENE_GAP = 10 * 60_000L
    private const val SAME_MOMENT = 2 * 60_000L
    private const val SAME_FRAME = 0.97

    /** One person less in so similar a picture: a head that turned, which the server did not see. */
    private const val MISSED_FACE = 0.93

    /** The same people, recognized by the server, count as much as the picture. */
    private const val SAME_PEOPLE = 0.1

    /** How far below the limit one pair may be, inside a scene that holds together. */
    private const val SLACK = 0.15
    private const val COPY = 0.985

    /** Different words from which a photo is one of a document: more than on a sign or a shop. */
    private const val PAGE_WORDS = 30

    /** Reading a smaller copy again gives nearly all the words. */
    private const val COPY_WORDS = 0.9

    /** Measured on drawings laid on one table: at most 0.5 for two drawings, at least 0.6 for one shot twice. */
    private const val SAME_DETAILS = 0.55
    private const val COPY_DETAILS = 0.8

    /**
     * Measured on 7 photos: at least 0.984 with all the details at the poorest quality that is of any use, and 0.955 with 0.8
     * of the details far below it. Two shots of one scene: 0.87 at most.
     */
    private const val POOR_COPY = 0.96
    private const val POOR_DETAILS = 0.9
    private const val RETOUCHED = 0.8
    private const val RETOUCHED_DETAILS = 0.97
    private const val SMALL = 2_000_000L

    /** What a camera writes in a name: another shot has another one, whatever became of the date. Not "image" nor "photo 1". */
    private val NUMBER = Regex("\\d{3}")

    /** From this ratio on, one is a reduced version, or at least a much poorer file. */
    const val UNLIKE_SIZES = 4

    /** The files of two shots of one scene weigh about the same. From this ratio on, one was compressed again. */
    internal const val LIGHTER = 3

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

    /**
     * The server looks for faces in each file on its own: in two versions of one picture, it may see one more, or put it against
     * the edge. The same picture gets the same faces, or its two versions would get two marks. To do before they are read.
     */
    fun withSameFaces(scene: List<Shot>): List<Shot> {
        val views = mutableListOf<MutableList<Shot>>()
        for (shot in scene) {
            val same = views.firstOrNull { view -> view.all { isSameView(it, shot) } }
            if (same != null) same += shot else views += mutableListOf(shot)
        }
        val faces = HashMap<String, List<FaceBox>>()
        for (view in views.filter { it.size > 1 }) {
            val all = mutableListOf<FaceBox>()
            for (face in view.sortedByDescending { it.photo.pixels }.flatMap { it.faces }) {
                val known = all.indexOfFirst { it.isOver(face) }
                when {
                    known < 0 -> all += face
                    all[known].personId == null -> all[known] = all[known].copy(personId = face.personId)
                }
            }
            view.forEach { faces[it.photo.id] = all }
        }
        return scene.map { shot -> faces[shot.photo.id]?.let(shot::with) ?: shot }
    }

    private fun isSameView(
        a: Shot,
        b: Shot,
    ): Boolean {
        val similarity = a.fingerprint.similarity(b.fingerprint)
        return sameShape(a.photo, b.photo) && (looksSame(a, b, similarity) || isRetouched(a, b, similarity))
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
                score[i][j] = closeness(shots[i], shots[j])
                score[j][i] = score[i][j]
            }
        }
        val scenes = MutableList(n) { mutableListOf(it) }
        while (true) {
            var best = 0.0
            var pair: Pair<Int, Int>? = null
            for (a in scenes.indices) {
                for (b in a + 1 until scenes.size) {
                    // Never when one pair tells something else: its score is infinitely low.
                    val mean = scenes[a].sumOf { i -> scenes[b].sumOf { j -> score[i][j] } }
                    val all = mean / (scenes[a].size * scenes[b].size)
                    if (all >= best) {
                        best = all
                        pair = a to b
                    }
                }
            }
            val (a, b) = pair ?: break
            scenes[a] += scenes.removeAt(b)
        }
        return scenes.map { scene -> scene.map(shots::get) }
    }

    /** What separates the photos taken less than two minutes one after the other: tells which rule is too strict. */
    fun apart(shots: List<Shot>): Map<Difference, Int> =
        shots
            .sortedBy { it.photo.takenAt }
            .zipWithNext()
            .filter { (a, b) -> b.photo.takenAt - a.photo.takenAt <= SAME_MOMENT }
            .mapNotNull { (a, b) -> difference(a, b) }
            .groupingBy { it }
            .eachCount()

    /** Above 0 when both tell the same thing, a little below in doubt. */
    private fun closeness(
        a: Shot,
        b: Shot,
    ): Double {
        val similarity = a.fingerprint.similarity(b.fingerprint)
        if (difference(a, b, similarity, SLACK) != null) return Double.NEGATIVE_INFINITY
        return if (isCopy(a, b, similarity)) 1.0 else similarity - limit(a, b)
    }

    /**
     * The resemblance needed. Measured on photos taken again by hand (moved, leaning, closer, people moving):
     * most are above 0.6, when two unrelated pictures stay below 0.25. The more time, the less proof.
     */
    private fun limit(
        a: Shot,
        b: Shot,
    ): Double {
        val gap = abs(a.photo.takenAt - b.photo.takenAt)
        val people = mainPeople(a)
        return when {
            gap <= BURST_GAP -> 0.6
            gap <= SAME_MOMENT -> 0.65
            else -> 0.75
        } - if (people.isNotEmpty() && people == mainPeople(b)) SAME_PEOPLE else 0.0
    }

    /** Null when both tell the same thing. In doubt it answers a difference: keeping is the safe side. */
    fun difference(
        a: Shot,
        b: Shot,
        similarity: Double = a.fingerprint.similarity(b.fingerprint),
        slack: Double = 0.0,
    ): Difference? {
        if (isCopy(a, b, similarity)) return null
        if (otherScreen(a, b)) return Difference.CONTENT
        // The pages of a letter or of a form look alike, down to most of their words: each one is to be kept.
        if (isPage(a) || isPage(b)) return Difference.TEXT
        if (isRetouched(a, b, similarity)) return null
        val gap = abs(a.photo.takenAt - b.photo.takenAt)
        if (gap > SCENE_GAP) return Difference.MOMENT
        if (!sameShape(a.photo, b.photo)) return Difference.SHAPE
        if (similarity < limit(a, b) - slack) return Difference.CONTENT
        if (farApart(a.photo, b.photo)) return Difference.PLACE
        if (otherText(a.text, b.text)) return Difference.TEXT
        // On a tripod a missing face is a detection miss, not somebody who left.
        if (otherPeople(a, b, similarity)) return Difference.PEOPLE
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
        return isSavedAgain(pa, pb) && looksSame(a, b, similarity)
    }

    /**
     * The same, where one file is much poorer: compressed that much, a picture loses a little of its likeness. A closer look
     * than [isCopy] at what the person is about to see anyway.
     */
    fun isPoorCopy(
        a: Shot,
        b: Shot,
    ) = (isReduced(a.photo, b.photo) || isLighter(a.photo, b.photo)) && sameShape(a.photo, b.photo) &&
        looksSame(a, b, least = POOR_COPY, details = POOR_DETAILS)

    /** From the thumbnails alone: no need to look closer. */
    fun isOther(
        a: Fingerprint,
        b: Fingerprint,
    ) = a.similarity(b) < POOR_COPY - 0.02

    /** Hardly any difference to be seen, wherever the two files come from: maybe one picture, maybe two frames of a burst. */
    internal fun looksSame(
        a: Shot,
        b: Shot,
        similarity: Double = a.fingerprint.similarity(b.fingerprint),
        least: Double = COPY,
        details: Double = COPY_DETAILS,
    ): Boolean {
        if (similarity < least || otherScreen(a, b)) return false
        if ((isPage(a) || isPage(b)) && commonWords(a.text, b.text) < COPY_WORDS) return false
        return sameDetails(a, b, details)
    }

    /**
     * The same picture with other colors, whatever its new date: every detail is at its place, which no second shot does.
     * Only when the server takes them for one too. Measured on 6 pictures: 0.86 and all the details at least when the
     * colors were changed, 0.92 of the details at most when the photo was taken again.
     */
    private fun isRetouched(
        a: Shot,
        b: Shot,
        similarity: Double,
    ) = a.photo.serverGroup != null && a.photo.serverGroup == b.photo.serverGroup &&
        sameShape(a.photo, b.photo) && similarity >= RETOUCHED &&
        (a.fingerprint.commonDetails(b.fingerprint) ?: 0.0) >= RETOUCHED_DETAILS

    /** What a copy leaves in the size, the camera, the date or the name: known before any download. */
    fun isSavedAgain(
        pa: Photo,
        pb: Photo,
    ): Boolean {
        if (!sameShape(pa, pb)) return false
        val resized = pa.pixels != pb.pixels
        val stripped = pa.camera == null || pb.camera == null
        val sameInstant = abs(pa.takenAt - pb.takenAt) < 1_000
        return (resized && (stripped || sameInstant)) || (stripped && pa.camera != pb.camera) ||
            (pa.stem == pb.stem && (sameInstant || (!resized && NUMBER.containsMatchIn(pa.stem)))) ||
            isReduced(pa, pb) || isLighter(pa, pb)
    }

    private fun isLighter(
        a: Photo,
        b: Photo,
    ): Boolean {
        val light = minOf(a.fileSize, b.fileSize)
        return light > 0 && maxOf(a.fileSize, b.fileSize) >= LIGHTER * light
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

    internal fun sameShape(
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
        if (words(a).size < 5 && words(b).size < 5) return false
        return commonWords(a, b) < 0.5
    }

    /** 0..1, of all the words read on one or the other. */
    private fun commonWords(
        a: String,
        b: String,
    ): Double {
        val wa = words(a)
        val wb = words(b)
        return wa.intersect(wb).size.toDouble() / wa.union(wb).size.coerceAtLeast(1)
    }

    /** A document: a lot to read, or the look of it, and nobody on it. A screen has its own rule. */
    private fun isPage(shot: Shot) =
        shot.faces.isEmpty() && !shot.photo.isScreenshot &&
            (shot.isPaper || words(shot.text).size >= PAGE_WORDS)

    private fun words(text: String): Set<String> =
        text.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filterTo(HashSet()) { it.length > 2 }

    /** Only faces large enough to matter; passers-by in the back change all the time. */
    private fun otherPeople(
        a: Shot,
        b: Shot,
        similarity: Double,
    ): Boolean {
        if (similarity >= SAME_FRAME) return false
        val left = missing(a, b)
        val came = missing(b, a)
        // Somebody instead of somebody else is never a mistake of the server.
        return if (left > 0 && came > 0) true else left + came > 0 && similarity < MISSED_FACE
    }

    /** People of [a] who are not in [b], where a face without a name may be theirs. */
    private fun missing(
        a: Shot,
        b: Shot,
    ): Int {
        val people = mainPeople(a)
        val unnamed = b.faces.count { it.personId == null }
        val gone = people.count { person -> b.faces.none { it.personId == person } } - unnamed
        // Around a table, there is always a head turned away.
        return (gone - people.size / 4).coerceAtLeast(0)
    }

    private fun mainPeople(shot: Shot): Set<String> =
        shot.mainFaces().mapNotNullTo(HashSet()) { shot.faces[it].personId }

    private fun otherFraming(
        a: Shot,
        b: Shot,
    ): Boolean {
        val fa = a.photo.focalLength
        val fb = b.photo.focalLength
        if (fa != null && fb != null && fa > 0 && fb > 0 && ratio(fa, fb) > 1.5) return true
        if (a.faces.isEmpty() || b.faces.isEmpty()) return false
        // The same person in both when there is one: the largest face may be of whoever leaned forward.
        val common =
            a.mainFaces().mapNotNull { index ->
                val face = a.faces[index]
                val other = b.faces.firstOrNull { it.personId != null && it.personId == face.personId }
                other?.let { ratio(size(face), size(it)) }
            }
        return (common.minOrNull() ?: ratio(a.faces.maxOf(::size), b.faces.maxOf(::size))) > 1.5
    }

    private fun size(face: FaceBox) = sqrt(face.width * face.height)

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

package co.milcent.florilege.engine

import kotlin.math.abs

enum class Confidence {
    /** Copies of one picture. */
    SURE,

    /** One shot is clearly better, and the engine can say why. */
    LIKELY,

    /** Nothing stands out: one is chosen all the same, see [Advice.chosen]. */
    UNSURE,
}

/** Shown to the person, so each one is a plain fact about the kept photo. */
enum class Reason {
    EYES_OPEN,
    SHARPER,
    SMILE,
    LIGHT,
    FRAMING,
    SUBJECT,
    PLACEMENT,
    LEVEL,
    BALANCE,
    LARGER,
    ORIGINAL,
    PROTECTED,
}

enum class Criterion {
    EYES,
    SHARPNESS,
    SMILE,
    FRONTAL,
    EXPOSURE,
    FRAMING,
    PLACEMENT,
    LEVEL,
    BALANCE,
    SIZE,
}

/** What happens to one photo, and why. */
enum class Verdict {
    BEST,
    ORIGINAL,
    REMOVED,
    REMOVED_COPY,

    /** Not as good, but too close to the best one to decide. */
    KEPT_CLOSE,

    /** A lower score that no plain reason explains. */
    KEPT_NO_REASON,
    KEPT_PROTECTED,

    /** In an album where the best one is not. */
    KEPT_ALBUM,

    /** Hardly less good, and it shows somebody the library has few photos of. */
    KEPT_RARE,
    KEPT_SERIES,
}

/** Everything needed to understand, and to dispute, the choice made for one photo. */
data class Detail(
    val verdict: Verdict,
    /** 0..1 for each criterion; empty for copies and series, which are not scored. */
    val values: Map<Criterion, Double> = emptyMap(),
    /** The most that each criterion brings, out of 1 in total. */
    val weights: Map<Criterion, Double> = emptyMap(),
) {
    val score: Double get() = values.entries.sumOf { (criterion, value) -> points(criterion, value) }

    private fun points(
        criterion: Criterion,
        value: Double,
    ) = value * (weights[criterion] ?: 0.0)
}

/** A proposal for one scene. Nothing is ever applied by the engine. */
data class Advice(
    val photos: List<Photo>,
    val best: Photo,
    val remove: Set<String>,
    val confidence: Confidence,
    val reasons: List<Reason>,
    /** By photo identifier. */
    val details: Map<String, Detail>,
    /** One picture in several versions, whatever their dates: those that stay may have been sorted before. */
    val isCopies: Boolean = false,
) {
    val keep: Set<String> get() = photos.mapTo(LinkedHashSet()) { it.id } - remove

    /**
     * What is kept when the person only says OK: the best photo, even when others are very close. The
     * photos they marked and the exposure series stay too, they are not for the engine to thin out.
     */
    val chosen: Set<String> get() = keep.filterTo(LinkedHashSet()) { details.getValue(it).verdict !in CLOSE }

    /** The choice was a narrow one: [chosen] leaves out photos that [remove] does not. */
    val isNarrow: Boolean get() = chosen.size < keep.size

    /**
     * The same people, but another look: turned elsewhere, or serious and then laughing. The engine cannot tell whether
     * both matter to the person, only that this scene deserves a second glance.
     */
    val isVaried: Boolean get() = spread(Criterion.FRONTAL) >= OTHER_WAY || spread(Criterion.SMILE) >= OTHER_MOOD

    /** More are kept for somebody seldom seen. */
    val isRare: Boolean get() = details.values.any { it.verdict == Verdict.KEPT_RARE }

    private fun spread(criterion: Criterion): Double {
        val values = details.values.mapNotNull { it.values[criterion] }
        return if (values.isEmpty()) 0.0 else values.max() - values.min()
    }

    private companion object {
        val CLOSE = setOf(Verdict.KEPT_CLOSE, Verdict.KEPT_NO_REASON)
        const val OTHER_WAY = 0.2
        const val OTHER_MOOD = 0.5
    }
}

/** Starting values, to be corrected with the answers collected by the simulation. */
data class Weights(
    val eyes: Double = 0.31,
    val sharpness: Double = 0.24,
    val smile: Double = 0.09,
    val frontal: Double = 0.04,
    val exposure: Double = 0.1,
    /** Composition: it decides between two sharp photos, and never outweighs closed eyes or a blur. */
    val framing: Double = 0.06,
    val placement: Double = 0.05,
    val level: Double = 0.04,
    val balance: Double = 0.05,
    val size: Double = 0.02,
    /** Instead of [size] when a photo is much smaller than another: a print would show it. */
    val unlikeSize: Double = 0.15,
    /** Smallest score gap that allows a removal. */
    val margin: Double = 0.08,
)

class Ranking(
    private val weights: Weights = Weights(),
) {
    private class Measures(
        val shot: Shot,
        val eyes: Double?,
        val smile: Double?,
        val frontal: Double?,
        val sharpness: Double,
        /** Of the whole picture, whoever is on it. */
        val overall: Double,
        val exposure: Double,
        val framed: Boolean,
        val placement: Double,
    )

    fun advise(scene: List<Shot>): Advice {
        require(scene.size > 1) { "A scene to sort has at least two photos" }
        return when {
            Grouping.isBracket(scene) -> keepAll(scene)
            else -> adviseCopiesThenShots(scene)
        }
    }

    /** Copies first, so that a received copy of a burst frame does not blur the comparison of the shots. */
    private fun adviseCopiesThenShots(scene: List<Shot>): Advice {
        val pictures = Grouping.pictures(scene)
        val copies = pictures.filter { it.size > 1 }.map { copy -> adviseCopies(copy.map { it.photo }) }
        if (pictures.size == 1) return copies.single()
        val extra = copies.flatMapTo(LinkedHashSet()) { it.remove }
        val advice = adviseScene(scene.filter { it.photo.id !in extra })
        return advice.copy(
            photos = scene.map { it.photo },
            remove = advice.remove + extra,
            details = copies.fold(emptyMap<String, Detail>()) { all, copy -> all + copy.details } + advice.details,
            confidence = if (advice.remove.isEmpty() && extra.isNotEmpty()) Confidence.SURE else advice.confidence,
        )
    }

    private fun keepAll(scene: List<Shot>) =
        Advice(scene.map { it.photo }, scene[0].photo, emptySet(), Confidence.UNSURE, emptyList(), series(scene))

    private fun series(scene: List<Shot>) = scene.associate { it.photo.id to Detail(Verdict.KEPT_SERIES) }

    private fun adviseScene(scene: List<Shot>): Advice {
        val uneven = isUneven(scene)
        val measures = scene.map { measure(it, uneven) }
        // Face measures only when every shot has them, otherwise unlike things would be compared.
        val people = measures.all { it.eyes != null }
        val values = values(measures, people)
        val limits = limits(values[0].keys, uneven)
        val scores = values.map { Detail(Verdict.BEST, it, limits).score }
        val top = scores.indices.maxBy { scores[it] }
        val chosen = chosenForAlbums(measures.map { it.shot }, scores, top)
        val verdicts =
            measures.mapIndexedTo(ArrayList()) { i, m ->
                when {
                    i == top -> Verdict.BEST
                    i in chosen -> Verdict.KEPT_ALBUM
                    m.shot.photo.isProtected -> Verdict.KEPT_PROTECTED
                    scores[top] - scores[i] < weights.margin -> Verdict.KEPT_CLOSE
                    advantages(measures[top], listOf(m)).isEmpty() -> Verdict.KEPT_NO_REASON
                    else -> Verdict.REMOVED
                }
            }
        val rare = chosenForRare(measures.map { it.shot.photo }, scores, verdicts)
        rare.forEach { verdicts[it] = Verdict.KEPT_RARE }
        val beaten = measures.filterIndexed { i, _ -> verdicts[i] == Verdict.REMOVED }
        return Advice(
            photos = scene.map { it.photo },
            best = measures[top].shot.photo,
            remove = beaten.mapTo(LinkedHashSet()) { it.shot.photo.id },
            confidence = if (beaten.isEmpty()) Confidence.UNSURE else Confidence.LIKELY,
            reasons =
                if (beaten.isEmpty()) {
                    emptyList()
                } else {
                    advantages(measures[top], beaten) +
                        composed(values[top], values.filterIndexed { i, _ -> verdicts[i] == Verdict.REMOVED }, people)
                },
            details =
                measures.indices.associate {
                    measures[it].shot.photo.id to Detail(verdicts[it], values[it], limits)
                },
        )
    }

    /**
     * For each album without the best photo, the best one of those that somebody put there. Not when it looks the same as
     * one already kept, and is not better: that one takes its place in the album (see Trash.inherit).
     */
    private fun chosenForAlbums(
        shots: List<Shot>,
        scores: List<Double>,
        top: Int,
    ): Set<Int> {
        val served = shots[top].photo.albums.toHashSet()
        val kept = linkedSetOf(top)
        for (i in shots.indices.sortedByDescending { scores[it] }) {
            val same =
                kept.any {
                    abs(scores[it] - scores[i]) < weights.margin &&
                        Grouping.looksSame(shots[it], shots[i])
                }
            if (!same && served.addAll(shots[i].photo.albums)) kept += i
        }
        return kept - top
    }

    /** Closed eyes or a blur stay out, whoever it is: only what is hardly less good than the best one. */
    private fun chosenForRare(
        photos: List<Photo>,
        scores: List<Double>,
        verdicts: List<Verdict>,
    ): List<Int> {
        val close = setOf(Verdict.KEPT_CLOSE, Verdict.KEPT_NO_REASON)
        return photos.indices
            .filter { photos[it].isRare && verdicts[it] in close }
            .sortedByDescending { scores[it] }
            .take(MORE_FOR_RARE)
    }

    private fun isUneven(scene: List<Shot>): Boolean {
        val pixels = scene.map { it.photo.pixels }
        return pixels.min() > 0 && pixels.max() >= Grouping.UNLIKE_SIZES * pixels.min()
    }

    private fun measure(
        shot: Shot,
        uneven: Boolean,
    ): Measures {
        val main = shot.mainFaces()
        val overall = if (uneven) shot.quality.coarseSharpness else shot.quality.sharpness
        val read = main.mapNotNull { shot.readings.getOrNull(it) }
        return Measures(
            shot = shot,
            // The worst eyes count: one person blinking spoils a group photo.
            eyes = read.minOfOrNull { it.eyesOpen },
            smile = read.map { it.smile }.averageOrNull(),
            frontal = read.map { it.frontal }.averageOrNull(),
            // With people, their faces must be sharp, whatever the background does.
            sharpness = read.map { it.sharpness }.averageOrNull() ?: overall,
            overall = overall,
            exposure = shot.quality.exposure,
            framed = main.none { shot.faces[it].isCut },
            placement =
                if (main.isEmpty()) {
                    1.0
                } else {
                    placement(
                        main.map { shot.faces[it] },
                        read.map { it.turn }.averageOrNull() ?: 0.0,
                    )
                },
        )
    }

    /** What cannot be read on every shot is left out, and its weight goes to the sharpness. */
    private fun limits(
        readable: Set<Criterion>,
        uneven: Boolean,
    ): Map<Criterion, Double> {
        val w = weights
        val size = if (uneven) w.unlikeSize else w.size
        val all =
            mapOf(
                Criterion.EYES to w.eyes,
                Criterion.SMILE to w.smile,
                Criterion.FRONTAL to w.frontal,
                Criterion.EXPOSURE to w.exposure,
                Criterion.FRAMING to w.framing,
                Criterion.PLACEMENT to w.placement,
                Criterion.LEVEL to w.level,
                Criterion.BALANCE to w.balance,
                Criterion.SIZE to size,
            )
        val used = all.filterKeys { it in readable }
        return used + (Criterion.SHARPNESS to w.sharpness + w.size - size + all.values.sum() - used.values.sum())
    }

    /**
     * Everything is relative to the best of the scene: naturally narrow eyes, a baby asleep or a soft
     * lens lower all the shots alike and so change nothing.
     */
    private fun values(
        measures: List<Measures>,
        people: Boolean,
    ): List<Map<Criterion, Double>> {
        val eyes = measures.maxOf { it.eyes ?: 0.0 }
        val sharpness = sharpnessOf(measures, people)
        val sharpest = sharpness.max()
        val sizes =
            measures.map {
                it.shot.photo.pixels
                    .toDouble()
            }
        // Against the straightest shot: a slope or a wall seen at an angle leans in all of them.
        val tilts = onAll(measures) { it.composition.tilt?.let(::abs) }
        val straightest = tilts?.min() ?: 0.0
        val balances = measures.map { it.shot.composition.balance }
        val subjects =
            onAll(measures) { it.composition.subject }?.takeIf { all ->
                // Cut in every shot, it is more likely a piece of the background than the subject.
                all.any { it.room == 1.0 } && all.all { a -> all.all(a::isSameAs) }
            }
        return measures.mapIndexed { i, m ->
            buildMap {
                if (people) put(Criterion.EYES, share(m.eyes ?: 0.0, eyes))
                put(Criterion.SHARPNESS, sharpEnough(share(sharpness[i], sharpest)))
                if (people) {
                    put(Criterion.SMILE, m.smile ?: 0.0)
                    put(Criterion.FRONTAL, m.frontal ?: 0.0)
                    put(Criterion.FRAMING, if (m.framed) 1.0 else 0.0)
                    put(Criterion.PLACEMENT, m.placement)
                } else if (subjects != null) {
                    put(Criterion.FRAMING, subjects[i].room)
                }
                if (tilts != null) put(Criterion.LEVEL, 1 - ((tilts[i] - straightest - 1) / 5).coerceIn(0.0, 1.0))
                // The gap to the best one, twice: the measure itself moves little from one shot to the next.
                put(Criterion.BALANCE, 1 - (2 * (balances.max() - balances[i])).coerceIn(0.0, 1.0))
                put(Criterion.EXPOSURE, m.exposure)
                // Some files do not tell their size.
                if (sizes.min() > 0) put(Criterion.SIZE, share(sizes[i], sizes.max()))
            }
        }
    }

    /** Null unless every shot has it, otherwise unlike things would be compared. */
    private fun <T : Any> onAll(
        measures: List<Measures>,
        read: (Shot) -> T?,
    ): List<T>? = measures.mapNotNull { read(it.shot) }.takeIf { it.size == measures.size }

    private fun sharpnessOf(
        measures: List<Measures>,
        people: Boolean,
    ) = measures.map { if (people) it.sharpness else it.overall }

    /** What the best one has that every beaten one lacks. */
    private fun advantages(
        top: Measures,
        beaten: List<Measures>,
    ): List<Reason> {
        val people = top.eyes != null && beaten.all { it.eyes != null }
        val sharp = sharpnessOf(listOf(top), people)[0]
        return buildList {
            if (top.shot.photo.isProtected) add(Reason.PROTECTED)
            if (people && beaten.all { top.eyes - (it.eyes ?: 0.0) >= 0.25 }) add(Reason.EYES_OPEN)
            if (sharpnessOf(beaten, people).all { it <= 0.8 * sharp }) add(Reason.SHARPER)
            if (people && beaten.all { (top.smile ?: 0.0) - (it.smile ?: 0.0) >= 0.3 }) add(Reason.SMILE)
            if (beaten.all { top.exposure - it.exposure >= 0.25 }) add(Reason.LIGHT)
            if (people && top.framed && beaten.all { !it.framed }) add(Reason.FRAMING)
        }
    }

    /** Said to explain a choice, but never enough to call a photo clearly worse: see [advantages]. */
    private fun composed(
        top: Map<Criterion, Double>,
        beaten: List<Map<Criterion, Double>>,
        people: Boolean,
    ): List<Reason> {
        fun better(criterion: Criterion): Boolean {
            val value = top[criterion] ?: return false
            return beaten.all { value - it.getValue(criterion) >= 0.4 }
        }
        return buildList {
            // With people, a cut face is already among the advantages.
            if (!people && better(Criterion.FRAMING)) add(Reason.SUBJECT)
            if (better(Criterion.PLACEMENT)) add(Reason.PLACEMENT)
            if (better(Criterion.LEVEL)) add(Reason.LEVEL)
            if (better(Criterion.BALANCE)) add(Reason.BALANCE)
        }
    }

    /** Two sharp photos are both sharp: what is left of the gap only settles a tie. */
    private fun sharpEnough(share: Double) =
        if (share < SHARP) {
            share / SHARP * (1 - TIE)
        } else {
            1 - TIE * (1 - share) / (1 - SHARP)
        }

    private fun share(
        value: Double,
        best: Double,
    ) = if (best <= 0) 1.0 else (value / best).coerceIn(0.0, 1.0)

    private fun List<Double>.averageOrNull() = if (isEmpty()) null else average()

    companion object {
        private const val SHARP = 0.85
        private const val TIE = 0.03

        /** Bytes for each pixel: with less, next to a file three times as heavy, a photo is a mosaic of small squares. */
        private const val POOR = 0.05

        /** Beside the best one: a burst must still get shorter. */
        private const val MORE_FOR_RARE = 2

        /** Not the one that was compressed until it lost its details, however large it is. */
        fun bestCopy(copies: List<Photo>): Photo {
            val heaviest = copies.maxOf { it.fileSize }
            return copies.maxWith(
                compareBy(
                    {
                        it.fileSize <= 0 || it.fileSize * Grouping.LIGHTER > heaviest || it.fileSize >= POOR * it.pixels
                    },
                    { it.pixels },
                    { it.isProtected },
                    { it.camera != null },
                    { it.latitude != null },
                    { it.fileSize },
                ),
            )
        }

        /** Same picture: the largest file with its camera data is the original. */
        fun adviseCopies(photos: List<Photo>): Advice {
            val best = bestCopy(photos)
            val others = photos.filter { it.id != best.id }
            val reason =
                when {
                    best.isProtected -> Reason.PROTECTED
                    others.all { it.pixels < best.pixels } -> Reason.LARGER
                    else -> Reason.ORIGINAL
                }
            val remove = others.filter { !it.isProtected }.mapTo(LinkedHashSet()) { it.id }
            val confidence = if (remove.isEmpty()) Confidence.UNSURE else Confidence.SURE
            val details =
                photos.associate {
                    it.id to
                        Detail(
                            when (it.id) {
                                best.id -> Verdict.ORIGINAL
                                in remove -> Verdict.REMOVED_COPY
                                else -> Verdict.KEPT_PROTECTED
                            },
                        )
                }
            return Advice(photos, best, remove, confidence, listOf(reason), details)
        }
    }
}

package co.milcent.immichtri.engine

enum class Confidence {
    /** Copies of one picture. */
    SURE,

    /** One shot is clearly better, and the engine can say why. */
    LIKELY,

    /** Nothing stands out: everything stays. */
    UNSURE,
}

/** Shown to the person, so each one is a plain fact about the kept photo. */
enum class Reason { EYES_OPEN, SHARPER, SMILE, LIGHT, FRAMING, LARGER, ORIGINAL, PROTECTED }

/** A proposal for one scene. Nothing is ever applied by the engine. */
data class Advice(
    val photos: List<Photo>,
    val best: Photo,
    val remove: Set<String>,
    val confidence: Confidence,
    val reasons: List<Reason>,
    val scores: Map<String, Double>,
) {
    val keep: Set<String> get() = photos.mapTo(LinkedHashSet()) { it.id } - remove
}

/** Starting values, to be corrected with the answers collected by the simulation. */
data class Weights(
    val eyes: Double = 0.35,
    val sharpness: Double = 0.30,
    val smile: Double = 0.10,
    val frontal: Double = 0.05,
    val exposure: Double = 0.12,
    val framing: Double = 0.05,
    val size: Double = 0.03,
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
        val exposure: Double,
        val framed: Boolean,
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
        val pictures = mutableListOf<MutableList<Shot>>()
        for (shot in scene) {
            val same = pictures.firstOrNull { picture -> picture.all { Grouping.isCopy(it, shot) } }
            if (same != null) same += shot else pictures += mutableListOf(shot)
        }
        val copies = pictures.filter { it.size > 1 }.map(::adviseCopies)
        if (pictures.size == 1) return copies.single()
        val extra = copies.flatMapTo(LinkedHashSet()) { it.remove }
        val advice = adviseScene(scene.filter { it.photo.id !in extra })
        return advice.copy(
            photos = scene.map { it.photo },
            remove = advice.remove + extra,
            confidence = if (advice.remove.isEmpty() && extra.isNotEmpty()) Confidence.SURE else advice.confidence,
        )
    }

    private fun keepAll(scene: List<Shot>) =
        Advice(scene.map { it.photo }, scene[0].photo, emptySet(), Confidence.UNSURE, emptyList(), emptyMap())

    /** Same picture: the largest file with its camera data is the original. */
    private fun adviseCopies(scene: List<Shot>): Advice {
        val order =
            compareBy<Photo>({ it.isProtected }, { it.pixels }, { it.camera != null }, { it.latitude != null }, {
                it.fileSize
            })
        val photos = scene.map { it.photo }
        val best = photos.maxWith(order)
        val others = photos.filter { it.id != best.id }
        val reason =
            when {
                best.isProtected -> Reason.PROTECTED
                others.all { it.pixels < best.pixels } -> Reason.LARGER
                else -> Reason.ORIGINAL
            }
        val remove = others.filter { !it.isProtected }.mapTo(LinkedHashSet()) { it.id }
        val confidence = if (remove.isEmpty()) Confidence.UNSURE else Confidence.SURE
        return Advice(photos, best, remove, confidence, listOf(reason), emptyMap())
    }

    private fun adviseScene(scene: List<Shot>): Advice {
        val measures = scene.map(::measure)
        val scores = score(measures)
        val top = measures.maxBy { scores.getValue(it.shot.photo.id) }
        val topScore = scores.getValue(top.shot.photo.id)
        val remove =
            measures
                .filter { m ->
                    m !== top && !m.shot.photo.isProtected &&
                        topScore - scores.getValue(m.shot.photo.id) >= weights.margin &&
                        advantages(top, listOf(m)).isNotEmpty()
                }.mapTo(LinkedHashSet()) { it.shot.photo.id }
        val beaten = measures.filter { it.shot.photo.id in remove }
        return Advice(
            photos = scene.map { it.photo },
            best = top.shot.photo,
            remove = remove,
            confidence = if (remove.isEmpty()) Confidence.UNSURE else Confidence.LIKELY,
            reasons = if (beaten.isEmpty()) emptyList() else advantages(top, beaten),
            scores = scores,
        )
    }

    private fun measure(shot: Shot): Measures {
        val main = shot.mainFaces()
        val read = main.mapNotNull { shot.readings.getOrNull(it) }
        return Measures(
            shot = shot,
            // The worst eyes count: one person blinking spoils a group photo.
            eyes = read.minOfOrNull { it.eyesOpen },
            smile = read.map { it.smile }.averageOrNull(),
            frontal = read.map { it.frontal }.averageOrNull(),
            // With people, their faces must be sharp, whatever the background does.
            sharpness = read.map { it.sharpness }.averageOrNull() ?: shot.quality.sharpness,
            exposure = shot.quality.exposure,
            framed = main.none { shot.faces[it].isCut },
        )
    }

    /**
     * Everything is relative to the best of the scene: naturally narrow eyes, a baby asleep or a soft
     * lens lower all the shots alike and so change nothing.
     */
    private fun score(measures: List<Measures>): Map<String, Double> {
        // Face measures only when every shot has them, otherwise unlike things would be compared.
        val people = measures.all { it.eyes != null }
        val eyes = measures.maxOf { it.eyes ?: 0.0 }
        val sharpness = sharpnessOf(measures, people)
        val sharpest = sharpness.max()
        val pixels = measures.maxOf { it.shot.photo.pixels }
        val w = weights
        return measures.withIndex().associate { (i, m) ->
            val common =
                w.exposure * m.exposure + w.size *
                    share(
                        m.shot.photo.pixels
                            .toDouble(),
                        pixels.toDouble(),
                    )
            val sharp = share(sharpness[i], sharpest)
            m.shot.photo.id to
                if (people) {
                    common + w.eyes * share(m.eyes ?: 0.0, eyes) + w.sharpness * sharp +
                        w.smile * (m.smile ?: 0.0) + w.frontal * (m.frontal ?: 0.0) +
                        (if (m.framed) w.framing else 0.0)
                } else {
                    common + (w.eyes + w.sharpness + w.smile + w.frontal + w.framing) * sharp
                }
        }
    }

    private fun sharpnessOf(
        measures: List<Measures>,
        people: Boolean,
    ) = measures.map { if (people) it.sharpness else it.shot.quality.sharpness }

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

    private fun share(
        value: Double,
        best: Double,
    ) = if (best <= 0) 1.0 else (value / best).coerceIn(0.0, 1.0)

    private fun List<Double>.averageOrNull() = if (isEmpty()) null else average()
}

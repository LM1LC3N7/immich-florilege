package co.milcent.immichtri.engine

/** What the person kept in a scene, given without seeing the advice. */
data class Answer(
    val confidence: Confidence,
    val photos: Set<String>,
    val advisedRemoval: Set<String>,
    val best: String,
    val kept: Set<String>,
) {
    /** The mistake that matters: the engine would have thrown away a photo the person wants. */
    val lost: Set<String> get() = advisedRemoval intersect kept
}

data class Score(
    val answers: Int,
    /** Scenes where no wanted photo would have been removed. */
    val safe: Int,
    /** Scenes where the person also keeps the engine's first choice. */
    val sameBest: Int,
    val advisedRemovals: Int,
    val lostPhotos: Int,
)

object Evaluation {
    fun score(answers: List<Answer>): Map<Confidence, Score> =
        Confidence.entries.associateWith { level ->
            val mine = answers.filter { it.confidence == level }
            Score(
                answers = mine.size,
                safe = mine.count { it.lost.isEmpty() },
                sameBest = mine.count { it.best in it.kept },
                advisedRemovals = mine.sumOf { it.advisedRemoval.size },
                lostPhotos = mine.sumOf { it.lost.size },
            )
        }
}

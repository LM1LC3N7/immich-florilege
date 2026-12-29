package co.milcent.florilege.engine

/**
 * Two photos at a time, for a scene where none stands out: two are easier to choose from than five. The best one starts, and
 * whoever stays meets the next one. Everything comes from the answers, so that going back is only to forget the last one.
 */
class Duel(
    advice: Advice,
    val answers: List<Answer> = emptyList(),
) {
    enum class Answer { LEFT, RIGHT, BOTH }

    private val close = advice.close

    /** How many answers it takes. */
    val rounds: Int = close.size

    val left: Photo
    val right: Photo

    /** What stays, once it [isOver]. */
    val kept: Set<String>

    val isOver: Boolean get() = answers.size >= rounds

    init {
        require(close.isNotEmpty()) { "Nothing to choose from" }
        var one = advice.best
        var other = close.first()
        // What the person marked stays, whatever they prefer here.
        val stay = LinkedHashSet(advice.chosen)
        if (!one.isProtected) stay -= one.id
        for ((round, answer) in answers.take(rounds).withIndex()) {
            val next = close.getOrNull(round + 1)
            when (answer) {
                // The one that stays does not move: only the other place changes.
                Answer.LEFT -> {
                    if (next == null) stay += one.id else other = next
                }

                Answer.RIGHT -> {
                    if (next == null) stay += other.id else one = next
                }

                Answer.BOTH -> {
                    stay += one.id
                    stay += other.id
                    if (next != null) other = next
                }
            }
        }
        left = one
        right = other
        kept = stay
    }
}

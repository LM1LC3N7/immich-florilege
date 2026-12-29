package co.milcent.florilege

import android.content.SharedPreferences
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import kotlin.random.Random

/** The small animals that cross the screen now and then. Names are kept on the phone: never to be renamed. */
enum class Visitor(
    val title: Int,
    /** What it answers to a touch. */
    val answer: Int,
    val size: DpSize,
    /** In dp per second. */
    val speed: Float,
    /** Stops halfway, in seconds. */
    val rest: Float = 0f,
    /** Leaves when touched; the others stay a moment. */
    val flies: Boolean = false,
) {
    BUTTERFLY(R.string.visitor_butterfly, R.string.visitor_butterfly_answer, DpSize(60.dp, 60.dp), 60f, 2.5f, true),
    LADYBUG(R.string.visitor_ladybug, R.string.visitor_ladybug_answer, DpSize(56.dp, 48.dp), 34f, 0f, true),
    SNAIL(R.string.visitor_snail, R.string.visitor_snail_answer, DpSize(76.dp, 56.dp), 18f),
    CAT(R.string.visitor_cat, R.string.visitor_cat_answer, DpSize(96.dp, 80.dp), 55f, 3.5f),
    HEDGEHOG(R.string.visitor_hedgehog, R.string.visitor_hedgehog_answer, DpSize(76.dp, 54.dp), 42f, 1.5f),
    DUCKS(R.string.visitor_ducks, R.string.visitor_ducks_answer, DpSize(176.dp, 68.dp), 42f),
}

/**
 * When the next one comes, and who was met. Now and then, not each time: a surprise that is always there is none. Nothing is
 * ever missed: a visit waits until it can be seen.
 */
internal class Visits(
    private val kept: SharedPreferences,
    private val random: Random = Random.Default,
) {
    var isOn: Boolean
        get() = kept.getBoolean(ON, true)
        set(on) = kept.edit { putBoolean(ON, on) }

    /** Times each one was met. */
    fun met(): Map<Visitor, Int> =
        Visitor.entries.associateWith { kept.getInt(MET + it.name, 0) }.filterValues { it > 0 }

    /** The app was opened: who comes, if anybody. */
    fun opened() = next(OPENINGS, first = 1, OPENINGS_REST)

    /** A series was sorted: who comes, if anybody. Soon at the start, for whoever does not know that they exist. */
    fun sorted() = next(SERIES, first = SERIES_FIRST, if (met().size < FRIENDS) SERIES_EARLY else SERIES_REST)

    fun meet(visitor: Visitor) =
        kept.edit {
            putInt(MET + visitor.name, kept.getInt(MET + visitor.name, 0) + 1)
            putString(LAST, visitor.name)
        }

    private fun next(
        count: String,
        first: Int,
        rest: IntRange,
    ): Visitor? {
        if (!isOn) return null
        val planned = kept.getInt(count, first)
        val left = (if (met().isEmpty()) minOf(planned, first) else planned) - 1
        kept.edit { putInt(count, if (left > 0) left else random.nextInt(rest.first, rest.last + 1)) }
        return if (left > 0) null else choose()
    }

    /** Never the same twice in a row; often one that was not met yet. */
    private fun choose(): Visitor {
        // The first of all does not make anybody wait: the slow ones need half a minute to cross.
        if (met().isEmpty()) return Visitor.entries.filter { it.speed > SLOW }.random(random)
        val last = kept.getString(LAST, null)
        val others = Visitor.entries.filter { it.name != last }
        val new = others - met().keys
        return (if (new.isNotEmpty() && random.nextBoolean()) new else others).random(random)
    }

    private companion object {
        const val ON = "visits"
        const val MET = "met-"
        const val LAST = "lastVisitor"
        const val OPENINGS = "openingsToVisit"
        const val SERIES = "seriesToVisit"

        /** Every two or three openings, without a rhythm that one could guess. */
        val OPENINGS_REST = 1..4
        val SERIES_REST = 6..12

        /** The second OK, then a little more often until this many were met. */
        const val SERIES_FIRST = 2
        val SERIES_EARLY = 3..5
        const val FRIENDS = 3

        /** In dp per second. */
        const val SLOW = 40f
    }
}

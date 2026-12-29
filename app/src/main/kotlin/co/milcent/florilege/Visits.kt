package co.milcent.florilege

import android.content.SharedPreferences
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import java.time.LocalDate
import java.time.LocalTime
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
    /** Only comes then; null for those of the whole year. */
    val season: Season? = null,
    /** Seldom comes, and only at these hours of the day. */
    val hours: Set<Int>? = null,
) {
    BUTTERFLY(R.string.visitor_butterfly, R.string.visitor_butterfly_answer, DpSize(60.dp, 60.dp), 60f, 2.5f, true),
    LADYBUG(R.string.visitor_ladybug, R.string.visitor_ladybug_answer, DpSize(56.dp, 48.dp), 34f, 0f, true),
    SNAIL(R.string.visitor_snail, R.string.visitor_snail_answer, DpSize(76.dp, 56.dp), 18f),
    CAT(R.string.visitor_cat, R.string.visitor_cat_answer, DpSize(96.dp, 80.dp), 55f, 3.5f),
    HEDGEHOG(R.string.visitor_hedgehog, R.string.visitor_hedgehog_answer, DpSize(76.dp, 54.dp), 42f, 1.5f),
    DUCKS(R.string.visitor_ducks, R.string.visitor_ducks_answer, DpSize(176.dp, 68.dp), 42f),
    SWALLOW(
        R.string.visitor_swallow,
        R.string.visitor_swallow_answer,
        DpSize(80.dp, 60.dp),
        80f,
        flies = true,
        season = Season.SPRING,
    ),
    CRAB(R.string.visitor_crab, R.string.visitor_crab_answer, DpSize(88.dp, 58.dp), 44f, 2f, season = Season.SUMMER),
    SQUIRREL(
        R.string.visitor_squirrel,
        R.string.visitor_squirrel_answer,
        DpSize(92.dp, 80.dp),
        62f,
        3.5f,
        season = Season.AUTUMN,
    ),
    ROBIN(R.string.visitor_robin, R.string.visitor_robin_answer, DpSize(70.dp, 60.dp), 44f, 3f, season = Season.WINTER),
    FOX(R.string.visitor_fox, R.string.visitor_fox_answer, DpSize(104.dp, 72.dp), 60f, 4f, hours = (0..23).toSet()),
    BALLOON(R.string.visitor_balloon, R.string.visitor_balloon_answer, DpSize(84.dp, 116.dp), 26f, 0f, true, null, DAY),
    OWL(R.string.visitor_owl, R.string.visitor_owl_answer, DpSize(84.dp, 76.dp), 58f, 5f, hours = NIGHT),
    ;

    val isRare: Boolean get() = hours != null

    /** Around at that time of the year. */
    fun comesIn(now: Season?) = season == null || season == now

    companion object {
        /** Those that can be met any day: the only ones that are counted, so that nothing is ever missing. */
        val USUAL = entries.filter { it.season == null && !it.isRare }
    }
}

private val DAY = (8..18).toSet()
private val NIGHT = (21..23).toSet() + (0..5)

/**
 * When the next one comes, and who was met. Now and then, not each time: a surprise that is always there is none. Nothing is
 * ever missed: a visit waits until it can be seen.
 */
internal class Visits(
    private val kept: SharedPreferences,
    private val random: Random = Random.Default,
    private val season: () -> Season? = { Season.of(LocalDate.now()) },
    private val hour: () -> Int = { LocalTime.now().hour },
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
        // The first of all does not make anybody wait: the slow ones need half a minute to cross. One of the whole year, so
        // that the notebook never says "0 of 6".
        if (met().isEmpty()) return Visitor.USUAL.filter { it.speed > SLOW }.random(random)
        val last = kept.getString(LAST, null)
        // Not before the usual ones are known: rare is only said of what one has waited for.
        if (met().size >= FRIENDS && random.nextInt(SELDOM) == 0) {
            val rare = Visitor.entries.filter { it.name != last && it.hours?.contains(hour()) == true }
            // In the evening there is only the fox, and never twice in a row.
            if (rare.isNotEmpty()) return rare.random(random)
        }
        val others = Visitor.entries.filter { it.name != last && it.comesIn(season()) && !it.isRare }
        val new = others - met().keys
        return (if (new.isNotEmpty() && random.nextBoolean()) new else others).random(random)
    }

    companion object {
        private const val ON = "visits"
        private const val MET = "met-"
        private const val LAST = "lastVisitor"
        private const val OPENINGS = "openingsToVisit"
        private const val SERIES = "seriesToVisit"

        /** Every two or three openings, without a rhythm that one could guess. */
        private val OPENINGS_REST = 1..4
        private val SERIES_REST = 6..12

        /** The second OK, then a little more often until this many were met. */
        private const val SERIES_FIRST = 2
        private val SERIES_EARLY = 3..5
        private const val FRIENDS = 3

        /** One visit out of this many is a rare one. */
        const val SELDOM = 12

        /** In dp per second. */
        private const val SLOW = 40f
    }
}

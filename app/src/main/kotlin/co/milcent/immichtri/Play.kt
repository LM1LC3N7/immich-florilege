package co.milcent.immichtri

import co.milcent.immichtri.engine.Photo

/** Small wins, all of them for work that was really done. Nothing is ever taken back. */
enum class Trophy(
    val picture: String,
    val title: Int,
    private val isWon: (Session) -> Boolean,
) {
    FIRST("🌱", R.string.trophy_first, { it.answers.isNotEmpty() }),
    DAY("⚡", R.string.trophy_day, { it.bestDay >= 100 }),
    LIGHT("🎈", R.string.trophy_light, { it.spareBytes >= 100_000_000 }),
    THREE_DAYS("🌞", R.string.trophy_three_days, { it.longestRun >= 3 }),
    WEEK("🔥", R.string.trophy_week, { it.longestRun >= 7 }),
    GIGABYTE("💎", R.string.trophy_gigabyte, { it.spareBytes >= 1_000_000_000 }),
    ;

    companion object {
        fun of(session: Session): Set<Trophy> = entries.filterTo(LinkedHashSet()) { it.isWon(session) }
    }
}

/** What a series brought, shown before the next one. */
data class Reward(
    /** Series in a row since the app was opened. */
    val run: Int,
    val photos: Int,
    val spareBytes: Long,
    /** The best photo that was kept: the pleasure of sorting is to see them again. */
    val best: Photo?,
    /** Photos sorted since the beginning. */
    val sorted: Int,
    /** The goal that was just reached. */
    val goal: Int? = null,
    val trophies: Set<Trophy> = emptySet(),
) {
    /** Stays until the person goes on. */
    val isLarge: Boolean get() = goal != null || trophies.isNotEmpty()
}

/** 50, 100, 250, 500, 1000, 2500, and so on: near at first, always one ahead. */
internal fun nextGoal(sorted: Int): Int = goals().first { it > sorted }

/** The goal reached between two counts. */
internal fun reached(
    before: Int,
    after: Int,
): Int? = goals().takeWhile { it <= after }.lastOrNull { it > before }

/** Goals behind: each one is a level. */
internal fun level(sorted: Int): Int = goals().takeWhile { it <= sorted }.count()

private fun goals() =
    sequence {
        var goal = 50
        var step = 0
        while (true) {
            yield(goal)
            goal = if (step % 3 == 1) goal / 2 * 5 else goal * 2
            step++
        }
    }

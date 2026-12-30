package co.milcent.florilege

import co.milcent.florilege.engine.Photo
import co.milcent.florilege.immich.Clutter
import java.time.DayOfWeek
import java.time.LocalDate

/** Small wins, all of them for work that was really done. Nothing is ever taken back. */
enum class Trophy(
    val picture: String,
    val title: Int,
    val goal: Long,
    private val measure: (Session) -> Long,
) {
    FIRST("🌱", R.string.trophy_first, 1, { it.sorted.toLong().coerceAtMost(1) }),
    LIGHT("🎈", R.string.trophy_light, 100 * MB, { it.spareBytes }),
    THREE_DAYS("🌞", R.string.trophy_three_days, 3, { it.longestRun.toLong() }),
    DAY("⚡", R.string.trophy_day, 100, { it.bestDay.toLong() }),
    TIDY("🧹", R.string.trophy_tidy, 12, { it.cleaned.toLong() }),
    YEARS("🕰️", R.string.trophy_years, 5, { it.years.size.toLong() }),
    WEEKEND("🥐", R.string.trophy_weekend, 1, { it.weekends.toLong() }),
    WEEK("🔥", R.string.trophy_week, 7, { it.longestRun.toLong() }),
    THOUSAND("📚", R.string.trophy_thousand, 1_000, { it.sorted.toLong() }),
    GIGABYTE("💎", R.string.trophy_gigabyte, 1_000 * MB, { it.spareBytes }),
    TEAM("🤝", R.string.trophy_team, 200, { it.agreedAnywhere.toLong() }),
    BACK("🐣", R.string.trophy_back, 1, { if (it.cameBack) 1 else 0 }),
    TIDY_LARGE("🧽", R.string.trophy_tidy_large, 200, { it.cleaned.toLong() }),
    DAY_LARGE("🚀", R.string.trophy_day_large, 300, { it.bestDay.toLong() }),
    TEN_YEARS("🦕", R.string.trophy_ten_years, 10, { it.years.size.toLong() }),
    THIRTY_DAYS("🌙", R.string.trophy_thirty_days, 30, { it.days.size.toLong() }),
    FIVE_THOUSAND("🏔️", R.string.trophy_five_thousand, 5_000, { it.sorted.toLong() }),
    FIVE_GIGABYTES("🐳", R.string.trophy_five_gigabytes, 5_000 * MB, { it.spareBytes }),
    MONTH("👑", R.string.trophy_month, 30, { it.longestRun.toLong() }),
    TWENTY_THOUSAND("🌍", R.string.trophy_twenty_thousand, 20_000, { it.sorted.toLong() }),
    TWENTY_GIGABYTES("🪐", R.string.trophy_twenty_gigabytes, 20_000 * MB, { it.spareBytes }),
    ONE_MONTH("🗓️", R.string.trophy_one_month, 1, { it.months.size.toLong() }),
    CHALLENGES("🎯", R.string.trophy_challenges, 7, { it.wins.size.toLong() }),
    TWELVE_MONTHS("📖", R.string.trophy_twelve_months, 12, { it.months.size.toLong() }),
    CHALLENGES_LARGE("🏹", R.string.trophy_challenges_large, 30, { it.wins.size.toLong() }),
    FILMS("🎬", R.string.trophy_films, 10, { it.films.toLong() }),
    FILM_COPIES("👯", R.string.trophy_film_copies, 10, { it.filmCopies.toLong() }),
    FILM_GIGABYTE("🎥", R.string.trophy_film_gigabyte, 1_000 * MB, { it.filmBytes }),
    FILMS_LARGE("🍿", R.string.trophy_films_large, 100, { it.films.toLong() }),
    ;

    /** 0..1, how far it is. */
    fun progress(session: Session): Float = (measure(session) / goal.toFloat()).coerceIn(0f, 1f)

    companion object {
        fun of(session: Session): Set<Trophy> = entries.filterTo(LinkedHashSet()) { it.measure(session) >= it.goal }
    }
}

private const val MB = 1_000_000L

/** Saturdays and Sundays of the same weekend, both with some sorting. */
private val Session.weekends: Int get() =
    days.count { it + 1 in days && LocalDate.ofEpochDay(it).dayOfWeek == DayOfWeek.SATURDAY }

/** The hardest is to start again: two weeks without sorting, and then some. */
private val Session.cameBack: Boolean get() = days.sorted().zipWithNext().any { (a, b) -> b - a > 14 }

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
    val isFilm: Boolean = false,
    /** Gone through one by one, most of them kept: nothing was sorted for good, see [Clutter.isKept]. */
    val isLookedOver: Boolean = false,
) {
    /** All that a part of the cleaning brought, page after page. */
    operator fun plus(next: Reward) =
        next.copy(
            run = run + next.run,
            photos = photos + next.photos,
            spareBytes = spareBytes + next.spareBytes,
            best = next.best ?: best,
            goal = next.goal ?: goal,
            trophies = trophies + next.trophies,
        )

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

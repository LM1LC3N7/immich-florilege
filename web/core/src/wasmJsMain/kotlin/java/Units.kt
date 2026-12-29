@file:Suppress("ktlint:standard:package-name")

package java.time.temporal

import java.time.LocalDate

enum class ChronoUnit(
    internal val millis: Long,
) {
    DAYS(24 * 3_600_000L),

    /** Only between two days. */
    YEARS(0),
    ;

    fun between(
        from: LocalDate,
        to: LocalDate,
    ): Long {
        if (this == DAYS) return to.toEpochDay() - from.toEpochDay()
        if (to < from) return -between(to, from)
        val isBefore = to.monthValue * 100 + to.dayOfMonth < from.monthValue * 100 + from.dayOfMonth
        return (to.year - from.year - if (isBefore) 1 else 0).toLong()
    }
}

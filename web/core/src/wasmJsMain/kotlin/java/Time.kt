@file:Suppress("ktlint:standard:package-name")

package java.time

import java.time.format.TextStyle
import java.time.format.write
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.time.Clock

// What the shared code asks of Java, and no more: a browser has none of it.

enum class DayOfWeek {
    MONDAY,
    TUESDAY,
    WEDNESDAY,
    THURSDAY,
    FRIDAY,
    SATURDAY,
    SUNDAY,
    ;

    /** The first of January 1970 was a Thursday. */
    fun getDisplayName(
        style: TextStyle,
        locale: Locale,
    ) = write((ordinal + 4).toDouble(), style.pattern, locale.language)
}

enum class Month {
    JANUARY,
    FEBRUARY,
    MARCH,
    APRIL,
    MAY,
    JUNE,
    JULY,
    AUGUST,
    SEPTEMBER,
    OCTOBER,
    NOVEMBER,
    DECEMBER,
    ;

    /** That of any year. */
    fun getDisplayName(
        style: TextStyle,
        locale: Locale,
    ) = write(LocalDate.of(2000, ordinal + 1, 1).toEpochDay().toDouble(), style.pattern, locale.language)
}

data class YearMonth(
    val year: Int,
    val month: Month,
) : Comparable<YearMonth> {
    fun atDay(day: Int) = LocalDate.of(year, month.ordinal + 1, day)

    fun atEndOfMonth() = (if (month == Month.DECEMBER) LocalDate.of(year + 1, 1, 1) else next()).minusDays(1)

    private fun next() = LocalDate.of(year, month.ordinal + 2, 1)

    override fun compareTo(other: YearMonth) = compareValuesBy(this, other, { it.year }, { it.month })

    companion object {
        fun from(day: LocalDate) = YearMonth(day.year, day.month)

        fun parse(text: String): YearMonth {
            val (year, month) = text.split('-').map { it.toInt() }
            return YearMonth(year, Month.entries[month - 1])
        }
    }
}

object ZoneOffset {
    val UTC = this
}

class Duration private constructor(
    private val millis: Long,
) {
    fun toMillis() = millis

    companion object {
        fun ofMinutes(minutes: Long) = Duration(minutes * 60_000)

        fun ofHours(hours: Long) = Duration(hours * 3_600_000)
    }
}

data class Instant(
    private val moment: kotlin.time.Instant,
) {
    fun toEpochMilli() = moment.toEpochMilliseconds()

    fun plus(duration: Duration) = ofEpochMilli(toEpochMilli() + duration.toMillis())

    fun minus(
        count: Long,
        unit: ChronoUnit,
    ) = ofEpochMilli(toEpochMilli() - count * unit.millis)

    fun atOffset(zone: ZoneOffset) = LocalDate.ofEpochDay(toEpochMilli().floorDiv(DAY)).also { zone.UTC }

    fun atZone(zone: ZoneOffset) = Local(atOffset(zone))

    override fun toString() = moment.toString()

    class Local(
        private val date: LocalDate,
    ) {
        fun toLocalDate() = date
    }

    companion object {
        private const val DAY = 24 * 3_600_000L

        fun now() = Instant(Clock.System.now())

        fun ofEpochMilli(millis: Long) = Instant(kotlin.time.Instant.fromEpochMilliseconds(millis))

        fun parse(text: String?) = Instant(kotlin.time.Instant.parse(requireNotNull(text)))
    }
}

/** A day of the calendar, counted from the first of January 1970. */
class LocalDate private constructor(
    private val day: Long,
) : Comparable<LocalDate> {
    private val parts: Triple<Int, Int, Int> by lazy { civil(day) }
    val year get() = parts.first
    val monthValue get() = parts.second
    val month get() = Month.entries[monthValue - 1]
    val dayOfMonth get() = parts.third
    val dayOfWeek get() = DayOfWeek.entries[(day + 3).mod(7)]

    fun toEpochDay() = day

    fun plusDays(days: Long) = LocalDate(day + days)

    fun minusDays(days: Long) = LocalDate(day - days)

    /** The 29 of February becomes the 28. */
    fun minusYears(years: Long): LocalDate {
        val target = year - years.toInt()
        return of(target, monthValue, minOf(dayOfMonth, if (monthValue == 2) lastOfFebruary(target) else 31))
    }

    override fun compareTo(other: LocalDate) = day.compareTo(other.day)

    override fun equals(other: Any?) = other is LocalDate && other.day == day

    override fun hashCode() = day.hashCode()

    override fun toString() =
        "${year.toString().padStart(4, '0')}-${monthValue.toString().padStart(2, '0')}-" +
            dayOfMonth.toString().padStart(2, '0')

    companion object {
        /** Before any photo. */
        val MIN = LocalDate(-719_528)

        /** The day of the person, not that of Greenwich. */
        fun now() =
            LocalDate((Clock.System.now().toEpochMilliseconds() - minutesBehind() * 60_000L).floorDiv(86_400_000L))

        fun ofEpochDay(day: Long) = LocalDate(day)

        fun parse(text: String): LocalDate {
            val (year, month, day) = text.split('-').map { it.toInt() }
            return of(year, month, day)
        }

        /** Counts the days in years that start in March: February, with its odd length, is then the last month. */
        fun of(
            year: Int,
            month: Int,
            day: Int,
        ): LocalDate {
            val y = (if (month <= 2) year - 1 else year).toLong()
            val era = y.floorDiv(400L)
            val inEra = y - era * 400
            val inYear = (153 * (month + (if (month > 2) -3 else 9)) + 2) / 5 + day - 1
            return LocalDate(era * 146_097 + inEra * 365 + inEra / 4 - inEra / 100 + inYear - 719_468)
        }

        private fun civil(day: Long): Triple<Int, Int, Int> {
            val z = day + 719_468
            val era = z.floorDiv(146_097L)
            val inEra = z - era * 146_097
            val yearInEra = (inEra - inEra / 1_460 + inEra / 36_524 - inEra / 146_096) / 365
            val inYear = (inEra - (365 * yearInEra + yearInEra / 4 - yearInEra / 100)).toInt()
            val m = (5 * inYear + 2) / 153
            val month = if (m < 10) m + 3 else m - 9
            val year = (yearInEra + era * 400).toInt() + if (month <= 2) 1 else 0
            return Triple(year, month, inYear - (153 * m + 2) / 5 + 1)
        }

        private fun lastOfFebruary(year: Int) = if (year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)) 29 else 28
    }
}

private fun minutesBehind(): Int = js("new Date().getTimezoneOffset()")

/** Only the hour, for what comes by night. */
class LocalTime private constructor(
    val hour: Int,
) {
    companion object {
        fun now() = LocalTime(hourNow())
    }
}

private fun hourNow(): Int = js("new Date().getHours()")

@file:Suppress("ktlint:standard:package-name")

package java.time.format

import java.time.LocalDate
import java.util.Locale

enum class FormatStyle { MEDIUM, LONG }

enum class TextStyle(
    internal val pattern: String,
) {
    SHORT("EEE"),

    /** Of a month alone. */
    FULL_STANDALONE("LLLL"),
    SHORT_STANDALONE("LLL"),
}

/** The browser knows how each language writes a day. */
class DateTimeFormatter private constructor(
    private val pattern: String,
    private val language: String,
) {
    fun withLocale(locale: Locale) = DateTimeFormatter(pattern, locale.language)

    fun format(date: LocalDate) = write(date.toEpochDay().toDouble(), pattern, language)

    companion object {
        fun ofLocalizedDate(style: FormatStyle) = DateTimeFormatter(style.name, pageLanguage())

        /** Only what [android.text.format.DateFormat] gives. */
        fun ofPattern(
            pattern: String,
            locale: Locale,
        ) = DateTimeFormatter(pattern, locale.language)
    }
}

fun pageLanguage(): String = js("navigator.language.slice(0, 2)")

internal fun write(
    day: Double,
    pattern: String,
    language: String,
): String =
    js(
        """{
            const parts = {
                LONG: { dateStyle: "long" },
                MEDIUM: { dateStyle: "medium" },
                EEEEdMMMM: { weekday: "long", day: "numeric", month: "long" },
                EEE: { weekday: "short" },
                LLLL: { month: "long" },
            }[pattern];
            return new Intl.DateTimeFormat(language, { ...parts, timeZone: "UTC" }).format(new Date(day * 86400000));
        }""",
    )

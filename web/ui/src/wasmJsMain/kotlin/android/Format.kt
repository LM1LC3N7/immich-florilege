@file:Suppress("ktlint:standard:package-name")

package android.text.format

import androidx.compose.ui.platform.Context
import co.milcent.florilege.decimal
import java.util.Locale

object DateFormat {
    /** The parts are enough: the browser puts them in the right order. */
    fun getBestDateTimePattern(
        @Suppress("unused") locale: Locale,
        parts: String,
    ) = parts
}

object Formatter {
    private val ENGLISH = listOf("B", "kB", "MB", "GB", "TB")
    private val FRENCH = listOf("o", "ko", "Mo", "Go", "To")

    /** As Android writes it: thousands of 1000, and one decimal under ten. */
    fun formatShortFileSize(
        context: Context,
        bytes: Long,
    ): String {
        var size = bytes.toDouble()
        var unit = 0
        while (size > 900 && unit < ENGLISH.lastIndex) {
            size /= 1000
            unit++
        }
        val decimals =
            when {
                unit == 0 || size >= 10 || size == 0.0 -> 0
                size < 1 -> 2
                else -> 1
            }
        val units = if (context.language == "fr") FRENCH else ENGLISH
        return decimal(size, decimals, context.language) + " " + units[unit]
    }
}

/** For the work under charge, which a page never does. */
object DateUtils {
    const val MINUTE_IN_MILLIS = 60_000L
    const val DAY_IN_MILLIS = 86_400_000L

    fun getRelativeDateTimeString(
        context: Context,
        time: Long,
        minResolution: Long,
        transitionResolution: Long,
        flags: Int,
    ): CharSequence = ""
}

package androidx.compose.ui.platform

import androidx.compose.runtime.staticCompositionLocalOf
import java.time.format.pageLanguage
import java.util.Locale

/** What the screens ask of the phone: here, only its language. */
class Context(
    /** One of those that the application speaks. */
    val language: String = if (pageLanguage() == "fr") "fr" else "en",
)

class Configuration(
    context: Context,
) {
    val locales = listOf(Locale(context.language))
}

val LocalContext = staticCompositionLocalOf { Context() }

val LocalConfiguration = staticCompositionLocalOf { Configuration(Context()) }

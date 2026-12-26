package co.milcent.immichtri

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

// Fixed colors with a strong contrast, rather than the wallpaper's: tired eyes come first.
private val Light =
    lightColorScheme(
        primary = Color(0xFF1F5E4B),
        onPrimary = Color.White,
        secondaryContainer = Color(0xFFD5EBE2),
        onSecondaryContainer = Color(0xFF0B2A20),
        background = Color(0xFFFBFAF6),
        onBackground = Color(0xFF1A1C1A),
        surface = Color(0xFFFBFAF6),
        onSurface = Color(0xFF1A1C1A),
        onSurfaceVariant = Color(0xFF3A403C),
        error = Color(0xFFA3140F),
    )
private val Dark =
    darkColorScheme(
        primary = Color(0xFF9CCFBE),
        onPrimary = Color(0xFF06251B),
        secondaryContainer = Color(0xFF24463A),
        onSecondaryContainer = Color(0xFFDDF3EA),
        background = Color(0xFF111412),
        onBackground = Color(0xFFEDF1EE),
        surface = Color(0xFF111412),
        onSurface = Color(0xFFEDF1EE),
        onSurfaceVariant = Color(0xFFD0D7D2),
        error = Color(0xFFFFB4AB),
    )

// Larger than the Material scale, and it still follows the text size of the system.
private val Large =
    Typography(
        headlineMedium = TextStyle(fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.SemiBold),
        titleLarge = TextStyle(fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
        bodyLarge = TextStyle(fontSize = 20.sp, lineHeight = 28.sp),
        bodyMedium = TextStyle(fontSize = 18.sp, lineHeight = 26.sp),
        labelLarge = TextStyle(fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    )

@Composable
fun TriTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = Large,
        content = content,
    )
}

package co.milcent.florilege

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

// Around the yellow of the icon: a page does not know the wallpaper, from which Android takes the colors of the phone. In
// the roles of Material 3, the only ones that the screens name.

internal val LightColors =
    lightColorScheme(
        primary = Color(0xFF785900),
        onPrimary = Color.White,
        primaryContainer = Color(0xFFFFDF9E),
        onPrimaryContainer = Color(0xFF261A00),
        secondary = Color(0xFF6B5D3F),
        onSecondary = Color.White,
        secondaryContainer = Color(0xFFF5E0BB),
        onSecondaryContainer = Color(0xFF241A04),
        tertiary = Color(0xFF4A6547),
        onTertiary = Color.White,
        tertiaryContainer = Color(0xFFCCEBC4),
        onTertiaryContainer = Color(0xFF072109),
        background = Color(0xFFFFF8F2),
        onBackground = Color(0xFF1F1B13),
        surface = Color(0xFFFFF8F2),
        onSurface = Color(0xFF1F1B13),
        surfaceVariant = Color(0xFFEDE1CF),
        onSurfaceVariant = Color(0xFF4D4639),
        outline = Color(0xFF7F7667),
        outlineVariant = Color(0xFFD0C5B4),
        surfaceContainerLowest = Color.White,
        surfaceContainerLow = Color(0xFFFBF2E5),
        surfaceContainer = Color(0xFFF5ECDF),
        surfaceContainerHigh = Color(0xFFEFE7D9),
        surfaceContainerHighest = Color(0xFFE9E1D4),
    )

internal val DarkColors =
    darkColorScheme(
        primary = Color(0xFFF2BF48),
        onPrimary = Color(0xFF3F2E00),
        primaryContainer = Color(0xFF5B4300),
        onPrimaryContainer = Color(0xFFFFDF9E),
        secondary = Color(0xFFD8C4A0),
        onSecondary = Color(0xFF3B2F15),
        secondaryContainer = Color(0xFF52452A),
        onSecondaryContainer = Color(0xFFF5E0BB),
        tertiary = Color(0xFFB0CFAA),
        onTertiary = Color(0xFF1D361C),
        tertiaryContainer = Color(0xFF334D31),
        onTertiaryContainer = Color(0xFFCCEBC4),
        background = Color(0xFF17130B),
        onBackground = Color(0xFFEBE1D4),
        surface = Color(0xFF17130B),
        onSurface = Color(0xFFEBE1D4),
        surfaceVariant = Color(0xFF4D4639),
        onSurfaceVariant = Color(0xFFD0C5B4),
        outline = Color(0xFF998F80),
        outlineVariant = Color(0xFF4D4639),
        surfaceContainerLowest = Color(0xFF110E07),
        surfaceContainerLow = Color(0xFF1F1B13),
        surfaceContainer = Color(0xFF231F17),
        surfaceContainerHigh = Color(0xFF2E2921),
        surfaceContainerHighest = Color(0xFF39342B),
    )

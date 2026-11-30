package com.luxlunae.fabularium.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext

private val LightColors = lightColorScheme(
    primary = Color(0xFF4A5D8C),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD9E2FF),
    onPrimaryContainer = Color(0xFF061B46),
    secondary = Color(0xFF755748),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFFFDBD0),
    onSecondaryContainer = Color(0xFF2B160B),
    tertiary = Color(0xFF3E6852),
    onTertiary = Color(0xFFFFFFFF),
    tertiaryContainer = Color(0xFFC0EED2),
    onTertiaryContainer = Color(0xFF002113),
    error = Color(0xFFBA1A1A),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color(0xFFFAF8F5),
    onBackground = Color(0xFF1C1B18),
    surface = Color(0xFFFAF8F5),
    onSurface = Color(0xFF1C1B18),
    surfaceVariant = Color(0xFFE7E2D8),
    onSurfaceVariant = Color(0xFF49463E),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF5F2EC),
    surfaceContainer = Color(0xFFEFECE4),
    surfaceContainerHigh = Color(0xFFEAE6DD),
    surfaceContainerHighest = Color(0xFFE4E0D7),
    outline = Color(0xFF7A766C),
    outlineVariant = Color(0xFFCBC6BA)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFB0C6FF),
    onPrimary = Color(0xFF182D5B),
    primaryContainer = Color(0xFF324572),
    onPrimaryContainer = Color(0xFFD9E2FF),
    secondary = Color(0xFFE5BFA9),
    onSecondary = Color(0xFF432A1D),
    secondaryContainer = Color(0xFF5B4032),
    onSecondaryContainer = Color(0xFFFFDBD0),
    tertiary = Color(0xFFA4D2B7),
    onTertiary = Color(0xFF0C3825),
    tertiaryContainer = Color(0xFF264F3B),
    onTertiaryContainer = Color(0xFFC0EED2),
    error = Color(0xFFFFB4AB),
    onError = Color(0xFF690005),
    errorContainer = Color(0xFF93000A),
    onErrorContainer = Color(0xFFFFDAD6),
    background = Color(0xFF141311),
    onBackground = Color(0xFFE7E2DC),
    surface = Color(0xFF141311),
    onSurface = Color(0xFFE7E2DC),
    surfaceVariant = Color(0xFF49463E),
    onSurfaceVariant = Color(0xFFCCC6BA),
    surfaceContainerLowest = Color(0xFF0F0E0C),
    surfaceContainerLow = Color(0xFF1D1B18),
    surfaceContainer = Color(0xFF211F1C),
    surfaceContainerHigh = Color(0xFF2C2A26),
    surfaceContainerHighest = Color(0xFF373530),
    outline = Color(0xFF959085),
    outlineVariant = Color(0xFF49463E)
)

@Composable
fun FabulariumTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColors
        else -> LightColors
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = Typography(),
        content = content
    )
}

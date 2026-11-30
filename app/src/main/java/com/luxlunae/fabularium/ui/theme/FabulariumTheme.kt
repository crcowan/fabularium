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
    background = Color(0xFFFAF8F5),
    onBackground = Color(0xFF1C1B18),
    surface = Color(0xFFFAF8F5),
    onSurface = Color(0xFF1C1B18),
    surfaceVariant = Color(0xFFE7E2D8),
    onSurfaceVariant = Color(0xFF49463E),
    outline = Color(0xFF7A766C)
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
    background = Color(0xFF141311),
    onBackground = Color(0xFFE7E2DC),
    surface = Color(0xFF141311),
    onSurface = Color(0xFFE7E2DC),
    surfaceVariant = Color(0xFF49463E),
    onSurfaceVariant = Color(0xFFCCC6BA),
    outline = Color(0xFF959085)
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

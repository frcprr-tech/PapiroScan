package com.papiroscan.app.core.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.papiroscan.app.core.settings.ThemeMode

private val LightColors = lightColorScheme(
    primary = LightPrimary,
    onPrimary = LightOnPrimary,
    primaryContainer = LightPrimaryContainer,
    onPrimaryContainer = LightOnPrimaryContainer,
    secondary = LightSecondary,
    onSecondary = LightOnSecondary,
    secondaryContainer = LightSecondaryContainer,
    onSecondaryContainer = LightOnSecondaryContainer,
    tertiary = LightTertiary,
    background = LightBackground,
    onBackground = LightOnBackground,
    surface = LightSurface,
    onSurface = LightOnSurface,
    surfaceVariant = LightSurfaceVariant,
    onSurfaceVariant = LightOnSurfaceVariant,
    outline = LightOutline
)

private val DarkColors = darkColorScheme(
    primary = DarkPrimary,
    onPrimary = DarkOnPrimary,
    primaryContainer = DarkPrimaryContainer,
    onPrimaryContainer = DarkOnPrimaryContainer,
    secondary = DarkSecondary,
    onSecondary = DarkOnSecondary,
    secondaryContainer = DarkSecondaryContainer,
    onSecondaryContainer = DarkOnSecondaryContainer,
    tertiary = DarkTertiary,
    background = DarkBackground,
    onBackground = DarkOnBackground,
    surface = DarkSurface,
    onSurface = DarkOnSurface,
    surfaceVariant = DarkSurfaceVariant,
    onSurfaceVariant = DarkOnSurfaceVariant,
    outline = DarkOutline
)

@Composable
fun isEffectiveDarkTheme(themeMode: ThemeMode): Boolean = when (themeMode) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun PapiroScanTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    highContrast: Boolean = false,
    content: @Composable () -> Unit
) {
    val dark = isEffectiveDarkTheme(themeMode)
    val baseScheme = if (dark) DarkColors else LightColors
    val finalScheme = if (!highContrast) {
        baseScheme
    } else if (dark) {
        baseScheme.copy(
            background = Color.Black,
            onBackground = Color.White,
            surface = Color(0xFF0A0F1A),
            onSurface = Color.White,
            surfaceVariant = Color(0xFF141E30),
            onSurfaceVariant = Color(0xFFE2E8F0),
            outline = Color(0xFF38BDF8)
        )
    } else {
        baseScheme.copy(
            background = Color.White,
            onBackground = Color.Black,
            surface = Color(0xFFF8FAFC),
            onSurface = Color.Black,
            surfaceVariant = Color(0xFFE2E8F0),
            onSurfaceVariant = Color(0xFF0F172A),
            outline = Color(0xFF0F172A)
        )
    }

    MaterialTheme(
        colorScheme = finalScheme,
        content = content
    )
}

package org.vetalguru.babylog.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import org.vetalguru.babylog.settings.ThemeMode

/** The palette the app shows. */
enum class Look { LIGHT, DARK, RED_NIGHT }

/**
 * Which palette to show: the theme setting (or the system's choice), and
 * red night only on top of a dark theme.
 */
fun resolveLook(mode: ThemeMode, systemDark: Boolean, redNight: Boolean): Look {
    val dark = when (mode) {
        ThemeMode.SYSTEM -> systemDark
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    return when {
        !dark -> Look.LIGHT
        redNight -> Look.RED_NIGHT
        else -> Look.DARK
    }
}

/** Bright and friendly by day: violet with a soft lilac background, white cards. */
val LightColors: ColorScheme = lightColorScheme(
    primary = Palette.BRAND,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE4E1FF),
    onPrimaryContainer = Color(0xFF1E1760),
    secondary = Color(0xFFFF7A6B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE1DC),
    onSecondaryContainer = Color(0xFF5C120A),
    background = Palette.BACKGROUND,
    onBackground = Color(0xFF1C1A29),
    surface = Palette.BACKGROUND,
    onSurface = Color(0xFF1C1A29),
    surfaceVariant = Color(0xFFECE9F8),
    onSurfaceVariant = Color(0xFF5A566E),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF1EEFC),
    surfaceContainerHigh = Color.White,
    surfaceContainerHighest = Color(0xFFFFFFFF),
)

/** The same colours, softer, on a deep violet for evenings. */
val DarkColors: ColorScheme = darkColorScheme(
    primary = Color(0xFF9C96FF),
    onPrimary = Color(0xFF16104A),
    primaryContainer = Color(0xFF3A3480),
    onPrimaryContainer = Color(0xFFE4E1FF),
    secondary = Color(0xFFFF9A8E),
    onSecondary = Color(0xFF4A0E06),
    background = Color(0xFF13111C),
    onBackground = Color(0xFFE7E4F2),
    surface = Color(0xFF13111C),
    onSurface = Color(0xFFE7E4F2),
    surfaceVariant = Color(0xFF2A2740),
    onSurfaceVariant = Color(0xFFC6C2DA),
    surfaceContainerLowest = Color(0xFF0E0C15),
    surfaceContainerLow = Color(0xFF1C1A29),
    surfaceContainer = Color(0xFF201D2E),
    surfaceContainerHigh = Color(0xFF262338),
    surfaceContainerHighest = Color(0xFF2E2A42),
)

/**
 * Red night: black background and dim red everywhere, so the screen does
 * not dazzle at a 3 a.m. feeding. No blue or green light at all.
 */
val RedNightColors: ColorScheme = darkColorScheme(
    primary = Color(0xFFB3261E),
    onPrimary = Color(0xFF000000),
    primaryContainer = Color(0xFF3A0A08),
    onPrimaryContainer = Color(0xFFE06060),
    secondary = Color(0xFF8C1D18),
    onSecondary = Color(0xFF000000),
    secondaryContainer = Color(0xFF2A0606),
    onSecondaryContainer = Color(0xFFD06060),
    tertiary = Color(0xFF8C1D18),
    onTertiary = Color(0xFF000000),
    background = Color(0xFF000000),
    onBackground = Color(0xFFC04040),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFC04040),
    surfaceVariant = Color(0xFF1A0303),
    onSurfaceVariant = Color(0xFFA03030),
    surfaceContainer = Color(0xFF120202),
    surfaceContainerHigh = Color(0xFF1A0303),
    surfaceContainerHighest = Color(0xFF220404),
    surfaceContainerLow = Color(0xFF0A0101),
    surfaceContainerLowest = Color(0xFF000000),
    outline = Color(0xFF6A1010),
    outlineVariant = Color(0xFF3A0808),
    error = Color(0xFFFF5040),
    onError = Color(0xFF000000),
)

/** Material 3 in the app's own colours, the same on every phone, and the look for [actionColor]. */
@Composable
fun BabylogTheme(mode: ThemeMode = ThemeMode.SYSTEM, redNight: Boolean = false, content: @Composable () -> Unit) {
    val look = resolveLook(mode, isSystemInDarkTheme(), redNight)
    val colors = when (look) {
        Look.RED_NIGHT -> RedNightColors
        Look.DARK -> DarkColors
        Look.LIGHT -> LightColors
    }
    CompositionLocalProvider(LocalLook provides look) {
        MaterialTheme(colorScheme = colors, content = content)
    }
}

package org.vetalguru.babylog.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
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

private val LightColors = lightColorScheme(primary = Color(0xFF5E4B8B))
private val DarkColors = darkColorScheme(primary = Color(0xFFCDBDFF))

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

/** Material 3; wallpaper colours on Android 12+ for light and dark. */
@Composable
fun BabylogTheme(mode: ThemeMode = ThemeMode.SYSTEM, redNight: Boolean = false, content: @Composable () -> Unit) {
    val look = resolveLook(mode, isSystemInDarkTheme(), redNight)
    val dynamic = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val context = LocalContext.current
    val colors = when (look) {
        Look.RED_NIGHT -> RedNightColors
        Look.DARK -> if (dynamic) dynamicDarkColorScheme(context) else DarkColors
        Look.LIGHT -> if (dynamic) dynamicLightColorScheme(context) else LightColors
    }
    MaterialTheme(colorScheme = colors, content = content)
}

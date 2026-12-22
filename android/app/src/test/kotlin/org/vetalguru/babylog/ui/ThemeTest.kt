package org.vetalguru.babylog.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Test
import org.vetalguru.babylog.settings.ThemeMode

class ThemeTest {
    @Test
    fun everyCombination() {
        val want = mapOf(
            Triple(ThemeMode.SYSTEM, false, false) to Look.LIGHT,
            Triple(ThemeMode.SYSTEM, false, true) to Look.LIGHT, // red only on dark
            Triple(ThemeMode.SYSTEM, true, false) to Look.DARK,
            Triple(ThemeMode.SYSTEM, true, true) to Look.RED_NIGHT,
            Triple(ThemeMode.LIGHT, false, false) to Look.LIGHT,
            Triple(ThemeMode.LIGHT, true, false) to Look.LIGHT,
            Triple(ThemeMode.LIGHT, false, true) to Look.LIGHT,
            Triple(ThemeMode.LIGHT, true, true) to Look.LIGHT,
            Triple(ThemeMode.DARK, false, false) to Look.DARK,
            Triple(ThemeMode.DARK, true, false) to Look.DARK,
            Triple(ThemeMode.DARK, false, true) to Look.RED_NIGHT,
            Triple(ThemeMode.DARK, true, true) to Look.RED_NIGHT,
        )
        assertEquals(12, want.size)
        for ((k, look) in want) assertEquals(look, resolveLook(k.first, k.second, k.third), "$k")
    }

    /** Red night shows no green or blue light: every colour has G = B = 0 or is dimmer red. */
    @Test
    fun redNightHasOnlyRed() {
        val c = RedNightColors
        val all = listOf(
            c.primary, c.onPrimary, c.primaryContainer, c.onPrimaryContainer, c.secondary, c.onSecondary,
            c.secondaryContainer, c.onSecondaryContainer, c.tertiary, c.onTertiary, c.background, c.onBackground,
            c.surface, c.onSurface, c.surfaceVariant, c.onSurfaceVariant, c.surfaceContainer, c.surfaceContainerHigh,
            c.surfaceContainerHighest, c.surfaceContainerLow, c.surfaceContainerLowest, c.outline, c.outlineVariant,
            c.error, c.onError,
        )
        for (col in all) {
            val argb = col.toArgb()
            val r = (argb shr 16) and 0xFF
            val g = (argb shr 8) and 0xFF
            val b = argb and 0xFF
            assertTrue(g <= r / 2 && b <= r / 2, "colour ${Integer.toHexString(argb)} is not red enough")
        }
        assertEquals(Color(0xFF000000), c.background)
    }
}

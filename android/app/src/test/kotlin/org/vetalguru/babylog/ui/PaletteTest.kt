package org.vetalguru.babylog.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.settings.ThemeMode

@RunWith(AndroidJUnit4::class)
class PaletteTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun eachActionHasItsOwnColourInEveryLook() {
        for (look in Look.entries) {
            val colors = Action.entries.map { Palette.of(it, look) }
            assertEquals(Action.entries.size, colors.toSet().size, "$look: one colour per action")
            assertTrue(colors.all { it.alpha == 1f }, "$look: opaque")
        }
        assertEquals(Color(0xFFFF7A6B), Palette.of(Action.FEED, Look.LIGHT))
        assertEquals(Color(0xFF6C63FF), Palette.of(Action.SLEEP, Look.LIGHT))
    }

    @Test
    fun redNightHasNoBlueOrGreenLight() {
        for (a in Action.entries) {
            val c = Palette.of(a, Look.RED_NIGHT)
            assertTrue(c.green <= c.red * 0.4f && c.blue <= c.red * 0.4f, "$a is $c")
        }
        for (c in listOf(RedNightColors.background, RedNightColors.surface, RedNightColors.primary, RedNightColors.onSurface)) {
            assertTrue(c.green <= c.red * 0.4f + 0.01f && c.blue <= c.red * 0.4f + 0.01f, "$c")
        }
    }

    @Test
    fun recordTypesMapToTheirAction() {
        assertEquals(Action.FEED, Palette.actionOf("feeding"))
        assertEquals(Action.FEED, Palette.actionOf("pumping"))
        assertEquals(Action.SLEEP, Palette.actionOf("sleep"))
        assertEquals(Action.DIAPER, Palette.actionOf("diaper"))
        assertEquals(Action.WALK, Palette.actionOf("walk"))
        for (t in listOf("health", "medicine", "vaccine")) assertEquals(Action.HEALTH, Palette.actionOf(t))
        assertEquals(Action.GROWTH, Palette.actionOf("growth"))
        assertNull(Palette.actionOf("note"))
    }

    @Test
    fun theThemeTellsTheLookToTheColours() {
        val seen = mutableListOf<Pair<Look, Color>>()
        compose.setContent {
            BabylogTheme(ThemeMode.LIGHT) { seen += LocalLook.current to actionColor(Action.WALK) }
            BabylogTheme(ThemeMode.DARK, redNight = true) { seen += LocalLook.current to actionColor(Action.WALK) }
            BabylogTheme(ThemeMode.DARK) { seen += LocalLook.current to actionColor(Action.WALK) }
            CompositionLocalProvider(LocalLook provides Look.DARK) { seen += LocalLook.current to actionColor(Action.SLEEP) }
        }
        compose.waitForIdle()
        assertEquals(
            listOf(
                Look.LIGHT to Palette.of(Action.WALK, Look.LIGHT),
                Look.RED_NIGHT to Palette.of(Action.WALK, Look.RED_NIGHT),
                Look.DARK to Palette.of(Action.WALK, Look.DARK),
                Look.DARK to Palette.of(Action.SLEEP, Look.DARK),
            ),
            seen.take(4),
        )
    }
}

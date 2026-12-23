package org.vetalguru.babylog.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** What the user is recording: each kind has its own colour on tiles, bars and the day's line. */
enum class Action { FEED, SLEEP, DIAPER, WALK, HEALTH, GROWTH }

/** The look the theme resolved to, for colours the colour scheme does not hold. */
val LocalLook = staticCompositionLocalOf { Look.LIGHT }

/**
 * Bright, distinct colours a day, softer ones for a dark screen, and in red
 * night only reds of different brightness, so there is no blue or green light.
 */
@Suppress("MagicNumber") // the colours are the definition
object Palette {
    val BRAND = Color(0xFF6C63FF)
    val BACKGROUND = Color(0xFFF7F5FF)

    private val light = mapOf(
        Action.FEED to Color(0xFFFF7A6B),
        Action.SLEEP to Color(0xFF6C63FF),
        Action.DIAPER to Color(0xFFFFB938),
        Action.WALK to Color(0xFF2BB673),
        Action.HEALTH to Color(0xFFF2546B),
        Action.GROWTH to Color(0xFF16A7B8),
    )
    private val dark = mapOf(
        Action.FEED to Color(0xFFFF9A8E),
        Action.SLEEP to Color(0xFF9C96FF),
        Action.DIAPER to Color(0xFFFFCB66),
        Action.WALK to Color(0xFF5CCB93),
        Action.HEALTH to Color(0xFFF57F91),
        Action.GROWTH to Color(0xFF4CC3D1),
    )
    private val red = mapOf(
        Action.FEED to Color(0xFFC04040),
        Action.SLEEP to Color(0xFF8C1D18),
        Action.DIAPER to Color(0xFFA83020),
        Action.WALK to Color(0xFF702010),
        Action.HEALTH to Color(0xFFD05050),
        Action.GROWTH to Color(0xFF902828),
    )

    fun of(action: Action, look: Look): Color = when (look) {
        Look.LIGHT -> light
        Look.DARK -> dark
        Look.RED_NIGHT -> red
    }.getValue(action)

    /** The colour of a record's type, for the kinds that have one. */
    fun actionOf(type: String): Action? = when (type) {
        "feeding", "pumping" -> Action.FEED
        "sleep" -> Action.SLEEP
        "diaper" -> Action.DIAPER
        "walk" -> Action.WALK
        "health", "medicine", "vaccine" -> Action.HEALTH
        "growth" -> Action.GROWTH
        else -> null
    }
}

/** The colour of [action] in the current look. */
@Composable
fun actionColor(action: Action): Color = Palette.of(action, LocalLook.current)

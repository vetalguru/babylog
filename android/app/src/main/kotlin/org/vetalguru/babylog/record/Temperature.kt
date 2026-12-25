package org.vetalguru.babylog.record

import java.util.Locale
import kotlin.math.roundToInt
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.vetalguru.babylog.model.Event

/**
 * Temperature measurements: a health record of kind "temperature" with
 * temperature_c, and the temperature written on an older health note
 * (fever with a number), so every reading the parents made counts.
 */
object Temperature {
    /** The kind of a health record that is only a measurement. */
    const val KIND = "temperature"

    /** Where a new measurement starts when there is none before it. */
    const val USUAL = 36.6

    const val MIN = 34.0
    const val MAX = 43.0

    /** Up to this it is the usual temperature. */
    const val NORMAL_MAX = 37.4

    /** From this it is a fever (for a baby under 3 months, a reason to call the doctor). */
    const val FEVER = 38.0

    enum class Level { NORMAL, RAISED, FEVER }

    data class Reading(val event: Event, val celsius: Double) {
        val at: Long get() = event.startedAt
    }

    fun of(e: Event): Double? {
        if (e.type != "health" || e.deleted) return null
        val p = e.payload as? JsonObject ?: return null
        return p["temperature_c"]?.jsonPrimitive?.doubleOrNull
    }

    /** True for a record that is only a measurement, not a symptom. */
    fun isMeasurement(e: Event): Boolean =
        e.type == "health" && (e.payload as? JsonObject)?.get("kind")?.jsonPrimitive?.contentOrNull == KIND

    /** Every reading among [events], oldest first. */
    fun readings(events: List<Event>): List<Reading> =
        events.mapNotNull { e -> of(e)?.let { Reading(e, it) } }.sortedWith(compareBy({ it.at }, { it.event.id }))

    fun level(celsius: Double): Level = when {
        celsius >= FEVER -> Level.FEVER
        celsius > NORMAL_MAX -> Level.RAISED
        else -> Level.NORMAL
    }

    /** [celsius] moved by [delta], to one decimal, within what can be recorded. */
    fun step(celsius: Double, delta: Double): Double = round1(celsius + delta).coerceIn(MIN, MAX)

    fun round1(celsius: Double): Double = (celsius * TENTHS).roundToInt() / TENTHS

    /** "36,6 °C" or "36.6 °C", as the language writes decimals. */
    fun text(celsius: Double, locale: Locale): String = String.format(locale, "%.1f °C", celsius)

    /** Typed text read as a temperature, with a comma or a point; null if it isn't one that can be recorded. */
    fun parse(text: String): Double? = text.trim().replace(',', '.').toDoubleOrNull()?.let(::round1)?.takeIf { it in MIN..MAX }

    private const val TENTHS = 10.0
}

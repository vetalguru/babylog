package org.vetalguru.babylog.record

import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.Test
import org.vetalguru.babylog.model.Event

/** Temperature measurements: levels, steps, typing, and which records hold one. */
class TemperatureTest {
    private var n = 0

    private fun ev(at: Long, payload: String, type: String = "health", deleted: Boolean = false) = Event(
        id = "00000000-0000-4000-8000-%012d".format(++n),
        childId = "c",
        type = type,
        startedAt = at,
        endedAt = at,
        payload = Json.parseToJsonElement(payload),
        deviceId = "d",
        updatedAt = at,
        deleted = deleted,
    )

    @Test
    fun theUsualTemperatureIsNormalAndAFeverStartsAt38() {
        assertEquals(Temperature.Level.NORMAL, Temperature.level(36.6))
        assertEquals(Temperature.Level.NORMAL, Temperature.level(37.4))
        assertEquals(Temperature.Level.RAISED, Temperature.level(37.5))
        assertEquals(Temperature.Level.RAISED, Temperature.level(37.9))
        assertEquals(Temperature.Level.FEVER, Temperature.level(38.0))
        assertEquals(Temperature.Level.NORMAL, Temperature.level(35.8), "a low reading is not a fever")
    }

    @Test
    fun stepsAreTenthsWithinWhatCanBeRecorded() {
        assertEquals(36.7, Temperature.step(36.6, 0.1))
        assertEquals(36.5, Temperature.step(36.6, -0.1))
        assertEquals(37.6, Temperature.step(36.6, 1.0))
        // Ten steps of 0.1 land on a round number, not 37.599999.
        assertEquals(37.6, (1..10).fold(36.6) { c, _ -> Temperature.step(c, 0.1) })
        assertEquals(Temperature.MAX, Temperature.step(42.8, 1.0))
        assertEquals(Temperature.MIN, Temperature.step(34.2, -1.0))
    }

    @Test
    fun typedTextTakesACommaOrAPoint() {
        assertEquals(37.2, Temperature.parse("37,2"))
        assertEquals(37.2, Temperature.parse(" 37.2 "))
        assertEquals(37.3, Temperature.parse("37.25"))
        assertNull(Temperature.parse("3"))
        assertNull(Temperature.parse("45"))
        assertNull(Temperature.parse("abc"))
    }

    @Test
    fun theTextFollowsTheLanguage() {
        assertEquals("36.6 °C", Temperature.text(36.6, Locale.UK))
        assertEquals("36,6 °C", Temperature.text(36.6, Locale.forLanguageTag("uk")))
        assertEquals("38,0 °C", Temperature.text(38.0, Locale.forLanguageTag("ru")))
    }

    @Test
    fun everyReadingCountsOldestFirstAndOnlyMeasurementsAreMeasurements() {
        val measured = ev(3_000, """{"kind":"temperature","temperature_c":36.6}""")
        val feverNote = ev(1_000, """{"kind":"fever","temperature_c":38.2,"note":"after the vaccine"}""")
        val rash = ev(2_000, """{"kind":"rash"}""")
        val deleted = ev(4_000, """{"kind":"temperature","temperature_c":39.0}""", deleted = true)
        val diaper = ev(5_000, """{"wet":true}""", type = "diaper")
        val r = Temperature.readings(listOf(measured, rash, deleted, feverNote, diaper))
        assertEquals(listOf(38.2, 36.6), r.map { it.celsius })
        assertEquals(listOf(1_000L, 3_000L), r.map { it.at })
        assertTrue(Temperature.isMeasurement(measured))
        assertFalse(Temperature.isMeasurement(feverNote))
        assertFalse(Temperature.isMeasurement(diaper))
    }
}

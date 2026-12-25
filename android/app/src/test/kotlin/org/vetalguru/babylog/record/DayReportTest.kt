package org.vetalguru.babylog.record

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.ZoneId
import java.util.Locale
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.vetalguru.babylog.model.Event

@RunWith(AndroidJUnit4::class)
class DayReportTest {
    private val kyiv = ZoneId.of("Europe/Kyiv")
    private val min = 60_000L
    private val h = 60 * min
    private val day = 1_797_976_800_000L // 2026-12-23 00:00 Kyiv
    private var n = 0

    private fun ev(type: String, start: Long, end: Long?, payload: String = "{}", deleted: Boolean = false) = Event(
        id = "00000000-0000-4000-8000-%012d".format(++n), childId = "c", type = type, startedAt = start, endedAt = end,
        payload = Json.parseToJsonElement(payload), deviceId = "d", updatedAt = start, deleted = deleted,
    )

    private val events = listOf(
        ev("sleep", day + 1 * h, day + 3 * h + 15 * min),
        ev("feeding", day + 4 * h, day + 4 * h + 20 * min, """{"kind":"breast","side":"left"}"""),
        ev("diaper", day + 5 * h, day + 5 * h, """{"wet":true,"dirty":true}"""),
        ev("feeding", day + 7 * h, day + 7 * h, """{"kind":"formula","amount_ml":120}"""),
        ev("health", day + 8 * h, day + 8 * h, """{"kind":"rash","temperature_c":37.6,"note":"cheeks"}"""),
        ev("growth", day + 9 * h, day + 9 * h, """{"weight_g":3450,"length_mm":525,"head_mm":350}"""),
        ev("vaccine", day + 9 * h + 30 * min, day + 9 * h + 30 * min, """{"name":"Hexaxim","dose":1}"""),
        ev("walk", day + 10 * h, null),
        ev("health", day + 6 * h + 30 * min, day + 6 * h + 30 * min, """{"kind":"temperature","temperature_c":36.6}"""),
        ev("health", day + 10 * h + 30 * min, day + 10 * h + 30 * min, """{"kind":"temperature","temperature_c":37.8}"""),
        ev("diaper", day + 6 * h, day + 6 * h, """{"wet":true,"dirty":false}""", deleted = true),
    )

    private fun report(): String {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        val range = DayRange(day, day + 24 * h)
        return DayReport.text(res, "Sofiia", range, events, Day.summary(events, range.start, range.end, day + 11 * h), kyiv, Locale.ENGLISH)
    }

    @Test
    fun english() {
        assertEquals(
            """
            Sofiia, 23 December 2026
            Feedings: 2
            Breast: 20 min
            Formula: 120 ml
            Sleep: 2 h 15 min
            Diapers: 1 (wet 1, dirty 1)
            Walks: 1 h 00 min
            Temperature: 06:30 36.6 °C, 10:30 37.8 °C (raised)

            Health:
            08:00 Rash, 37.6 °C, cheeks

            Records:
            01:00–03:15 Sleep, 2 h 15 min
            04:00–04:20 Feeding: Breast, left, 20 min
            05:00 Diaper: Wet and dirty
            06:30 Temperature: 36.6 °C, normal
            07:00 Feeding: Bottle, formula, 120 ml
            08:00 Health: Rash, 37.6 °C, cheeks
            09:00 Growth: 3450 g, 52.5 cm, head 35.0 cm
            09:30 Vaccine: Hexaxim, dose 1
            10:00–… Walk
            10:30 Temperature: 37.8 °C, raised
            """.trimIndent(),
            report(),
        )
    }

    @Test
    @Config(qualifiers = "uk")
    fun ukrainianWords() {
        val r = report()
        assertEquals("Годувань: 2", r.lines()[1])
        assertEquals("Підгузків: 1 (мокрих 1, брудних 1)", r.lines()[5])
        assertEquals("04:00–04:20 Годування: Груди, ліва, 20 хв", r.lines()[14])
        assertEquals("09:00 Зріст і вага: 3450 г, 52.5 см, голова 35.0 см", r.lines()[19])
        assertEquals("09:30 Щеплення: Hexaxim, доза 1", r.lines()[20])
        assertEquals("06:30 Температура: 36,6 °C, у нормі", r.lines()[16])
    }
}

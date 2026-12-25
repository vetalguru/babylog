package org.vetalguru.babylog.record

import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.Json
import org.junit.Test
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.ui.niceTop

/** The Charts tab's numbers: where it starts, how many days a bar is, and what a bar holds. */
class ChartsTest {
    private val utc = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 25)
    private val now = today.atTime(12, 0).toInstant(utc).toEpochMilli()
    private val day = 86_400_000L
    private var n = 0

    private fun ev(type: String, at: Long, payload: String, end: Long? = at) = Event(
        id = "00000000-0000-4000-8000-%012d".format(++n),
        childId = "c",
        type = type,
        startedAt = at,
        endedAt = end,
        payload = Json.parseToJsonElement(payload),
        deviceId = "d",
        updatedAt = at,
    )

    @Test
    fun theChartsStartAtTheLaterOfBirthAndTheFirstRecord() {
        val recorded = today.minusDays(2).atStartOfDay(utc).toInstant().toEpochMilli()
        assertEquals(today.minusDays(2), Charts.firstDay("2026-10-01", recorded, utc), "born earlier: the first record")
        assertEquals(LocalDate.of(2026, 12, 24), Charts.firstDay("2026-12-24", recorded, utc), "a record from before the birth date: from birth")
        assertEquals(today.minusDays(2), Charts.firstDay(null, recorded, utc))
        assertNull(Charts.firstDay("2026-10-01", null, utc), "nothing recorded")
    }

    @Test
    fun aPeriodNeverReachesBeforeTheFirstDay() {
        assertEquals(today.minusDays(6) to today, Charts.span(ChartPeriod.WEEK, now, utc, LocalDate.of(2026, 1, 1)))
        assertEquals(today.minusDays(1) to today, Charts.span(ChartPeriod.YEAR, now, utc, today.minusDays(1)))
        assertEquals(LocalDate.of(2026, 6, 1) to today, Charts.span(ChartPeriod.ALL, now, utc, LocalDate.of(2026, 6, 1)))
    }

    @Test
    fun aBarIsADayThenAWeekThenAMonth() {
        assertEquals(1, Charts.barDays(1))
        assertEquals(1, Charts.barDays(31))
        assertEquals(7, Charts.barDays(91))
        assertEquals(30, Charts.barDays(365))
        assertEquals(30, Charts.barDays(5 * 365))
    }

    @Test
    fun barsEndTodayAndTheFirstMayBeShorter() {
        val start = today.minusDays(9)
        val bars = Charts.bars(emptyList(), start, today, utc, now)
        assertEquals(10, bars.size)
        val weekly = Charts.bars(emptyList(), today.minusDays(39), today, utc, now)
        assertEquals(listOf(5, 7, 7, 7, 7, 7), weekly.map { it.days })
        assertEquals(today.minusDays(39), weekly.first().first)
        assertEquals(today.minusDays(6), weekly.last().first)
    }

    @Test
    fun aBarAddsUpItsDaysAndSleepOverMidnightIsSplit() {
        val events = listOf(
            ev("feeding", now - day, """{"kind":"formula","amount_ml":90}"""),
            ev("feeding", now, """{"kind":"bottle_breastmilk","amount_ml":60}"""),
            // Sleep from 22:00 yesterday to 02:00 today: 2 h on each day.
            ev("sleep", now - 14 * 3_600_000L, "{}", end = now - 10 * 3_600_000L),
            ev("diaper", now, """{"wet":true,"dirty":true}"""),
        )
        val bars = Charts.bars(events, today.minusDays(1), today, utc, now)
        assertEquals(listOf(1, 1), bars.map { it.summary.feedings })
        assertEquals(listOf(2 * 3_600_000L, 2 * 3_600_000L), bars.map { it.summary.sleepMs })
        assertEquals(listOf(90, 0), bars.map { it.summary.formulaMl })
        assertEquals(1, bars.last().summary.wet)
        assertEquals(1, bars.last().summary.dirty)
        assertEquals(0.5, Charts.Bar(today, 2, DaySummary()).perDay(1.0))
    }

    @Test
    fun weightsAndTemperaturesOfThePeriodOnly() {
        val growth = listOf(
            ev("growth", now - 40 * day, """{"weight_g":3400}"""),
            ev("growth", now - 3 * day, """{"length_mm":530}"""),
            ev("growth", now - day, """{"weight_g":4100}"""),
        )
        val from = now - 7 * day
        assertEquals(listOf(Charts.Point(now - day, 4100.0)), Charts.weights(growth, from, now + day))
        val readings = Temperature.readings(listOf(ev("health", now - 2 * day, """{"kind":"temperature","temperature_c":37.1}""")))
        assertEquals(listOf(37.1), Charts.temperatures(readings, from, now + day).map { it.value })
        assertEquals(emptyList(), Charts.temperatures(readings, now - day, now + day))
    }

    @Test
    fun theAxisTopIsARoundNumber() {
        assertEquals(1.0, niceTop(0.0))
        assertEquals(10.0, niceTop(8.3))
        assertEquals(20.0, niceTop(12.0))
        assertEquals(5.0, niceTop(4.5))
        assertEquals(2.0, niceTop(1.2))
    }
}

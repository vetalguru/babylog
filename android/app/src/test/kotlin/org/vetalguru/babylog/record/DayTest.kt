package org.vetalguru.babylog.record

import java.time.ZoneId
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import org.junit.Test
import org.vetalguru.babylog.model.Event

/** The same cases and numbers as server/web/test/model.test.mjs. */
class DayTest {
    private val kyiv = ZoneId.of("Europe/Kyiv")
    private val min = 60_000L
    private val h = 60 * min
    private val day = 1_797_976_800_000L // 2026-12-23T00:00 Kyiv = 2026-12-22T22:00:00Z
    private var n = 0

    private fun ev(type: String, start: Long, end: Long?, payload: String = "{}", deleted: Boolean = false) = Event(
        id = "00000000-0000-4000-8000-%012d".format(++n), childId = "c", type = type, startedAt = start, endedAt = end,
        payload = Json.parseToJsonElement(payload), deviceId = "d", updatedAt = start, deleted = deleted,
    )

    @Test
    fun dayStartIsKyivMidnight() {
        assertEquals(1_797_976_800_000L, java.time.Instant.parse("2026-12-22T22:00:00Z").toEpochMilli())
        assertEquals(DayRange(day, day + 24 * h), Day.of(day + 23 * h + 59 * min, kyiv))
        assertEquals(DayRange(day, day + 24 * h), Day.of(day, kyiv))
    }

    @Test
    fun weekIsSevenLocalDaysTodayLast() {
        val now = day + 12 * h
        val w = Day.week(now, kyiv)
        assertEquals((6 downTo 0).map { DayRange(day - it * 24 * h, day - it * 24 * h + 24 * h) }, w)
    }

    @Test
    fun weekSumsEachDayOnItsOwn() {
        val now = day + 12 * h
        val events = listOf(
            // A night's sleep across midnight counts on both days.
            ev("sleep", day - 2 * h, day + 6 * h),
            ev("feeding", day + h, day + h, """{"kind":"formula","amount_ml":120}"""),
            ev("diaper", day - 3 * 24 * h, day - 3 * 24 * h, """{"wet":true,"dirty":false}"""),
            // Eight days ago: outside the week.
            ev("diaper", day - 7 * 24 * h, day - 7 * 24 * h, """{"wet":true,"dirty":false}"""),
        )
        val w = Day.weekSummary(events, now, kyiv).map { it.second }
        assertEquals(7, w.size)
        assertEquals(6 * h, w[6].sleepMs)
        assertEquals(2 * h, w[5].sleepMs)
        assertEquals(1, w[6].feedings)
        assertEquals(1, w[3].diapers)
        assertEquals(1, w.sumOf { it.diapers })
    }

    @Test
    fun weeksAreBlocksOfSevenDaysTodayLast() {
        val now = day + 12 * h
        val w = Day.weeks(now, kyiv)
        assertEquals(Day.WEEKS, w.size)
        assertEquals(DayRange(day - 6 * 24 * h, day + 24 * h), w.last(), "the last block ends with today")
        assertEquals(DayRange(day - 13 * 24 * h, day - 6 * 24 * h), w[w.size - 2])
        for (i in 1 until w.size) assertEquals(w[i - 1].end, w[i].start, "blocks touch")
        assertEquals(DayRange(day - 55 * 24 * h, day - 48 * 24 * h), w.first())
    }

    @Test
    fun weeksAddUpTheirDays() {
        val now = day + 12 * h
        val events = listOf(
            // A sleep across the boundary between two blocks counts on both, day by day.
            ev("sleep", day - 6 * 24 * h - 2 * h, day - 6 * 24 * h + 6 * h),
            ev("feeding", day + h, day + h, """{"kind":"formula","amount_ml":120}"""),
            ev("feeding", day - 2 * 24 * h, day - 2 * 24 * h, """{"kind":"formula","amount_ml":60}"""),
            ev("diaper", day - 20 * 24 * h, day - 20 * 24 * h, """{"wet":true,"dirty":false}"""),
            // Before the eight weeks.
            ev("diaper", day - 60 * 24 * h, day - 60 * 24 * h, """{"wet":true,"dirty":false}"""),
        )
        val w = Day.weeksSummary(events, now, kyiv).map { it.second }
        assertEquals(6 * h, w[7].sleepMs)
        assertEquals(2 * h, w[6].sleepMs)
        assertEquals(2, w[7].feedings)
        assertEquals(180, w[7].formulaMl)
        assertEquals(1, w.sumOf { it.diapers })
        assertEquals(1, w[5].diapers)
    }

    @Test
    fun summariesAddUp() {
        val a = DaySummary(feedings = 1, sleepMs = 2, diapers = 3, wet = 1, health = 1, pumpedMl = 40)
        assertEquals(DaySummary(feedings = 2, sleepMs = 4, diapers = 6, wet = 2, health = 2, pumpedMl = 80), a + a)
    }

    @Test
    fun weekAcrossTheClockChangeHasOne25HourDay() {
        val now = java.time.Instant.parse("2026-10-27T10:00:00Z").toEpochMilli()
        val lengths = Day.week(now, kyiv).map { it.end - it.start }
        assertEquals(1, lengths.count { it == 25 * h })
        assertEquals(6, lengths.count { it == 24 * h })
    }

    @Test
    fun summerTimeDayHas23Hours() {
        val noon = java.time.Instant.parse("2027-03-28T12:00:00Z").toEpochMilli()
        assertEquals(
            DayRange(
                java.time.Instant.parse("2027-03-27T22:00:00Z").toEpochMilli(),
                java.time.Instant.parse("2027-03-28T21:00:00Z").toEpochMilli(),
            ),
            Day.of(noon, kyiv),
        )
    }

    @Test
    fun summaryOfADay() {
        val from = day
        val to = day + 24 * h
        val now = day + 20 * h
        val evs = listOf(
            ev("sleep", day - 2 * h, day + 2 * h + 30 * min),
            ev("feeding", day + 3 * h, day + 3 * h + 12 * min, """{"kind":"breast","side":"left"}"""),
            ev("feeding", day + 6 * h, day + 6 * h + 5 * min, """{"kind":"formula","amount_ml":120}"""),
            ev("feeding", day + 9 * h, day + 9 * h, """{"kind":"bottle_breastmilk","amount_ml":90}"""),
            ev("feeding", day + 12 * h, day + 12 * h + 15 * min, """{"kind":"solid"}"""),
            ev("feeding", day + 19 * h + 40 * min, null, """{"kind":"breast","side":"right"}"""),
            ev("sleep", day + 13 * h, day + 14 * h + 45 * min),
            ev("walk", day + 15 * h, day + 16 * h + 10 * min),
            ev("diaper", day + 4 * h, day + 4 * h, """{"wet":true,"dirty":false}"""),
            ev("diaper", day + 8 * h, day + 8 * h, """{"wet":true,"dirty":true}"""),
            ev("diaper", day + 11 * h, day + 11 * h, """{"wet":false,"dirty":true,"color":"yellow"}"""),
            ev("health", day + 10 * h, day + 10 * h, """{"kind":"rash","note":"cheeks"}"""),
            ev("feeding", day + 5 * h, day + 5 * h, """{"kind":"formula","amount_ml":60}""", deleted = true),
            ev("diaper", day - 1 * h, day - 1 * h, """{"wet":true,"dirty":false}"""),
            ev("diaper", to, to, """{"wet":true,"dirty":false}"""),
        )
        assertEquals(
            DaySummary(
                feedings = 5,
                breastMs = 12 * min + 20 * min,
                breastMilkMl = 90,
                formulaMl = 120,
                sleepMs = 2 * h + 30 * min + 1 * h + 45 * min,
                walkMs = 1 * h + 10 * min,
                diapers = 3,
                wet = 2,
                dirty = 2,
                health = 1,
            ),
            Day.summary(evs, from, to, now),
        )
    }

    @Test
    fun pumpedMilkAddsUpWithinTheDay() {
        val evs = listOf(
            ev("pumping", day + h, day + h, """{"amount_ml":90}"""),
            ev("pumping", day + 2 * h, day + 2 * h, """{"amount_ml":60,"side":"left"}"""),
            ev("pumping", day - h, day - h, """{"amount_ml":500}"""),
        )
        val s = Day.summary(evs, day, day + 24 * h, day + 3 * h)
        assertEquals(150, s.pumpedMl)
        assertEquals(0, s.feedings, "pumping is not a feeding")
    }

    @Test
    fun whatTouchesTheDay() {
        val from = day
        val to = day + 24 * h
        assertEquals(true, Day.touches(ev("sleep", day - 2 * h, day + 1 * h), from, to))
        assertEquals(false, Day.touches(ev("sleep", day - 2 * h, day), from, to))
        assertEquals(true, Day.touches(ev("diaper", day, day, """{"wet":true,"dirty":false}"""), from, to))
        assertEquals(false, Day.touches(ev("diaper", to, to, """{"wet":true,"dirty":false}"""), from, to))
        assertEquals(true, Day.touches(ev("walk", day - 5 * h, null), from, to))
        assertEquals(false, Day.touches(ev("walk", to, null), from, to))
    }
}

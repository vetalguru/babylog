package org.vetalguru.babylog.record

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.Test
import org.vetalguru.babylog.model.Event

class ChartPeriodTest {
    private val kyiv = ZoneId.of("Europe/Kyiv")
    private val now = LocalDate.of(2026, 12, 23).atTime(12, 0).atZone(kyiv).toInstant().toEpochMilli()
    private fun day(ms: Long) = Instant.ofEpochMilli(ms).atZone(kyiv).toLocalDate()

    @Test
    fun rowsAndTheirLengthForEachPeriod() {
        val expected = mapOf(
            ChartPeriod.WEEK to (7 to 1),
            ChartPeriod.WEEKS_4 to (4 to 7),
            ChartPeriod.WEEKS_8 to (8 to 7),
            ChartPeriod.MONTHS_3 to (13 to 7),
            ChartPeriod.MONTHS_6 to (13 to 14),
            ChartPeriod.YEAR to (13 to 28),
        )
        for ((p, rowsAndSize) in expected) {
            val b = Chart.blocks(p, now, kyiv, null)
            assertEquals(rowsAndSize.first, b.size, "$p rows")
            assertTrue(b.all { it.second == rowsAndSize.second }, "$p block length")
            assertEquals(p.days, b.sumOf { it.second }, "$p covers its days")
            // The last block ends with today, and blocks follow one another.
            assertEquals(LocalDate.of(2026, 12, 24), day(b.last().first.end))
            for ((x, y) in b.zipWithNext()) assertEquals(x.first.end, y.first.start)
        }
    }

    @Test
    fun theWholeHistoryStartsAtTheFirstDay() {
        val born = LocalDate.of(2026, 10, 1) // 84 days to 23 Dec
        val b = Chart.blocks(ChartPeriod.ALL, now, kyiv, born)
        assertEquals(84, b.sumOf { it.second })
        assertEquals(12, b.size)
        assertEquals(born, day(b.first().first.start))
        // A short history is one row a day; none at all is just today.
        assertEquals(5, Chart.blocks(ChartPeriod.ALL, now, kyiv, LocalDate.of(2026, 12, 19)).size)
        assertEquals(listOf(1), Chart.blocks(ChartPeriod.ALL, now, kyiv, null).map { it.second })
        assertEquals(listOf(1), Chart.blocks(ChartPeriod.ALL, now, kyiv, LocalDate.of(2027, 1, 1)).map { it.second }, "future birth date")
        // A long one still fits in the rows, the first one shorter.
        val long = Chart.blocks(ChartPeriod.ALL, now, kyiv, LocalDate.of(2025, 1, 1))
        assertTrue(long.size <= Chart.MAX_ROWS)
        assertEquals(LocalDate.of(2025, 1, 1), day(long.first().first.start))
    }

    @Test
    fun summariesAddUpTheDaysOfEachBlock() {
        var n = 0
        fun sleep(startDay: LocalDate, hours: Long): Event {
            val s = startDay.atTime(20, 0).atZone(kyiv).toInstant().toEpochMilli()
            return Event(
                id = "00000000-0000-4000-8000-%012d".format(++n),
                childId = "c",
                type = "sleep",
                startedAt = s,
                endedAt = s + hours * 3_600_000,
                payload = Json.parseToJsonElement("{}"),
                deviceId = "d",
                updatedAt = s,
            )
        }
        val events = (0 until 7).map { sleep(LocalDate.of(2026, 12, 16).plusDays(it.toLong()), 10) }
        val w = Chart.summaries(events, ChartPeriod.WEEKS_4, now, kyiv, null)
        assertEquals(4, w.size)
        // The last week holds the nights of 17 to 22 Dec whole, 16 Dec's after midnight and 23 Dec's none yet:
        // 6 x 10 h + 6 h, the night of 16 to 17 split at midnight.
        assertEquals((6 * 10 + 6) * 3_600_000L, w.last().summary.sleepMs)
        assertEquals(4 * 3_600_000L, w[2].summary.sleepMs)
    }

    @Test
    fun periodNamesAndTheFirstDay() {
        assertEquals(ChartPeriod.YEAR, ChartPeriod.of("YEAR"))
        assertEquals(ChartPeriod.WEEKS_8, ChartPeriod.of(null))
        assertEquals(ChartPeriod.WEEKS_8, ChartPeriod.of("FORTNIGHT"))
        assertNull(ChartPeriod.ALL.days)
        assertEquals(LocalDate.of(2026, 10, 1), Chart.firstDay("2026-10-01", emptyList(), kyiv))
        assertNull(Chart.firstDay(null, emptyList(), kyiv))
        assertNull(Chart.firstDay("1 Oct", emptyList(), kyiv))
    }
}

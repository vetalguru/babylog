package org.vetalguru.babylog.ui

import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertEquals
import org.junit.Test

class DiaryTest {
    private val kyiv = ZoneId.of("Europe/Kyiv")
    private fun at(y: Int, m: Int, d: Int, h: Int = 12) = LocalDate.of(y, m, d).atTime(h, 0).atZone(kyiv).toInstant().toEpochMilli()
    private fun midnight(y: Int, m: Int, d: Int) = LocalDate.of(y, m, d).atStartOfDay(kyiv).toInstant().toEpochMilli()

    @Test
    fun daysBackAreCalendarDays() {
        val now = at(2026, 12, 23, 1)
        assertEquals(midnight(2026, 12, 23), diaryRange(0, now, kyiv).start)
        assertEquals(midnight(2026, 12, 22), diaryRange(1, now, kyiv).start)
        assertEquals(midnight(2026, 12, 23), diaryRange(1, now, kyiv).end)
    }

    @Test
    fun aDayWithAClockChangeIsItsRealLength() {
        // 25 October 2026: the clocks go back in Kyiv, the day has 25 hours.
        val now = at(2026, 10, 27)
        val d = diaryRange(2, now, kyiv)
        assertEquals(midnight(2026, 10, 25), d.start)
        assertEquals(25 * 3_600_000L, d.end - d.start)
        assertEquals(midnight(2026, 10, 24), diaryRange(3, now, kyiv).start)
    }
}

package org.vetalguru.babylog.record

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.Test
import org.vetalguru.babylog.model.Event

class DayBarTest {
    private val h = 3_600_000L
    private val from = 1_797_984_000_000L // a midnight
    private val to = from + 24 * h
    private var n = 0

    private fun ev(type: String, start: Long, end: Long?, deleted: Boolean = false) = Event(
        id = "00000000-0000-4000-8000-%012d".format(++n),
        childId = "c",
        type = type,
        startedAt = start,
        endedAt = end,
        payload = Json.parseToJsonElement("{}"),
        deviceId = "d",
        updatedAt = start,
        deleted = deleted,
    )

    @Test
    fun stretchesAndMarksAsSharesOfTheDay() {
        val parts = DayBar.parts(
            listOf(
                ev("diaper", from + 6 * h, from + 6 * h),
                ev("sleep", from - 2 * h, from + 6 * h), // the night: from midnight
                ev("walk", from + 12 * h, from + 13 * h),
                ev("feeding", from + 18 * h, null), // a breast feeding still running
                ev("growth", from + 9 * h, from + 9 * h),
                ev("note", from + 10 * h, from + 10 * h), // no colour: left out
                ev("sleep", from + 14 * h, from + 15 * h, deleted = true),
                ev("sleep", from - 5 * h, from - 4 * h), // yesterday
            ),
            from,
            to,
            now = from + 20 * h,
        )
        assertEquals(DayBar.Kind.SLEEP, parts.first().kind, "sleep first, under the marks")
        assertEquals(DayBar.Part(DayBar.Kind.SLEEP, 0f, 0.25f), parts[0])
        val byKind = parts.associateBy { it.kind }
        assertEquals(0.5f, byKind.getValue(DayBar.Kind.WALK).from, 1e-6f)
        assertEquals(13f / 24, byKind.getValue(DayBar.Kind.WALK).to, 1e-6f)
        assertEquals(0.75f, byKind.getValue(DayBar.Kind.FEED).from, 1e-6f)
        assertEquals(20f / 24, byKind.getValue(DayBar.Kind.FEED).to, 1e-6f, "running: up to now")
        val diaper = byKind.getValue(DayBar.Kind.DIAPER)
        assertEquals(DayBar.MARK, diaper.to - diaper.from, 1e-6f, "a moment is a mark")
        assertEquals(5, parts.size)
    }

    @Test
    fun aMarkAtMidnightStaysInsideTheStrip() {
        val p = DayBar.parts(listOf(ev("diaper", to - 1, to - 1)), from, to, to - 1).single()
        assertTrue(p.to <= 1f)
        assertEquals(DayBar.MARK, p.to - p.from, 1e-6f)
        assertEquals(emptyList(), DayBar.parts(listOf(ev("diaper", from, from)), from, from, from))
    }

    @Test
    fun nowOnTheStrip() {
        assertEquals(0.5f, DayBar.nowAt(from, to, from + 12 * h)!!, 1e-6f)
        assertNull(DayBar.nowAt(from, to, to))
        assertNull(DayBar.nowAt(from, to, from - 1))
    }
}

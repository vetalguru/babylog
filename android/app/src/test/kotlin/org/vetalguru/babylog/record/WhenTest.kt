package org.vetalguru.babylog.record

import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.JsonObject
import org.junit.Test
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.ui.draftOf

/** Dates and times of records entered by hand: pickers, the start offered, what can't be saved, overlaps. */
class WhenTest {
    private val kyiv = ZoneId.of("Europe/Kyiv")
    private val min = 60_000L
    private val t18 = 1_797_955_200_000L // 2026-12-22 18:00 Kyiv

    private fun ev(id: String, type: String, start: Long, end: Long?, deleted: Boolean = false) = Event(id = id, childId = "c", type = type, startedAt = start, endedAt = end, payload = JsonObject(emptyMap()), deviceId = "d", updatedAt = 0, deleted = deleted)

    @Test
    fun aPickedDateKeepsTheTimeAndAPickedTimeKeepsTheDay() {
        assertEquals(t18 - 86_400_000L, When.withDate(t18, kyiv, LocalDate.of(2026, 12, 21)))
        assertEquals(t18 + 5 * 60 * min + 30 * min, When.withTime(t18, kyiv, LocalTime.of(23, 30)))
        assertEquals(LocalDate.of(2026, 12, 22), When.date(t18, kyiv))
        assertEquals("Dec 22, 2026", When.dateText(t18, kyiv, java.util.Locale.US))
    }

    @Test
    fun aNewRecordStartsAtThisTimeOfDayOnThePickedDay() {
        assertEquals(t18 - 20 * min, When.start(LocalDate.of(2026, 12, 22), t18, kyiv, 20 * min), "today: now, minus the minutes ago")
        assertEquals(t18 - 3 * 86_400_000L, When.start(LocalDate.of(2026, 12, 19), t18, kyiv), "a past day: the same time of day")
        assertEquals(t18, When.start(LocalDate.of(2026, 12, 25), t18, kyiv), "never in the future")
    }

    @Test
    fun anEndBeforeTheStartAndAFutureTimeCantBeSaved() {
        assertNull(When.problem(t18, t18 + min, t18 + min))
        assertNull(When.problem(t18, null, t18), "a running timer")
        assertEquals(When.Problem.END_BEFORE_START, When.problem(t18, t18 - 1, t18 + min))
        assertEquals(When.Problem.IN_FUTURE, When.problem(t18, t18 + 2 * min, t18 + min))
        assertEquals(When.Problem.IN_FUTURE, When.problem(t18 + 2 * min, null, t18 + min))
    }

    @Test
    fun overlapsAreOfTheSameKindOnly() {
        val others = listOf(
            ev("a", "sleep", t18, t18 + 60 * min),
            ev("b", "walk", t18, t18 + 60 * min),
            ev("c", "sleep", t18 + 30 * min, t18 + 40 * min, deleted = true),
            ev("d", "sleep", t18 + 120 * min, null),
        )
        assertEquals(listOf("a"), When.overlaps("sleep", null, t18 + 30 * min, t18 + 90 * min, others, t18 + 200 * min).map { it.id })
        assertEquals(emptyList(), When.overlaps("sleep", "a", t18 + 30 * min, t18 + 90 * min, others, t18 + 200 * min), "not with itself")
        assertEquals(listOf("d"), When.overlaps("sleep", null, t18 + 150 * min, t18 + 160 * min, others, t18 + 200 * min).map { it.id }, "a running one")
        assertEquals(emptyList(), When.overlaps("sleep", null, t18 + 60 * min, t18 + 60 * min, others, t18 + 200 * min), "touching is fine")
    }

    @Test
    fun aDraftTimerEndsByNow() {
        val sleep = draftOf("sleep", "c", t18, t18)!!
        assertEquals(t18 - 60 * min, sleep.startedAt)
        assertEquals(t18, sleep.endedAt)
        val earlier = draftOf("breast", "c", t18 - 120 * min, t18)!!
        assertEquals(t18 - 120 * min to t18 - 105 * min, earlier.startedAt to earlier.endedAt)
        val diaper = draftOf("diaper", "c", t18, t18)!!
        assertEquals(t18 to t18, diaper.startedAt to diaper.endedAt)
        assertNull(draftOf("growth", "c", t18, t18), "growth has its own dialog")
    }
}

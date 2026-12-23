package org.vetalguru.babylog.record

import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.Json
import org.junit.Test
import org.vetalguru.babylog.model.Event

class BreastSideTest {
    private fun ev(n: Int, at: Long, payload: String, deleted: Boolean = false) = Event(
        id = "00000000-0000-4000-8000-%012d".format(n),
        childId = "c",
        type = "feeding",
        startedAt = at,
        endedAt = at + 600_000,
        payload = Json.parseToJsonElement(payload),
        deviceId = "d",
        updatedAt = at,
        deleted = deleted,
    )

    private val left = """{"kind":"breast","side":"left"}"""
    private val right = """{"kind":"breast","side":"right"}"""

    @Test
    fun theOtherSideThanLastTime() {
        assertEquals("right", BreastSide.next(listOf(ev(1, 100, right), ev(2, 200, left))))
        assertEquals("left", BreastSide.next(listOf(ev(1, 200, right), ev(2, 100, left))))
    }

    @Test
    fun bottlesAndDeletedFeedingsDoNotCount() {
        val bottle = ev(3, 300, """{"kind":"formula","amount_ml":120}""")
        val gone = ev(4, 400, right, deleted = true)
        assertEquals("right", BreastSide.next(listOf(ev(1, 100, left), bottle, gone)))
    }

    @Test
    fun noAnswerWithoutABreastFeedingOrAfterBoth() {
        assertNull(BreastSide.next(emptyList()))
        assertNull(BreastSide.next(listOf(ev(1, 100, """{"kind":"solid"}"""))))
        assertNull(BreastSide.next(listOf(ev(1, 100, left), ev(2, 200, """{"kind":"breast","side":"both"}"""))))
    }

    @Test
    fun aTieGoesToTheLargerId() {
        assertEquals("left", BreastSide.next(listOf(ev(2, 100, right), ev(1, 100, left))))
    }
}

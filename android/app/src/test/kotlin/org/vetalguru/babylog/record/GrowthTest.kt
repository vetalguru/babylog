package org.vetalguru.babylog.record

import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.Test
import org.vetalguru.babylog.model.Event

class GrowthTest {
    private fun ev(n: Int, at: Long, payload: String, type: String = "growth", deleted: Boolean = false) = Event(
        id = "00000000-0000-4000-8000-%012d".format(n),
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
    fun eachValueComesFromItsLatestRecord() {
        val g = Growth.latest(
            listOf(
                ev(1, 300, """{"weight_g":3600}"""),
                ev(2, 100, """{"weight_g":3450,"length_mm":525,"head_mm":350}"""),
                ev(3, 200, """{"head_mm":355}"""),
                ev(4, 400, """{"weight_g":9999}""", deleted = true),
                ev(5, 500, """{"kind":"rash"}""", type = "health"),
            ),
        )
        assertEquals(LatestGrowth(Measured(300, 3600), Measured(100, 525), Measured(200, 355)), g)
    }

    @Test
    fun aTieGoesToTheLargerId() {
        val g = Growth.latest(listOf(ev(2, 100, """{"weight_g":3500}"""), ev(1, 100, """{"weight_g":3400}""")))
        assertEquals(Measured(100, 3500), g.weightG)
    }

    @Test
    fun noGrowthRecordsIsEmpty() {
        assertTrue(Growth.latest(emptyList()).isEmpty)
        assertTrue(Growth.latest(listOf(ev(1, 1, "{}", type = "sleep"))).isEmpty)
    }
}

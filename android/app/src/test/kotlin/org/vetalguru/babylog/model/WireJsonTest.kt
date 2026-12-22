package org.vetalguru.babylog.model

import kotlin.test.assertEquals
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.junit.Test

class WireJsonTest {
    @Test
    fun encodesAnEventAsTheServerExpects() {
        val e = Event(
            id = "0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f",
            childId = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f",
            type = "feeding",
            startedAt = 1_797_966_000_000L,
            payload = buildJsonObject {
                put("kind", JsonPrimitive("formula"))
                put("amount_ml", JsonPrimitive(120))
            },
            deviceId = "s26",
            updatedAt = 1_797_969_600_000L,
        )
        // A running timer has no ended_at; read-only fields are not sent.
        assertEquals(
            """{"id":"0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f","child_id":"5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f",""" +
                """"type":"feeding","started_at":1797966000000,"payload":{"kind":"formula","amount_ml":120},""" +
                """"device_id":"s26","updated_at":1797969600000,"deleted":false}""",
            WireJson.encodeToString(Event.serializer(), e),
        )
    }

    @Test
    fun decodesTheServersEvent() {
        val json = """{"id":"0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f","child_id":"5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f",""" +
            """"type":"feeding","started_at":1797966000000,"ended_at":1797967200000,"payload":{"kind":"breast","side":"left"},""" +
            """"device_id":"s22","updated_at":1797969660000,"deleted":false,"author_user_id":2,"server_seq":3}"""
        val e = WireJson.decodeFromString(Event.serializer(), json)
        assertEquals(1_797_967_200_000L, e.endedAt)
        assertEquals(2L, e.authorUserId)
        assertEquals(3L, e.serverSeq)
        assertEquals("""{"kind":"breast","side":"left"}""", e.payload.toString())
    }

    @Test
    fun encodesAChild() {
        val c = Child(
            id = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f",
            name = "Малыш",
            birthDate = "2026-11-30",
            deviceId = "s26",
            updatedAt = 1_797_969_600_000L,
        )
        assertEquals(
            """{"id":"5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f","name":"Малыш","birth_date":"2026-11-30",""" +
                """"device_id":"s26","updated_at":1797969600000,"deleted":false}""",
            WireJson.encodeToString(Child.serializer(), c),
        )
    }

    @Test
    fun prefixKeepsAWholePayloadError() {
        assertEquals(FieldError("payload", "must be a JSON object"), FieldError("", "must be a JSON object").prefix("payload"))
        assertEquals(FieldError("events[3].payload.amount_ml", "x"), FieldError("payload.amount_ml", "x").prefix("events[3]"))
    }
}

package org.vetalguru.babylog.net

import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Test
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.Photo

class ApiClientTest {
    private val server = FakeServer()
    private val api = ApiClient(server.url, token = { "tok-123" })

    @After fun stop() = server.close()

    @Test
    fun version() = runTest {
        server.answer(200, """{"version":"0.1.0","commit":"abc1234","api":"v1"}""")
        assertEquals(VersionInfo("0.1.0", "abc1234", "v1"), api.version())
        assertEquals(FakeServer.Request("GET", "/api/version", null, null, ""), server.requests.single())
    }

    @Test
    fun loginSendsNoTokenAndParsesTheUser() = runTest {
        server.answer(200, """{"token":"t","user":{"id":1,"login":"vetal","display_name":"Віталій","household_id":1}}""")
        val res = api.login("vetal", "correct-horse", "Galaxy S26 Ultra")
        assertEquals(LoginResponse("t", User(1, "vetal", "Віталій", 1)), res)
        assertEquals(
            FakeServer.Request(
                "POST",
                "/api/v1/auth/login",
                null,
                "application/json",
                """{"login":"vetal","password":"correct-horse","device_name":"Galaxy S26 Ultra"}""",
            ),
            server.requests.single(),
        )
    }

    @Test
    fun wrongPasswordIsA401WithTheServersBody() = runTest {
        server.answer(401, """{"error":"unauthorized","message":"wrong login or password"}""")
        val ex = assertFailsWith<ApiException> { api.login("vetal", "x", "phone") }
        assertEquals(401, ex.status)
        assertEquals(ApiErrorBody("unauthorized", null, "wrong login or password"), ex.body)
        assertEquals("HTTP 401 unauthorized: wrong login or password", ex.message)
    }

    @Test
    fun syncSendsTheTokenAndTheRecords() = runTest {
        server.answer(
            200,
            """{"cursor":2,"more":false,"children":[{"id":"5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f","name":"A","device_id":"s26","updated_at":1797969600000,"deleted":false,"server_seq":1}],""" +
                """"events":[{"id":"0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f","child_id":"5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f","type":"sleep","started_at":1797966000000,"ended_at":null,"payload":{},"device_id":"s26","updated_at":1797969600000,"deleted":false,"author_user_id":1,"server_seq":2}]}""",
        )
        val e = Event(
            id = "0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f",
            childId = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f",
            type = "sleep",
            startedAt = 1_797_966_000_000L,
            payload = Json.parseToJsonElement("{}"),
            deviceId = "s26",
            updatedAt = 1_797_969_600_000L,
        )
        val c = Child(id = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f", name = "A", deviceId = "s26", updatedAt = 1_797_969_600_000L)
        val res = api.sync(SyncRequest(0, listOf(c), listOf(e)))
        assertEquals(SyncResponse(2, false, listOf(c.copy(serverSeq = 1)), listOf(e.copy(authorUserId = 1, serverSeq = 2))), res)
        val req = server.requests.single()
        assertEquals("Bearer tok-123", req.auth)
        assertEquals(
            """{"since":0,"children":[{"id":"5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f","name":"A","device_id":"s26","updated_at":1797969600000,"deleted":false}],""" +
                """"events":[{"id":"0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f","child_id":"5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f","type":"sleep","started_at":1797966000000,"payload":{},"device_id":"s26","updated_at":1797969600000,"deleted":false}],"contacts":[],"photos":[]}""",
            req.body,
        )
    }

    @Test
    fun syncCarriesContacts() = runTest {
        val k = Contact(
            id = "7c3e9a51-2b4d-4f6a-9e8c-1d2f3a4b5c6d",
            name = "Др. Олена",
            role = "pediatrician",
            phone = "+380441234567",
            telegram = "dr_olena",
            deviceId = "s26",
            updatedAt = 1_797_969_600_000L,
        )
        server.answer(
            200,
            """{"cursor":1,"more":false,"children":[],"events":[],"contacts":[{"id":"7c3e9a51-2b4d-4f6a-9e8c-1d2f3a4b5c6d",""" +
                """"name":"Др. Олена","role":"pediatrician","phone":"+380441234567","telegram":"dr_olena","device_id":"s26",""" +
                """"updated_at":1797969600000,"deleted":false,"server_seq":1}]}""",
        )
        val res = api.sync(SyncRequest(0, emptyList(), emptyList(), listOf(k)))
        assertEquals(listOf(k.copy(serverSeq = 1)), res.contacts)
        assertEquals(
            """{"since":0,"children":[],"events":[],"contacts":[{"id":"7c3e9a51-2b4d-4f6a-9e8c-1d2f3a4b5c6d",""" +
                """"name":"Др. Олена","role":"pediatrician","phone":"+380441234567","telegram":"dr_olena","device_id":"s26",""" +
                """"updated_at":1797969600000,"deleted":false}],"photos":[]}""",
            server.requests.single().body,
        )
    }

    @Test
    fun syncReadsPhotos() = runTest {
        server.answer(
            200,
            """{"cursor":1,"more":false,"children":[],"events":[],"contacts":[],"photos":[{"id":"5d1f6c2a-8b3e-4a7f-9c0d-2e4f6a8b0c1d",""" +
                """"event_id":"0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f","taken_at":1797966000000,"problem":true,"note":"rash",""" +
                """"sha256":"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad","size":3,"device_id":"s22",""" +
                """"updated_at":1797969600000,"deleted":false,"uploaded":true,"server_seq":1}]}""",
        )
        val res = api.sync(SyncRequest(0, emptyList(), emptyList()))
        assertEquals(
            listOf(
                Photo(
                    id = "5d1f6c2a-8b3e-4a7f-9c0d-2e4f6a8b0c1d", eventId = "0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f",
                    takenAt = 1_797_966_000_000L, problem = true, note = "rash",
                    sha256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", size = 3,
                    deviceId = "s22", updatedAt = 1_797_969_600_000L, uploaded = true, serverSeq = 1,
                ),
            ),
            res.photos,
        )
    }

    @Test
    fun syncSendsPhotos() = runTest {
        val p = Photo(
            id = "5d1f6c2a-8b3e-4a7f-9c0d-2e4f6a8b0c1d", eventId = "0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f",
            takenAt = 1_797_966_000_000L, problem = true, note = "rash",
            sha256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", size = 3,
            deviceId = "s22", updatedAt = 1_797_969_600_000L, uploaded = false,
        )
        server.answer(200, """{"cursor":0,"more":false,"children":[],"events":[],"contacts":[],"photos":[]}""")
        api.sync(SyncRequest(0, emptyList(), emptyList(), emptyList(), listOf(p)))
        assertEquals(
            """{"since":0,"children":[],"events":[],"contacts":[],"photos":[{"id":"5d1f6c2a-8b3e-4a7f-9c0d-2e4f6a8b0c1d",""" +
                """"event_id":"0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f","taken_at":1797966000000,"problem":true,"note":"rash",""" +
                """"sha256":"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad","size":3,"device_id":"s22",""" +
                """"updated_at":1797969600000,"deleted":false,"uploaded":false}]}""",
            server.requests.single().body,
        )
    }

    @Test
    fun uploadsAndDownloadsAPhotoFile() = runTest {
        val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3)
        server.answerBytes(204, ByteArray(0))
        server.answerBytes(200, jpeg)
        api.putPhotoFile("5d1f6c2a-8b3e-4a7f-9c0d-2e4f6a8b0c1d", jpeg)
        val got = api.getPhotoFile("5d1f6c2a-8b3e-4a7f-9c0d-2e4f6a8b0c1d")
        assertEquals(jpeg.toList(), got.toList())
        val (put, get) = server.requests
        assertEquals(
            listOf("PUT", "/api/v1/photos/5d1f6c2a-8b3e-4a7f-9c0d-2e4f6a8b0c1d/file", "Bearer tok-123", "image/jpeg"),
            listOf(put.method, put.path, put.auth, put.contentType),
        )
        assertEquals(jpeg.toList(), put.bytes.toList())
        assertEquals(
            listOf("GET", "/api/v1/photos/5d1f6c2a-8b3e-4a7f-9c0d-2e4f6a8b0c1d/file", "Bearer tok-123", 0),
            listOf(get.method, get.path, get.auth, get.bytes.size),
        )
    }

    @Test
    fun aRefusedUploadIsAnApiException() = runTest {
        server.answer(422, """{"error":"invalid_field","field":"file","message":"must match the photo's size and sha256"}""")
        val ex = assertFailsWith<ApiException> { api.putPhotoFile("5d1f6c2a-8b3e-4a7f-9c0d-2e4f6a8b0c1d", byteArrayOf(1)) }
        assertEquals(422, ex.status)
        assertEquals(ApiErrorBody("invalid_field", "file", "must match the photo's size and sha256"), ex.body)
    }

    @Test
    fun refusedRecordNamesTheField() = runTest {
        server.answer(422, """{"error":"invalid_field","field":"events[0].payload.amount_ml","message":"must be 1 to 500"}""")
        val ex = assertFailsWith<ApiException> { api.sync(SyncRequest(0, emptyList(), emptyList())) }
        assertEquals(ApiErrorBody("invalid_field", "events[0].payload.amount_ml", "must be 1 to 500"), ex.body)
    }

    @Test
    fun errorWithoutJsonStillGivesTheStatus() = runTest {
        server.answer(502, "Bad Gateway")
        val ex = assertFailsWith<ApiException> { api.version() }
        assertEquals(502, ex.status)
        assertEquals(null, ex.body)
    }
}

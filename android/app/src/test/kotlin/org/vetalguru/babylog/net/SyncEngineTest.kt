package org.vetalguru.babylog.net

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.data.asPhone
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.babylog.record.Recorder

@RunWith(AndroidJUnit4::class)
class SyncEngineTest {
    private val now = 1_797_969_600_000L
    private val kid = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"
    private val server = FakeServer()

    @get:Rule val tmp = TemporaryFolder()
    private lateinit var db: BabyDatabase
    private lateinit var store: LocalStore

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BabyDatabase::class.java)
            .allowMainThreadQueries().build().asPhone("s26")
        store = LocalStore(db) { now }
    }

    @After
    fun close() {
        db.close()
        server.close()
    }

    private suspend fun unsent() = SyncEngine(store, ApiClient(server.url), "home").unsent()

    @Test
    fun pushesPendingThenPullsEveryPage() = runTest {
        store.saveChild(Child(id = kid, name = "A", deviceId = "s26", updatedAt = now))
        val childJson = """{"id":"$kid","name":"A","device_id":"s26","updated_at":$now,"deleted":false}"""
        val other = """{"id":"00000000-0000-4000-8000-000000000001","child_id":"$kid","type":"diaper","started_at":${now - 1000},"ended_at":${now - 1000},""" +
            """"payload":{"wet":true,"dirty":false},"device_id":"s22","updated_at":$now,"deleted":false,"author_user_id":2,"server_seq":2}"""
        server.answer(200, """{"cursor":1,"more":true,"children":[${childJson.dropLast(1)},"server_seq":1}],"events":[]}""")
        server.answer(200, """{"cursor":2,"more":false,"children":[],"events":[$other]}""")

        val report = SyncEngine(store, ApiClient(server.url, token = { "t" }), "home").run()

        assertEquals(SyncEngine.Report(rounds = 2, pushed = 1, pulled = 1), report)
        assertEquals(
            listOf(
                """{"since":0,"children":[$childJson],"events":[],"contacts":[],"photos":[]}""",
                """{"since":1,"children":[],"events":[],"contacts":[],"photos":[]}""",
            ),
            server.requests.map { it.body },
        )
        assertEquals(0, unsent())
        assertEquals("00000000-0000-4000-8000-000000000001", store.latest(kid, "diaper")?.id)

        // The next sync goes on from there, and a server never seen before gets everything.
        server.answer(200, """{"cursor":2,"more":false,"children":[],"events":[]}""")
        SyncEngine(store, ApiClient(server.url, token = { "t" }), "home").run()
        assertEquals("""{"since":2,"children":[],"events":[],"contacts":[],"photos":[]}""", server.requests.last().body)
        assertEquals(2, SyncEngine(store, ApiClient(server.url), "another").unsent())
    }

    @Test
    fun aFailedCallLosesNothing() = runTest {
        store.saveChild(Child(id = kid, name = "A", deviceId = "s26", updatedAt = now))
        server.answer(503, """{"error":"internal"}""")
        val ex = runCatching { SyncEngine(store, ApiClient(server.url, token = { "t" }), "home").run() }.exceptionOrNull()
        assertEquals(503, (ex as ApiException).status)
        assertEquals(1, unsent())
        server.answer(200, empty.format(1, ""))
        SyncEngine(store, ApiClient(server.url, token = { "t" }), "home").run()
        assertEquals(server.requests[0].body, server.requests[1].body, "the same once more, from the same place")
        assertEquals(0, unsent())
    }

    private val photoId = "00000000-0000-4000-8000-000000000021"
    private val eventId = "00000000-0000-4000-8000-000000000001"
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 7, 7, 7)
    private val empty = """{"cursor":%d,"more":false,"children":[],"events":[],"contacts":[],"photos":[%s]}"""

    private suspend fun diaperWithPhoto(files: PhotoFiles): String {
        store.saveChild(Child(id = kid, name = "A", deviceId = "s26", updatedAt = now))
        store.saveEvent(
            Event(
                id = eventId,
                childId = kid,
                type = "diaper",
                startedAt = now - 1000,
                endedAt = now - 1000,
                payload = Json.parseToJsonElement("""{"wet":true,"dirty":false}"""),
                deviceId = "s26",
                updatedAt = now,
            ),
        )
        val rec = Recorder(store, now = { now }, newId = { photoId }, photoFiles = files)
        return rec.addPhoto(eventId, jpeg).sha256
    }

    @Test
    fun sendsAPhotoRecordThenItsFile() = runTest {
        val files = PhotoFiles(tmp.newFolder("photos"))
        val sha = diaperWithPhoto(files)
        val record = """{"id":"$photoId","event_id":"$eventId","taken_at":$now,"problem":false,"sha256":"$sha","size":7,""" +
            """"device_id":"s26","updated_at":$now,"deleted":false"""
        // The server accepts the three records; the photo's file is not there yet.
        server.answer(200, empty.format(3, "$record,\"uploaded\":false,\"server_seq\":3}"))
        server.answerBytes(204, ByteArray(0))

        val report = SyncEngine(store, ApiClient(server.url, token = { "t" }), "home", files, now = { now }).run()

        assertEquals(SyncEngine.Report(rounds = 1, pushed = 3, pulled = 0, uploaded = 1, downloaded = 0), report)
        assertEquals(listOf("POST /api/v1/sync", "PUT /api/v1/photos/$photoId/file"), server.requests.map { "${it.method} ${it.path}" })
        assertTrue(server.requests[0].body.contains(""""photos":[$record}]"""))
        assertEquals(jpeg.toList(), server.requests[1].bytes.toList())
        assertEquals(true, store.photo(photoId)?.uploaded, "uploaded: the next sync sends no file")
        assertEquals(0, unsent())

        // The next sync uploads nothing.
        server.answer(200, empty.format(3, ""))
        assertEquals(0, SyncEngine(store, ApiClient(server.url, token = { "t" }), "home", files, now = { now }).run().uploaded)
        assertEquals(3, server.requests.size)
    }

    @Test
    fun fetchesAPhotoFromTheOtherPhone() = runTest {
        val files = PhotoFiles(tmp.newFolder("photos"))
        val sha = PhotoFiles.sha256(jpeg)
        val record = """{"id":"$photoId","event_id":"$eventId","taken_at":$now,"problem":true,"note":"rash","sha256":"$sha",""" +
            """"size":7,"device_id":"s22","updated_at":$now,"deleted":false,"uploaded":true,"server_seq":5}"""
        server.answer(200, empty.format(5, record))
        server.answerBytes(200, jpeg)

        val report = SyncEngine(store, ApiClient(server.url, token = { "t" }), "home", files, now = { now }).run()

        assertEquals(1, report.downloaded)
        assertEquals(jpeg.toList(), files.read(sha).toList())
        assertEquals("GET /api/v1/photos/$photoId/file", server.requests.last().let { "${it.method} ${it.path}" })
        // Already here: no second download.
        server.answer(200, empty.format(5, ""))
        assertEquals(0, SyncEngine(store, ApiClient(server.url, token = { "t" }), "home", files, now = { now }).run().downloaded)
        assertEquals(3, server.requests.size)
    }

    @Test
    fun aWrongFileFromTheServerIsNotKept() = runTest {
        val files = PhotoFiles(tmp.newFolder("photos"))
        val record = """{"id":"$photoId","event_id":"$eventId","taken_at":$now,"problem":false,"sha256":"${PhotoFiles.sha256(jpeg)}",""" +
            """"size":7,"device_id":"s22","updated_at":$now,"deleted":false,"uploaded":true,"server_seq":5}"""
        server.answer(200, empty.format(5, record))
        server.answerBytes(200, byteArrayOf(1, 2, 3))
        assertEquals(0, SyncEngine(store, ApiClient(server.url, token = { "t" }), "home", files, now = { now }).run().downloaded)
        assertEquals(false, files.has(PhotoFiles.sha256(jpeg)))
    }

    @Test
    fun aRecordThatChangedMeanwhileWaitsForTheNextSync() = runTest {
        val files = PhotoFiles(tmp.newFolder("photos"))
        diaperWithPhoto(files)
        server.answer(200, empty.format(3, ""))
        server.answer(409, """{"error":"photo_changed","message":"the photo changed: sync and send its new file"}""")
        val report = SyncEngine(store, ApiClient(server.url, token = { "t" }), "home", files, now = { now }).run()
        assertEquals(0, report.uploaded)
        assertEquals(false, store.photo(photoId)?.uploaded)
    }

    @Test
    fun filesNoPhotoUsesGoAfterAnHour() = runTest {
        val dir = tmp.newFolder("photos")
        val files = PhotoFiles(dir)
        val sha = diaperWithPhoto(files)
        val old = files.write(byteArrayOf(9, 9))
        val fresh = files.write(byteArrayOf(8, 8))
        File(dir, "$old.jpg").setLastModified(now - 2 * PhotoFiles.GRACE_MS)
        File(dir, "$sha.jpg").setLastModified(now - 2 * PhotoFiles.GRACE_MS)
        File(dir, "$fresh.jpg").setLastModified(now - 60_000)
        server.answer(200, empty.format(3, ""))
        server.answerBytes(204, ByteArray(0))
        SyncEngine(store, ApiClient(server.url, token = { "t" }), "home", files, now = { now }).run()
        assertEquals(listOf(true, false, true), listOf(files.has(sha), files.has(old), files.has(fresh)))
    }
}

package org.vetalguru.babylog.net

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Child

@RunWith(AndroidJUnit4::class)
class SyncEngineTest {
    private val now = 1_797_969_600_000L
    private val kid = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"
    private val server = FakeServer()
    private lateinit var db: BabyDatabase
    private lateinit var store: LocalStore

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BabyDatabase::class.java)
            .allowMainThreadQueries().build()
        store = LocalStore(db) { now }
    }

    @After
    fun close() {
        db.close()
        server.close()
    }

    @Test
    fun pushesPendingThenPullsEveryPage() = runTest {
        store.saveChild(Child(id = kid, name = "A", deviceId = "s26", updatedAt = now))
        val childJson = """{"id":"$kid","name":"A","device_id":"s26","updated_at":$now,"deleted":false}"""
        val other = """{"id":"00000000-0000-4000-8000-000000000001","child_id":"$kid","type":"diaper","started_at":${now - 1000},"ended_at":${now - 1000},""" +
            """"payload":{"wet":true,"dirty":false},"device_id":"s22","updated_at":$now,"deleted":false,"author_user_id":2,"server_seq":2}"""
        server.answer(200, """{"cursor":1,"more":true,"children":[${childJson.dropLast(1)},"server_seq":1}],"events":[]}""")
        server.answer(200, """{"cursor":2,"more":false,"children":[],"events":[$other]}""")

        val report = SyncEngine(store, ApiClient(server.url, token = { "t" })).run()

        assertEquals(SyncEngine.Report(rounds = 2, pushed = 1, pulled = 2, cursor = 2), report)
        assertEquals(
            listOf(
                """{"since":0,"children":[$childJson],"events":[],"contacts":[]}""",
                """{"since":1,"children":[],"events":[],"contacts":[]}""",
            ),
            server.requests.map { it.body },
        )
        assertEquals(emptyList(), store.pendingChildren())
        assertEquals(emptyList(), store.pendingEvents())
        assertEquals("00000000-0000-4000-8000-000000000001", store.latest(kid, "diaper")?.id)
        assertEquals(2L, store.cursor())
    }

    @Test
    fun aFailedCallKeepsChangesPendingAndTheCursor() = runTest {
        store.saveChild(Child(id = kid, name = "A", deviceId = "s26", updatedAt = now))
        server.answer(503, """{"error":"internal"}""")
        val ex = runCatching { SyncEngine(store, ApiClient(server.url, token = { "t" })).run() }.exceptionOrNull()
        assertEquals(503, (ex as ApiException).status)
        assertEquals(1, store.pendingChildren().size)
        assertEquals(0L, store.cursor())
    }
}

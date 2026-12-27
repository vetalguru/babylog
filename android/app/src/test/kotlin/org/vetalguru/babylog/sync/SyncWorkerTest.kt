package org.vetalguru.babylog.sync

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker.Result
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.testing.WorkManagerTestInitHelper
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.net.FakeServer
import org.vetalguru.babylog.net.User
import org.vetalguru.babylog.settings.Session
import org.vetalguru.babylog.settings.Settings

@RunWith(AndroidJUnit4::class)
class SyncWorkerTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val server = FakeServer()
    private val kid = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"
    private val now = System.currentTimeMillis()
    private lateinit var settings: Settings

    @Before
    fun setUp() {
        settings = Settings(context)
        WorkManagerTestInitHelper.initializeTestWorkManager(context)
    }

    @After
    fun stop() = server.close()

    private fun signIn(url: String = server.url) = settings.saveSession(Session(url, "tok", User(1, "vetal", "V", 1)))

    private suspend fun runWorker(): Result = TestListenableWorkerBuilder<SyncWorker>(context).build().doWork()

    @Test
    fun signedOutDoesNothing() = runTest {
        assertEquals(Result.success(), runWorker())
        assertEquals(0, server.requests.size)
    }

    @Test
    fun pushesPendingAndSucceeds() = runTest {
        signIn()
        val store = LocalStore(BabyDatabase.get(context)) { now }
        store.saveChild(Child(id = kid, name = "A", deviceId = "s26", updatedAt = now))
        assertEquals(1, Remote.of(context, store)!!.unsent())
        server.answer(200, """{"cursor":1,"more":false,"children":[],"events":[]}""")
        assertEquals(Result.success(), runWorker())
        assertEquals("Bearer tok", server.requests.single().auth)
        assertTrue(""""children":[{"id":"$kid","name":"A",""" in server.requests.single().body)
        assertEquals(0, Remote.of(context, store)!!.unsent())
    }

    @Test
    fun unreachableServerRetries() = runTest {
        signIn("http://127.0.0.1:1")
        assertEquals(Result.retry(), runWorker())
    }

    @Test
    fun serverErrorRetriesRefusalStops() = runTest {
        signIn()
        server.answer(503, """{"error":"internal"}""")
        assertEquals(Result.retry(), runWorker())
        server.answer(401, """{"error":"unauthorized","message":"missing or unknown token"}""")
        assertEquals(Result.failure(), runWorker())
    }

    @Test
    fun schedulingNeedsANetwork() {
        SyncWorker.schedulePeriodic(context)
        SyncWorker.syncSoon(context)
        val wm = WorkManager.getInstance(context)
        for (name in listOf(SyncWorker.PERIODIC, SyncWorker.SOON)) {
            val infos = wm.getWorkInfosForUniqueWork(name).get()
            assertEquals(1, infos.size, name)
            assertEquals(WorkInfo.State.ENQUEUED, infos[0].state, name)
            assertEquals(NetworkType.CONNECTED, infos[0].constraints.requiredNetworkType, name)
        }
        // Scheduling again keeps one periodic job.
        SyncWorker.schedulePeriodic(context)
        assertEquals(1, wm.getWorkInfosForUniqueWork(SyncWorker.PERIODIC).get().size)
    }
}

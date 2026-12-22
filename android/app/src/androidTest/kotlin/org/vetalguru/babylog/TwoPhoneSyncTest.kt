package org.vetalguru.babylog

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.net.ApiClient
import org.vetalguru.babylog.net.SyncEngine
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.settings.SignIn

/**
 * Two phones, one household, one server (the CI's E2E job):
 * 1. phone A (papa) records offline, then syncs;
 * 2. phone B (mama) signs in, gets A's records exactly, records a diaper;
 * 3. phone A syncs and gets B's diaper.
 * The job runs each phase on its phone with "-e phase N"; without it the
 * tests are skipped, so the smoke run on every phone leaves them out.
 */
@RunWith(AndroidJUnit4::class)
class TwoPhoneSyncTest {
    private val args = InstrumentationRegistry.getArguments()
    private val serverUrl = args.getString("serverUrl") ?: "http://10.0.2.2:8080"
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private val t0 = 1_796_000_000_000L // a fixed past time, so every phase knows the exact records
    private val kid = Child(id = "11111111-1111-4111-8111-111111111111", name = "Малыш", birthDate = "2026-11-30", deviceId = "e2e-a", updatedAt = t0)
    private val sleep = Event(
        id = "22222222-2222-4222-8222-222222222222", childId = kid.id, type = "sleep",
        startedAt = t0 - 3_600_000, endedAt = t0 - 600_000, payload = Json.parseToJsonElement("{}"),
        deviceId = "e2e-a", updatedAt = t0,
    )
    private val bottle = Event(
        id = "33333333-3333-4333-8333-333333333333", childId = kid.id, type = "feeding",
        startedAt = t0 - 300_000, endedAt = t0 - 300_000,
        payload = Json.parseToJsonElement("""{"kind":"formula","amount_ml":120}"""),
        deviceId = "e2e-a", updatedAt = t0,
    )
    private val diaper = Event(
        id = "44444444-4444-4444-8444-444444444444", childId = kid.id, type = "diaper",
        startedAt = t0 + 60_000, endedAt = t0 + 60_000,
        payload = Json.parseToJsonElement("""{"wet":true,"dirty":false,"color":"yellow"}"""),
        deviceId = "e2e-b", updatedAt = t0 + 60_000,
    )

    private fun phase(n: Int) = assumeTrue("run with -e phase $n", args.getString("phase") == n.toString())

    private val store by lazy { LocalStore(BabyDatabase.get(context)) { System.currentTimeMillis() } }
    private val settings by lazy { Settings(context) }

    private suspend fun signIn(login: String, password: String) {
        val r = SignIn(settings, allowHttp = true, deviceName = "e2e $login").run(serverUrl, login, password)
        assertIs<SignIn.Outcome.SignedIn>(r, "sign in as $login")
    }

    private suspend fun sync(): SyncEngine.Report =
        SyncEngine(store, ApiClient(settings.session!!.serverUrl, token = { settings.session?.token })).run()

    @Test
    fun phase1_phoneARecordsOfflineThenSyncs(): Unit = runBlocking {
        phase(1)
        signIn("papa", "papa-pass-1")
        store.saveChild(kid)
        store.saveEvent(sleep)
        store.saveEvent(bottle)

        // Offline: the server cannot be reached, nothing is lost.
        assertFailsWith<IOException> { SyncEngine(store, ApiClient("http://10.0.2.2:1")).run() }
        assertEquals(1, store.pendingChildren().size)
        assertEquals(2, store.pendingEvents().size)

        // Back online.
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 3, pulled = 3, cursor = 3), sync())
        assertEquals(emptyList(), store.pendingChildren())
        assertEquals(emptyList(), store.pendingEvents())
        assertEquals(sleep.copy(authorUserId = 1, serverSeq = 2), store.latest(kid.id, "sleep"))
        assertEquals(bottle.copy(authorUserId = 1, serverSeq = 3), store.latest(kid.id, "feeding"))
    }

    @Test
    fun phase2_phoneBSeesAAndRecords(): Unit = runBlocking {
        phase(2)
        signIn("mama", "mama-pass-1")
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 0, pulled = 3, cursor = 3), sync())
        assertEquals(listOf(kid.copy(serverSeq = 1)), store.children())
        assertEquals(sleep.copy(authorUserId = 1, serverSeq = 2), store.latest(kid.id, "sleep"))
        assertEquals(bottle.copy(authorUserId = 1, serverSeq = 3), store.latest(kid.id, "feeding"))

        store.saveEvent(diaper)
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 1, pulled = 1, cursor = 4), sync())
        assertEquals(diaper.copy(authorUserId = 2, serverSeq = 4), store.latest(kid.id, "diaper"))
    }

    @Test
    fun phase3_phoneASeesB(): Unit = runBlocking {
        phase(3)
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 0, pulled = 1, cursor = 4), sync())
        assertEquals(diaper.copy(authorUserId = 2, serverSeq = 4), store.latest(kid.id, "diaper"))
        assertEquals(emptyList(), store.pendingEvents())
    }
}

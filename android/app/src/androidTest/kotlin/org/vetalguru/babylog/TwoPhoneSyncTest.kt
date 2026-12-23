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
import org.vetalguru.babylog.model.Photo
import org.vetalguru.babylog.net.ApiClient
import org.vetalguru.babylog.net.SyncEngine
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.babylog.record.Recorder
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.settings.SignIn

/**
 * Two phones, one household, one server (the CI's E2E job):
 * 1. phone A (papa) records offline, then syncs;
 * 2. phone B (mama) signs in, gets A's records exactly, records a diaper;
 * 3. phone A syncs and gets B's diaper;
 * 4. phone A starts a walk and syncs;
 * 5. phone B sees the walk running and stops it;
 * 6. phone A sees the walk stopped by B;
 * 7. phone B attaches a photo to its diaper, marks it as a problem, syncs:
 *    the record and then the file go up;
 * 8. phone A gets the record and fetches the file, byte for byte.
 * The job runs each phase on its phone with "-e phase N"; without it the
 * tests are skipped, so the smoke run on every phone leaves them out.
 */
@RunWith(AndroidJUnit4::class)
class TwoPhoneSyncTest {
    private val args = InstrumentationRegistry.getArguments()
    private val serverUrl = args.getString("serverUrl") ?: "http://10.0.2.2:8080"
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext

    private val t0 = 1_796_000_000_000L // a fixed past time, so every phase knows the exact records
    private val kid =
        Child(id = "11111111-1111-4111-8111-111111111111", name = "Малыш", birthDate = "2026-11-30", deviceId = "e2e-a", updatedAt = t0)
    private val sleep = Event(
        id = "22222222-2222-4222-8222-222222222222",
        childId = kid.id,
        type = "sleep",
        startedAt = t0 - 3_600_000,
        endedAt = t0 - 600_000,
        payload = Json.parseToJsonElement("{}"),
        deviceId = "e2e-a",
        updatedAt = t0,
    )
    private val bottle = Event(
        id = "33333333-3333-4333-8333-333333333333",
        childId = kid.id,
        type = "feeding",
        startedAt = t0 - 300_000,
        endedAt = t0 - 300_000,
        payload = Json.parseToJsonElement("""{"kind":"formula","amount_ml":120}"""),
        deviceId = "e2e-a",
        updatedAt = t0,
    )
    private val diaper = Event(
        id = "44444444-4444-4444-8444-444444444444",
        childId = kid.id,
        type = "diaper",
        startedAt = t0 + 60_000,
        endedAt = t0 + 60_000,
        payload = Json.parseToJsonElement("""{"wet":true,"dirty":false,"color":"yellow"}"""),
        deviceId = "e2e-b",
        updatedAt = t0 + 60_000,
    )

    private fun phase(n: Int) = assumeTrue("run with -e phase $n", args.getString("phase") == n.toString())

    private val store by lazy { LocalStore(BabyDatabase.get(context)) { System.currentTimeMillis() } }
    private val settings by lazy { Settings(context) }

    private suspend fun signIn(login: String, password: String) {
        val r = SignIn(settings, allowHttp = true, deviceName = "e2e $login").run(serverUrl, login, password)
        assertIs<SignIn.Outcome.SignedIn>(r, "sign in as $login")
    }

    private val files by lazy { PhotoFiles.of(context) }

    private suspend fun sync(): SyncEngine.Report =
        SyncEngine(store, ApiClient(settings.session!!.serverUrl, token = { settings.session?.token }), files).run()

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

    private val walkId = "55555555-5555-4555-8555-555555555555"
    private val walk = Event(
        id = walkId,
        childId = kid.id,
        type = "walk",
        startedAt = t0 + 120_000,
        payload = Json.parseToJsonElement("{}"),
        deviceId = "e2e-a",
        updatedAt = t0 + 120_000,
    )
    private val walkStopped = walk.copy(endedAt = t0 + 600_000, deviceId = "e2e-b", updatedAt = t0 + 600_000)

    @Test
    fun phase4_phoneAStartsAWalk(): Unit = runBlocking {
        phase(4)
        val started = Recorder(store, deviceId = "e2e-a", now = { t0 + 120_000 }, newId = { walkId }).startWalk(kid.id)
        assertEquals(walk, started)
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 1, pulled = 1, cursor = 5), sync())
        assertEquals(listOf(walk.copy(authorUserId = 1, serverSeq = 5)), store.running(kid.id))
    }

    @Test
    fun phase5_phoneBStopsAsWalk(): Unit = runBlocking {
        phase(5)
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 0, pulled = 1, cursor = 5), sync())
        val running = store.running(kid.id)
        assertEquals(listOf(walk.copy(authorUserId = 1, serverSeq = 5)), running)
        // The Stop button on B's "now" screen does exactly this.
        val stopped = Recorder(store, deviceId = "e2e-b", now = { t0 + 600_000 }).stop(running.single())
        assertEquals(walkStopped.copy(authorUserId = 1, serverSeq = 5), stopped)
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 1, pulled = 1, cursor = 6), sync())
        assertEquals(emptyList(), store.running(kid.id))
        assertEquals(walkStopped.copy(authorUserId = 2, serverSeq = 6), store.latest(kid.id, "walk"))
    }

    @Test
    fun phase6_phoneASeesTheWalkStopped(): Unit = runBlocking {
        phase(6)
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 0, pulled = 1, cursor = 6), sync())
        assertEquals(emptyList(), store.running(kid.id))
        assertEquals(walkStopped.copy(authorUserId = 2, serverSeq = 6), store.latest(kid.id, "walk"))
        assertEquals(emptyList(), store.pendingEvents())
    }

    private val photoId = "66666666-6666-4666-8666-666666666666"

    // The server checks the JPEG magic, the size and the SHA-256, not the picture.
    private val jpeg = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + "babylog e2e photo".toByteArray()
    private val photo = Photo(
        id = photoId,
        eventId = diaper.id,
        takenAt = t0 + 700_000,
        problem = true,
        note = "rash",
        sha256 = PhotoFiles.sha256(jpeg),
        size = jpeg.size.toLong(),
        deviceId = "e2e-b",
        updatedAt = t0 + 760_000,
    )

    @Test
    fun phase7_phoneBSendsAPhoto(): Unit = runBlocking {
        phase(7)
        var clock = t0 + 700_000
        val rec = Recorder(store, deviceId = "e2e-b", now = { clock }, newId = { photoId }, photoFiles = files)
        val added = rec.addPhoto(diaper.id, jpeg)
        clock += 60_000
        assertEquals(photo, rec.markPhoto(added, problem = true, note = "rash"))
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 1, pulled = 1, cursor = 7, uploaded = 1, downloaded = 0), sync())
        assertEquals(photo.copy(uploaded = true, serverSeq = 7), store.photo(photoId))
        assertEquals(emptyList(), store.pendingPhotos())
    }

    @Test
    fun phase8_phoneAGetsThePhoto(): Unit = runBlocking {
        phase(8)
        // The upload gave the record a new server_seq (8), so A sees the file is there.
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 0, pulled = 1, cursor = 8, uploaded = 0, downloaded = 1), sync())
        assertEquals(listOf(photo.copy(uploaded = true, serverSeq = 8)), store.photos(diaper.id))
        assertEquals(jpeg.toList(), files.read(photo.sha256).toList())
    }

    private val growthId = "66666666-6666-4666-8666-666666666666"
    private val vaccineId = "77777777-7777-4777-8777-777777777777"

    @Test
    fun phase9_phoneAMeasuresAndVaccinates(): Unit = runBlocking {
        phase(9)
        val ids = mutableListOf(growthId, vaccineId)
        val rec = Recorder(store, deviceId = "e2e-a", now = { t0 + 900_000 }, newId = { ids.removeAt(0) }, photoFiles = files)
        rec.growth(kid.id, weightG = 3450, lengthMm = 525, headMm = 350)
        rec.vaccine(kid.id, "Hexaxim", dose = 1, note = null)
        val r = sync()
        assertEquals(2, r.pushed)
        assertEquals(10, r.cursor)
        assertEquals(emptyList(), store.pendingEvents())
    }

    @Test
    fun phase10_phoneBSeesThem(): Unit = runBlocking {
        phase(10)
        val r = sync()
        assertEquals(0, r.pushed)
        assertEquals(10, r.cursor)
        val growth = store.latest(kid.id, "growth")!!
        assertEquals(growthId, growth.id)
        assertEquals("""{"weight_g":3450,"length_mm":525,"head_mm":350}""", growth.payload.toString())
        assertEquals(t0 + 900_000, growth.startedAt)
        assertEquals(growth.startedAt, growth.endedAt)
        val vaccine = store.latest(kid.id, "vaccine")!!
        assertEquals(vaccineId, vaccine.id)
        assertEquals("""{"name":"Hexaxim","dose":1}""", vaccine.payload.toString())
        assertEquals(1, vaccine.authorUserId)
    }

    private val medicineId = "88888888-8888-4888-8888-888888888888"

    @Test
    fun phase11_phoneBGivesAMedicine(): Unit = runBlocking {
        phase(11)
        val rec = Recorder(store, deviceId = "e2e-b", now = { t0 + 1_000_000 }, newId = { medicineId }, photoFiles = files)
        rec.medicine(kid.id, "Vitamin D", amount = "1 drop", note = null)
        val r = sync()
        assertEquals(1, r.pushed)
        assertEquals(11, r.cursor)
    }

    @Test
    fun phase12_phoneASeesTheMedicine(): Unit = runBlocking {
        phase(12)
        val r = sync()
        assertEquals(0, r.pushed)
        assertEquals(11, r.cursor)
        val m = store.latest(kid.id, "medicine")!!
        assertEquals(medicineId, m.id)
        assertEquals("""{"name":"Vitamin D","amount":"1 drop"}""", m.payload.toString())
        assertEquals(2, m.authorUserId)
    }
}

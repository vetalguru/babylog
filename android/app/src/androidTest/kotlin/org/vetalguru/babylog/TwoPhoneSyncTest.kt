package org.vetalguru.babylog

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertTrue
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
import org.vetalguru.babylog.sync.FolderLink
import org.vetalguru.babylog.sync.FolderPrefs
import org.vetalguru.babylog.sync.FolderProblem
import org.vetalguru.babylog.sync.Remote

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
 * 9. to 12. growth, a vaccine and a medicine go both ways;
 * 13. phone A leaves the server and connects a folder on a WebDAV server;
 * 14. phone B leaves it too, joins the folder with A's code and adds a
 *    bottle and a photo;
 * 15. phone A gets them: both phones hold the same, with nothing twice.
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

    private var clock = t0
    private val store by lazy { LocalStore(BabyDatabase.get(context)) { clock } }

    /** This phone's id, so that every phase knows the exact records. */
    private fun becomes(id: String) {
        store.library
        // The app itself may have started here before, and got a random one.
        BabyDatabase.get(context).openHelper.writableDatabase.execSQL("UPDATE os_meta SET value = '$id' WHERE key = 'device_id'")
    }
    private val settings by lazy { Settings(context) }

    private suspend fun signIn(login: String, password: String) {
        val r = SignIn(settings, allowHttp = true, deviceName = "e2e $login").run(serverUrl, login, password)
        assertIs<SignIn.Outcome.SignedIn>(r, "sign in as $login")
    }

    private val files by lazy { PhotoFiles.of(context) }

    private fun engine() = SyncEngine(store, ApiClient(settings.session!!.serverUrl, token = { settings.session?.token }), "e2e", files)

    private suspend fun sync(): SyncEngine.Report = engine().run()

    @Test
    fun phase1_phoneARecordsOfflineThenSyncs(): Unit = runBlocking {
        phase(1)
        becomes("e2e-a")
        signIn("papa", "papa-pass-1")
        store.saveChild(kid)
        store.saveEvent(sleep)
        store.saveEvent(bottle)

        // Offline: the server cannot be reached, nothing is lost.
        assertFailsWith<IOException> { SyncEngine(store, ApiClient("http://10.0.2.2:1"), "e2e").run() }
        assertEquals(3, engine().unsent())

        // Back online.
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 3, pulled = 0), sync())
        assertEquals(0, engine().unsent())
        assertEquals(sleep, store.latest(kid.id, "sleep"))
        assertEquals(bottle, store.latest(kid.id, "feeding"))
    }

    @Test
    fun phase2_phoneBSeesAAndRecords(): Unit = runBlocking {
        phase(2)
        becomes("e2e-b")
        signIn("mama", "mama-pass-1")
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 0, pulled = 3), sync())
        assertEquals(listOf(kid), store.children())
        assertEquals(sleep, store.latest(kid.id, "sleep"))
        assertEquals(bottle, store.latest(kid.id, "feeding"))

        clock = t0 + 60_000
        store.saveEvent(diaper)
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 1, pulled = 0), sync())
        assertEquals(diaper, store.latest(kid.id, "diaper"))
    }

    @Test
    fun phase3_phoneASeesB(): Unit = runBlocking {
        phase(3)
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 0, pulled = 1), sync())
        assertEquals(diaper, store.latest(kid.id, "diaper"))
        assertEquals(0, engine().unsent())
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
        clock = t0 + 120_000
        val started = Recorder(store, now = { clock }, newId = { walkId }).startWalk(kid.id)
        assertEquals(walk, started)
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 1, pulled = 0), sync())
        assertEquals(listOf(walk), store.running(kid.id))
    }

    @Test
    fun phase5_phoneBStopsAsWalk(): Unit = runBlocking {
        phase(5)
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 0, pulled = 1), sync())
        val running = store.running(kid.id)
        assertEquals(listOf(walk), running)
        // The Stop button on B's "now" screen does exactly this.
        clock = t0 + 600_000
        val stopped = Recorder(store, now = { clock }).stop(running.single())
        assertEquals(walkStopped, stopped)
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 1, pulled = 0), sync())
        assertEquals(emptyList(), store.running(kid.id))
        assertEquals(walkStopped, store.latest(kid.id, "walk"))
    }

    @Test
    fun phase6_phoneASeesTheWalkStopped(): Unit = runBlocking {
        phase(6)
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 0, pulled = 1), sync())
        assertEquals(emptyList(), store.running(kid.id))
        assertEquals(walkStopped, store.latest(kid.id, "walk"))
        assertEquals(0, engine().unsent())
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
        clock = t0 + 700_000
        val rec = Recorder(store, now = { clock }, newId = { photoId }, photoFiles = files)
        val added = rec.addPhoto(diaper.id, jpeg)
        clock += 60_000
        assertEquals(photo, rec.markPhoto(added, problem = true, note = "rash"))
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 1, pulled = 0, uploaded = 1, downloaded = 0), sync())
        assertEquals(photo.copy(uploaded = true), store.photo(photoId))
        assertEquals(0, engine().unsent())
    }

    @Test
    fun phase8_phoneAGetsThePhoto(): Unit = runBlocking {
        phase(8)
        // The server marks the record: its file is there.
        assertEquals(SyncEngine.Report(rounds = 1, pushed = 0, pulled = 1, uploaded = 0, downloaded = 1), sync())
        assertEquals(listOf(photo.copy(uploaded = true)), store.photos(diaper.id))
        assertEquals(jpeg.toList(), files.read(photo.sha256).toList())
    }

    private val growthId = "66666666-6666-4666-8666-666666666666"
    private val vaccineId = "77777777-7777-4777-8777-777777777777"

    @Test
    fun phase9_phoneAMeasuresAndVaccinates(): Unit = runBlocking {
        phase(9)
        val ids = mutableListOf(growthId, vaccineId)
        clock = t0 + 900_000
        val rec = Recorder(store, now = { clock }, newId = { ids.removeAt(0) }, photoFiles = files)
        rec.growth(kid.id, weightG = 3450, lengthMm = 525, headMm = 350)
        rec.vaccine(kid.id, "Hexaxim", dose = 1, note = null)
        val r = sync()
        assertEquals(2, r.pushed)
        assertEquals(0, engine().unsent())
    }

    @Test
    fun phase10_phoneBSeesThem(): Unit = runBlocking {
        phase(10)
        val r = sync()
        assertEquals(0, r.pushed)
        val growth = store.latest(kid.id, "growth")!!
        assertEquals(growthId, growth.id)
        assertEquals("""{"weight_g":3450,"length_mm":525,"head_mm":350}""", growth.payload.toString())
        assertEquals(t0 + 900_000, growth.startedAt)
        assertEquals(growth.startedAt, growth.endedAt)
        val vaccine = store.latest(kid.id, "vaccine")!!
        assertEquals(vaccineId, vaccine.id)
        assertEquals("""{"name":"Hexaxim","dose":1}""", vaccine.payload.toString())
    }

    private val medicineId = "88888888-8888-4888-8888-888888888888"

    @Test
    fun phase11_phoneBGivesAMedicine(): Unit = runBlocking {
        phase(11)
        clock = t0 + 1_000_000
        val rec = Recorder(store, now = { clock }, newId = { medicineId }, photoFiles = files)
        rec.medicine(kid.id, "Vitamin D", amount = "1 drop", note = null)
        val r = sync()
        assertEquals(1, r.pushed)
    }

    @Test
    fun phase12_phoneASeesTheMedicine(): Unit = runBlocking {
        phase(12)
        val r = sync()
        assertEquals(0, r.pushed)
        val m = store.latest(kid.id, "medicine")!!
        assertEquals(medicineId, m.id)
        assertEquals("""{"name":"Vitamin D","amount":"1 drop"}""", m.payload.toString())
    }

    private val folderUrl = args.getString("folderUrl") ?: "http://10.0.2.2:8088/share/sync"
    private val folder by lazy { FolderLink(context, store, files, now = { clock }) }

    // Of the job's own folder, which is gone with the job. A real one is made on the first phone.
    private val folderCode = listOf("RNN2", "01E3", "118M", "TJ1K", "8JTF", "4C0Q", "0D4V").joinToString("-")
    private val bottleId = "99999999-9999-4999-8999-999999999999"
    private val secondJpeg = jpeg + 1

    /** Everything the phone holds but the server's own numbers and marks, which a folder does not have. */
    private suspend fun everything() = store.backups().everything().run {
        listOf(children, contacts, events, photos.map { it.copy(uploaded = null) })
    }

    @Test
    fun phase13_phoneAConnectsAFolder(): Unit = runBlocking {
        phase(13)
        clock = t0 + 1_100_000
        settings.signOut()
        FolderPrefs(context).code = folderCode
        assertEquals(null, folder.connect(folderUrl, "sync", "sync-password", ""))
        assertEquals(0, folder.unsent())
    }

    @Test
    fun phase14_phoneBJoinsWithTheCode(): Unit = runBlocking {
        phase(14)
        clock = t0 + 1_200_000
        settings.signOut()
        val before = everything()
        assertEquals(FolderProblem.TAKEN, folder.connect(folderUrl, "sync", "sync-password", ""))
        assertEquals(FolderProblem.DENIED, folder.connect(folderUrl, "sync", "wrong", folderCode))
        assertEquals(null, folder.connect(folderUrl, "sync", "sync-password", folderCode))
        assertEquals(before, everything(), "both had the same from the server: nothing twice")

        val ids = mutableListOf(bottleId, "99999999-9999-4999-8999-999999999998")
        val rec = Recorder(store, now = { clock }, newId = { ids.removeAt(0) }, photoFiles = files)
        rec.addPhoto(rec.bottle(kid.id, Recorder.Bottle.FORMULA, 90).id, secondJpeg)
        assertEquals(2, folder.unsent())
        // As the background sync does it.
        Remote.of(context, store)!!.sync()
        assertEquals(0, folder.unsent())
        assertTrue(FolderPrefs(context).problem in setOf(null, FolderProblem.CLOCK), "the test's clock is behind the server's")
    }

    @Test
    fun phase15_phoneAGetsThem(): Unit = runBlocking {
        phase(15)
        clock = t0 + 1_300_000
        val before = everything().sumOf { it.size }
        folder.sync()
        assertTrue(FolderPrefs(context).problem in setOf(null, FolderProblem.CLOCK), "the test's clock is behind the server's")
        assertEquals(before + 2, everything().sumOf { it.size })
        assertEquals("""{"kind":"formula","amount_ml":90}""", store.latest(kid.id, "feeding")!!.payload.toString())
        assertEquals(secondJpeg.toList(), files.read(store.photos(bottleId).single().sha256).toList())
    }
}

package org.vetalguru.babylog.record

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.InvalidRecordException
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.data.asPhone
import org.vetalguru.babylog.data.everyChild
import org.vetalguru.babylog.data.everyContact
import org.vetalguru.babylog.data.everyEvent
import org.vetalguru.babylog.data.everyPhoto
import org.vetalguru.babylog.data.receive
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.FieldError
import org.vetalguru.babylog.model.Photo
import org.vetalguru.babylog.model.Rules
import org.vetalguru.babylog.model.WireJson
import org.vetalguru.babylog.photos.PhotoFiles

@RunWith(AndroidJUnit4::class)
class RecorderTest {
    private var clock = 1_797_969_600_000L // 2026-12-22T20:00:00Z
    private var nextId = 0
    private lateinit var db: BabyDatabase
    private lateinit var store: LocalStore
    private lateinit var rec: Recorder
    private val kid = "00000000-0000-4000-8000-000000000000"

    private fun json(e: Event) = WireJson.encodeToString(Event.serializer(), e)

    @get:Rule val tmp = TemporaryFolder()

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BabyDatabase::class.java)
            .allowMainThreadQueries().build().asPhone("dev-a")
        store = LocalStore(db) { clock }
        rec = Recorder(store, now = { clock }, newId = { "00000000-0000-4000-8000-%012d".format(++nextId) })
    }

    @After fun close() = db.close()

    @Test
    fun breastfeedingTimerStartsAndStops() = runTest {
        val started = rec.startBreast(kid, Recorder.Side.LEFT)
        assertEquals(
            """{"id":"00000000-0000-4000-8000-000000000001","child_id":"$kid","type":"feeding","started_at":1797969600000,""" +
                """"payload":{"kind":"breast","side":"left"},"device_id":"dev-a","updated_at":1797969600000,"deleted":false}""",
            json(started),
        )
        clock += 17 * 60_000
        val stopped = rec.stop(started)
        assertEquals(1_797_970_620_000L, stopped.endedAt)
        assertEquals(1_797_970_620_000L, stopped.updatedAt)
        assertEquals(emptyList(), store.running(kid))
        assertEquals(stopped, store.latest(kid, "feeding"))
    }

    @Test
    fun startingATimerStopsTheRunningOneOfTheSameType() = runTest {
        val left = rec.startBreast(kid, Recorder.Side.LEFT)
        val sleep = rec.startSleep(kid)
        clock += 10 * 60_000
        val right = rec.startBreast(kid, Recorder.Side.RIGHT)
        val running = store.running(kid).map { it.id }.toSet()
        assertEquals(setOf(sleep.id, right.id), running)
        val oldLeft = store.everyEvent().single { it.id == left.id }
        assertEquals(1_797_970_200_000L, oldLeft.endedAt)
    }

    @Test
    fun momentsHaveEndEqualToStart() = runTest {
        assertEquals(
            """{"id":"00000000-0000-4000-8000-000000000001","child_id":"$kid","type":"feeding","started_at":1797969600000,"ended_at":1797969600000,""" +
                """"payload":{"kind":"formula","amount_ml":120},"device_id":"dev-a","updated_at":1797969600000,"deleted":false}""",
            json(rec.bottle(kid, Recorder.Bottle.FORMULA, 120)),
        )
        assertEquals(
            """{"wet":true,"dirty":true}""",
            rec.diaper(kid, wet = true, dirty = true).payload.toString(),
        )
        assertEquals(
            """{"kind":"fever","temperature_c":38.2,"note":"после прививки"}""",
            rec.health(kid, "fever", 38.2, "  после прививки ").payload.toString(),
        )
        assertEquals("""{"kind":"rash"}""", rec.health(kid, "rash", null, "   ").payload.toString())
        val g = rec.growth(kid, 3450, 525, 350)
        assertEquals("""{"weight_g":3450,"length_mm":525,"head_mm":350}""", g.payload.toString())
        assertEquals(g.startedAt, g.endedAt)
        assertEquals("""{"head_mm":350}""", rec.growth(kid, null, null, 350).payload.toString())
        assertEquals(
            """{"name":"Гексаксим","dose":1,"note":"ліве стегно"}""",
            rec.vaccine(kid, " Гексаксим ", 1, " ліве стегно ").payload.toString(),
        )
        assertEquals("""{"name":"BCG"}""", rec.vaccine(kid, "BCG", null, "  ").payload.toString())
        assertEquals(
            """{"name":"Vitamin D","amount":"1 drop","note":"morning"}""",
            rec.medicine(kid, " Vitamin D", " 1 drop ", "morning ").payload.toString(),
        )
        assertEquals("""{"name":"D3"}""", rec.medicine(kid, "D3", "  ", null).payload.toString())
        val pumped = rec.pumping(kid, 90, Recorder.Side.RIGHT)
        assertEquals("""{"amount_ml":90,"side":"right"}""", pumped.payload.toString())
        assertEquals(pumped.startedAt, pumped.endedAt)
        assertEquals("""{"amount_ml":60}""", rec.pumping(kid, 60, null).payload.toString())
        val solid = rec.solid(kid, " Кабачок ")
        assertEquals("feeding", solid.type)
        assertEquals("""{"kind":"solid","food":"Кабачок"}""", solid.payload.toString())
        assertEquals("""{"kind":"solid"}""", rec.solid(kid, " ").payload.toString())
    }

    @Test
    fun aVaccineNeedsAName() = runTest {
        assertEquals(
            FieldError("payload.name", "must be 1 to 64 characters, without spaces at the ends"),
            assertFailsWith<InvalidRecordException> { rec.vaccine(kid, "   ", 1, null) }.error,
        )
        assertEquals(
            FieldError("payload.dose", "must be 1 to 10"),
            assertFailsWith<InvalidRecordException> { rec.vaccine(kid, "BCG", 11, null) }.error,
        )
    }

    @Test
    fun aGrowthRecordNeedsAValueInRange() = runTest {
        assertEquals(
            FieldError("payload", "at least one of weight_g, length_mm and head_mm is required"),
            assertFailsWith<InvalidRecordException> { rec.growth(kid, null, null, null) }.error,
        )
        assertEquals(
            FieldError("payload.weight_g", "must be 300 to 30000"),
            assertFailsWith<InvalidRecordException> { rec.growth(kid, 34_500, null, null) }.error,
        )
    }

    @Test
    fun theRulesStillApply() = runTest {
        assertEquals(
            FieldError("payload.amount_ml", "must be 1 to 500"),
            assertFailsWith<InvalidRecordException> { rec.bottle(kid, Recorder.Bottle.BREAST_MILK, 0) }.error,
        )
        assertEquals(
            FieldError("payload", "at least one of wet and dirty must be true"),
            assertFailsWith<InvalidRecordException> { rec.diaper(kid, wet = false, dirty = false) }.error,
        )
        assertEquals(emptyList(), store.everyEvent())
    }

    @Test
    fun deleteIsAPendingChange() = runTest {
        val d = rec.diaper(kid, wet = true, dirty = false)
        clock += 1000
        rec.delete(d)
        assertEquals(null, store.latest(kid, "diaper"))
        assertEquals(listOf(true), store.everyEvent().map { it.deleted })
    }

    @Test
    fun editChangesTimesAndDetailsAsANewVersion() = runTest {
        // A timer started on the other phone (device "dev-b"), already synced.
        val other = Event(
            id = "00000000-0000-4000-8000-000000000099",
            childId = kid,
            type = "feeding",
            startedAt = clock - 30 * 60_000,
            endedAt = clock - 10 * 60_000,
            payload = WireJson.parseToJsonElement("""{"kind":"breast","side":"left"}"""),
            deviceId = "dev-b",
            updatedAt = clock - 10 * 60_000,
        )
        store.receive(other)
        clock += 60_000
        val edited = rec.edit(
            store.latest(kid, "feeding")!!,
            startedAt = other.startedAt - 5 * 60_000,
            endedAt = other.endedAt,
            payload = WireJson.parseToJsonElement("""{"kind":"breast","side":"right"}"""),
        )
        assertEquals(
            """{"id":"00000000-0000-4000-8000-000000000099","child_id":"$kid","type":"feeding","started_at":1797967500000,""" +
                """"ended_at":1797969000000,"payload":{"kind":"breast","side":"right"},"device_id":"dev-a",""" +
                """"updated_at":1797969660000,"deleted":false}""",
            json(edited),
        )
        assertEquals(listOf(edited), store.everyEvent())
    }

    @Test
    fun editKeepsTheRules() = runTest {
        val d = rec.diaper(kid, wet = true, dirty = false)
        assertEquals(
            FieldError("ended_at", "must equal started_at"),
            assertFailsWith<InvalidRecordException> { rec.edit(d, d.startedAt - 60_000, d.endedAt, d.payload) }.error,
        )
        val s = rec.startSleep(kid)
        assertEquals(
            FieldError("ended_at", "must not be before started_at"),
            assertFailsWith<InvalidRecordException> { rec.edit(s, s.startedAt, s.startedAt - 1, s.payload) }.error,
        )
        // Nothing changed: the stored versions are the ones first saved.
        assertEquals(listOf(d, s), store.everyEvent())
    }

    @Test
    fun contactsAreCleanedUpAndSaved() = runTest {
        val c = rec.saveContact(null, "  Др. Олена ", "pediatrician", "+38 (044) 123-45-67", "@dr_olena", "  ")
        assertEquals(
            """{"id":"00000000-0000-4000-8000-000000000001","name":"Др. Олена","role":"pediatrician","phone":"+380441234567",""" +
                """"telegram":"dr_olena","device_id":"dev-a","updated_at":1797969600000,"deleted":false}""",
            WireJson.encodeToString(Contact.serializer(), c),
        )
        clock += 1000
        val changed = rec.saveContact(c, "Др. Олена", "doctor", "", "", "Пн–Пт")
        assertEquals(c.copy(role = "doctor", phone = null, telegram = null, note = "Пн–Пт", updatedAt = clock), changed)
        assertEquals(listOf(changed), store.contacts())
        clock += 1000
        rec.deleteContact(changed)
        assertEquals(emptyList(), store.contacts())
        assertEquals(listOf(true), store.everyContact().map { it.deleted })
    }

    @Test
    fun aBadContactIsNotSaved() = runTest {
        assertEquals(
            FieldError("telegram", "must be a Telegram username without @: 5 to 32 letters, digits or _, a letter first"),
            assertFailsWith<InvalidRecordException> { rec.saveContact(null, "X", "pediatrician", "", "@ab", "") }.error,
        )
        assertEquals(
            FieldError("phone", "must be an optional + and 5 to 20 digits"),
            assertFailsWith<InvalidRecordException> { rec.saveContact(null, "X", "pediatrician", "12-3", "", "") }.error,
        )
        assertEquals(emptyList(), store.everyContact())
    }

    @Test
    fun addChild() = runTest {
        val c = rec.addChild("  Малыш ", "2026-11-30")
        assertEquals(listOf(c), store.everyChild())
        assertEquals("Малыш", c.name)
    }

    @Test
    fun aChildIsMergedIntoAnotherWithAllItsRecords() = runTest {
        // The same baby added on this phone, and found on the server after connecting it.
        val local = rec.addChild("Mila", "2026-12-20", "female")
        val server = rec.addChild("Mila", "2026-12-20", "female")
        val d = rec.diaper(local.id, wet = true, dirty = false)
        clock += 60_000
        val s = rec.startSleep(local.id)
        clock += 60_000
        assertEquals(2, rec.mergeChild(local, server))
        assertEquals(listOf(server), store.children())
        val moved = store.day(server.id, 0, Long.MAX_VALUE)
        assertEquals(setOf(d.id, s.id), moved.map { it.id }.toSet(), "the same records, not copies")
        assertEquals(emptyList(), store.day(local.id, 0, Long.MAX_VALUE))
        assertTrue(moved.all { it.updatedAt == clock && it.deviceId == "dev-a" }, "newer, so they win on the server")
        assertTrue(store.everyChild().any { it.id == local.id && it.deleted })
        assertFailsWith<IllegalArgumentException> { rec.mergeChild(server, server) }
    }

    @Test
    fun aChildsDetailsChangeAndGoToTheServer() = runTest {
        val c = rec.addChild("Mila", null, "female")
        assertEquals("female", c.sex)
        clock += 60_000
        val changed = rec.updateChild(c, " Mila ", "2026-11-20", "male")
        assertEquals(c.id, changed.id)
        assertEquals("Mila", changed.name)
        assertEquals("2026-11-20", changed.birthDate)
        assertEquals("male", changed.sex)
        assertEquals(clock, changed.updatedAt)
        assertEquals(listOf(changed), store.everyChild())
        assertEquals(null, rec.updateChild(changed, "Mila", "2026-11-20", null).sex, "not said any more")
    }

    @Test
    fun aPhotoIsKeptThenMarkedThenDeleted() = runTest {
        val files = PhotoFiles(tmp.newFolder("photos"))
        val r = Recorder(store, now = { clock }, newId = { "00000000-0000-4000-8000-%012d".format(++nextId) }, photoFiles = files)
        val jpeg = "abc".toByteArray()
        val p = r.addPhoto("00000000-0000-4000-8000-000000000099", jpeg)
        assertEquals(
            Photo(
                id = "00000000-0000-4000-8000-000000000001",
                eventId = "00000000-0000-4000-8000-000000000099",
                takenAt = 1_797_969_600_000L,
                sha256 = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
                size = 3,
                deviceId = "dev-a",
                updatedAt = 1_797_969_600_000L,
            ),
            p,
        )
        assertEquals(jpeg.toList(), files.read(p.sha256).toList())
        assertEquals(listOf(p.copy(uploaded = false)), store.everyPhoto())

        clock += 60_000
        val marked = r.markPhoto(p, problem = true, note = "  rash on the cheek ")
        assertEquals(p.copy(problem = true, note = "rash on the cheek", updatedAt = 1_797_969_660_000L), marked)
        clock += 60_000
        assertEquals(p.copy(problem = false, note = null, updatedAt = 1_797_969_720_000L), r.markPhoto(marked, false, " "))

        clock += 60_000
        val gone = r.deletePhoto(p)
        assertEquals(true, gone.deleted)
        assertEquals(emptyList(), store.photos("00000000-0000-4000-8000-000000000099"))
        assertEquals(emptySet(), store.liveShas())
    }

    // A record is at most a day long (the server's rule too). A timer left running for longer
    // can't end now: Stop asks when it ended instead of refusing, saves nothing until then, and
    // keeps the record.

    private val hour = 3_600_000L

    @Test
    fun aSleepOverADayAsksWhenItEndedAndSavesThePickedEnd() = runTest {
        val sleep = rec.startSleep(kid)
        clock += 30 * hour
        assertEquals(sleep.id, assertFailsWith<TooLongException> { rec.stop(sleep) }.event.id)
        assertEquals(listOf(sleep.id), store.running(kid).map { it.id })
        // Nor does a new sleep start over it: it would have to stop the old one first.
        assertFailsWith<TooLongException> { rec.startSleep(kid) }
        assertEquals(1, store.ofType(kid, "sleep").size)

        val end = sleep.startedAt + 9 * hour
        rec.stop(sleep, end)
        assertEquals(end, store.latest(kid, "sleep")?.endedAt)
        assertEquals(emptyList(), store.running(kid))
        rec.startSleep(kid)
        assertEquals(1, store.running(kid).size)
    }

    @Test
    fun thePickedEndIsAfterTheStartAtMostADayLaterAndNotInTheFuture() = runTest {
        val sleep = rec.startSleep(kid)
        clock += 30 * hour
        for (bad in listOf(sleep.startedAt - 60_000, sleep.startedAt + Rules.DAY + 60_000, clock + 60_000)) {
            assertFailsWith<InvalidRecordException> { rec.stop(sleep, bad) }
        }
        assertEquals(listOf(sleep.id), store.running(kid).map { it.id })
        rec.stop(sleep, sleep.startedAt + Rules.DAY)
        assertEquals(Rules.DAY, store.latest(kid, "sleep")!!.let { it.endedAt!! - it.startedAt })
    }

    @Test
    fun theLatestEndIsNowOrADayAfterTheStart() {
        val e = Event(id = "x", childId = kid, type = "sleep", startedAt = clock, payload = kotlinx.serialization.json.JsonObject(emptyMap()), deviceId = "", updatedAt = 0)
        assertEquals(clock + 5 * hour, latestEnd(e, clock + 5 * hour))
        assertEquals(clock + Rules.DAY, latestEnd(e, clock + 30 * hour))
        assertEquals(false, tooLong(e, clock + Rules.DAY))
        assertEquals(true, tooLong(e, clock + Rules.DAY + 1))
        assertEquals(false, tooLong(e.copy(endedAt = clock + hour), clock + 30 * hour))
    }

    @Test
    fun aFeedingAndAWalkOverADayAskToo() = runTest {
        val left = rec.startBreast(kid, Recorder.Side.LEFT)
        val walk = rec.startWalk(kid)
        clock += 25 * hour
        assertFailsWith<TooLongException> { rec.stop(left) }
        // The other side would stop the running feeding first.
        assertFailsWith<TooLongException> { rec.startBreast(kid, Recorder.Side.RIGHT) }
        assertFailsWith<TooLongException> { rec.stop(walk) }
        assertEquals(2, store.running(kid).size)
        rec.stop(left, left.startedAt + 20 * 60_000)
        rec.stop(walk, walk.startedAt + hour)
        assertEquals(emptyList(), store.running(kid))
    }

    @Test
    fun underADayItStopsNowAcrossMidnightAndAfterTheAppStartsAgain() = runTest {
        // 23:00 UTC: the date changes while it runs, and the end keeps its date.
        clock = 1_797_980_400_000L
        val sleep = rec.startSleep(kid)
        // The phone ran out of battery and started again: a new store and recorder on the same records.
        val again = Recorder(LocalStore(db) { clock }, now = { clock })
        clock += 2 * hour
        again.stop(store.running(kid).single())
        assertEquals(2 * hour, store.latest(kid, "sleep")!!.let { it.endedAt!! - it.startedAt })
        assertEquals(sleep.id, store.latest(kid, "sleep")!!.id)

        // Exactly a day still stops now.
        val next = rec.startSleep(kid)
        clock += Rules.DAY
        rec.stop(next)
        assertEquals(Rules.DAY, store.latest(kid, "sleep")!!.let { it.endedAt!! - it.startedAt })
    }
}

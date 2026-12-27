package org.vetalguru.babylog.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.FieldError
import org.vetalguru.babylog.model.Photo

@RunWith(AndroidJUnit4::class)
class LocalStoreTest {
    private val now = 1_797_969_600_000L // 2026-12-22T20:00:00Z
    private val kid = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"
    private lateinit var db: BabyDatabase
    private lateinit var store: LocalStore

    private fun id(n: Int) = "00000000-0000-4000-8000-%012d".format(n)

    private fun sleep(n: Int, start: Long, updated: Long, device: String = "s26", end: Long? = null) = Event(
        id = id(n),
        childId = kid,
        type = "sleep",
        startedAt = start,
        endedAt = end,
        payload = Json.parseToJsonElement("{}"),
        deviceId = device,
        updatedAt = updated,
    )

    private fun diaper(n: Int, at: Long, deleted: Boolean = false) = Event(
        id = id(n), childId = kid, type = "diaper", startedAt = at, endedAt = at,
        payload = Json.parseToJsonElement("""{"wet":true,"dirty":false}"""),
        deviceId = "s26", updatedAt = now, deleted = deleted,
    )

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BabyDatabase::class.java)
            .allowMainThreadQueries()
            .build().asPhone("s26")
        store = LocalStore(db) { now }
    }

    @After
    fun close() = db.close()

    @Test
    fun ofTypeListsOneTypeOldestFirstWithoutDeleted() = runTest {
        val h = 3_600_000L
        store.saveEvent(diaper(3, now - 3 * h))
        store.saveEvent(diaper(4, now - h, deleted = true))
        store.saveEvent(diaper(5, now - 2 * h))
        store.saveEvent(sleep(6, now - 4 * h, now))
        assertEquals(listOf(id(3), id(5)), store.ofType(kid, "diaper").map { it.id })
        assertEquals(listOf(id(6)), store.ofType(kid, "sleep").map { it.id })
        assertEquals(emptyList(), store.ofType("other", "diaper"))
    }

    @Test
    fun savesAValidEvent() = runTest {
        val e = Event(
            id = id(1),
            childId = kid,
            type = "feeding",
            startedAt = now - 600_000,
            payload = Json.parseToJsonElement("""{ "kind": "formula", "amount_ml": 120 }"""),
            deviceId = "s26",
            updatedAt = now,
        )
        store.saveEvent(e)
        assertEquals(
            EventEntity(
                id = id(1), childId = kid, type = "feeding", startedAt = now - 600_000, endedAt = null,
                payload = """{"kind":"formula","amount_ml":120}""", deviceId = "s26", updatedAt = now,
                deleted = false, authorUserId = null, serverSeq = null, pending = false,
            ),
            db.backup().allEvents().single(),
        )
        assertEquals(listOf(e.copy(payload = Json.parseToJsonElement("""{"kind":"formula","amount_ml":120}"""))), store.everyEvent())
    }

    @Test
    fun refusesAnInvalidEventAndStoresNothing() = runTest {
        val bad = Event(
            id = id(1),
            childId = kid,
            type = "feeding",
            startedAt = now,
            payload = Json.parseToJsonElement("""{"kind":"formula","amount_ml":900}"""),
            deviceId = "s26",
            updatedAt = now,
        )
        val ex = assertFailsWith<InvalidRecordException> { store.saveEvent(bad) }
        assertEquals(FieldError("payload.amount_ml", "must be 1 to 500"), ex.error)
        assertEquals(emptyList(), store.everyEvent())
    }

    @Test
    fun latestSkipsDeletedAndOtherTypes() = runTest {
        store.saveEvent(diaper(1, now - 3_000_000))
        store.saveEvent(diaper(2, now - 1_000_000))
        store.saveEvent(diaper(3, now - 500_000, deleted = true))
        store.saveEvent(sleep(4, now - 100_000, now))
        assertEquals(id(2), store.latest(kid, "diaper")?.id)
        assertEquals(id(4), store.latest(kid, "sleep")?.id)
        assertNull(store.latest(kid, "walk"))
    }

    @Test
    fun runningListsTimersWithoutAnEnd() = runTest {
        store.saveEvent(sleep(1, now - 3_600_000, now, end = now - 1_800_000))
        store.saveEvent(sleep(2, now - 600_000, now))
        store.saveEvent(diaper(3, now - 100_000))
        assertEquals(listOf(id(2)), store.running(kid).map { it.id })
    }

    @Test
    fun childrenAreChecked() = runTest {
        val c = Child(id = kid, name = "Малыш", birthDate = "2026-11-30", deviceId = "s26", updatedAt = now)
        store.saveChild(c)
        assertEquals(listOf(c), store.everyChild())
        val bad = c.copy(birthDate = "2026-12-24")
        assertEquals(
            FieldError("birth_date", "must not be in the future"),
            assertFailsWith<InvalidRecordException> { store.saveChild(bad) }.error,
        )
    }

    @Test
    fun dayListsWhatTouchesTheRangeNewestFirst() = runTest {
        val h = 3_600_000L
        val from = now - 4 * h
        store.saveEvent(sleep(1, now - 5 * h, now, end = now - 3 * h)) // ends inside: in
        store.saveEvent(sleep(2, now - 6 * h, now, end = from)) // ends exactly at the start: out
        store.saveEvent(diaper(3, from)) // a moment at the start: in
        store.saveEvent(diaper(4, from - 1)) // a moment before: out
        store.saveEvent(sleep(5, now - 10 * h, now)) // still running: in
        store.saveEvent(diaper(6, now)) // at the end: out
        store.saveEvent(diaper(7, now - h, deleted = true)) // deleted: out
        assertEquals(listOf(id(3), id(1), id(5)), store.day(kid, from, now).map { it.id })
    }

    @Test
    fun contactsAreChecked() = runTest {
        val c = Contact(
            id = "7c3e9a51-2b4d-4f6a-9e8c-1d2f3a4b5c6d",
            name = "Др. Олена",
            role = "pediatrician",
            phone = "+380441234567",
            deviceId = "s26",
            updatedAt = now,
        )
        store.saveContact(c)
        assertEquals(listOf(c), store.everyContact())
        assertEquals(
            FieldError("role", "must be one of pediatrician, doctor, nurse, other"),
            assertFailsWith<InvalidRecordException> { store.saveContact(c.copy(role = "dentist")) }.error,
        )
    }

    private val sha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    private fun photo(n: Int, updated: Long = now, device: String = "s26", sha256: String = sha) = Photo(
        id = id(n),
        eventId = id(1),
        takenAt = now - 60_000,
        sha256 = sha256,
        size = 3,
        deviceId = device,
        updatedAt = updated,
    )

    @Test
    fun photosAreSavedAndListedPerEvent() = runTest {
        store.savePhoto(photo(22))
        store.savePhoto(photo(21).copy(takenAt = now - 120_000))
        store.savePhoto(photo(23).copy(eventId = id(2)))
        assertEquals(listOf(id(21), id(22)), store.photos(id(1)).map { it.id })
        assertEquals(listOf(id(21), id(22), id(23)), store.everyPhoto().map { it.id })
        assertEquals(listOf(false, false), store.photos(id(1)).map { it.uploaded })
        assertEquals(setOf(sha), store.liveShas())
    }

    @Test
    fun anInvalidPhotoIsRefused() = runTest {
        val ex = assertFailsWith<InvalidRecordException> { store.savePhoto(photo(21, sha256 = "ABC")) }
        assertEquals(FieldError("sha256", "must be 64 lower-case hex digits"), ex.error)
        assertEquals(emptyList(), store.everyPhoto())
    }

    @Test
    fun aPhotoKeepsUploadedForTheSameFileOnly() = runTest {
        store.savePhoto(photo(21))
        store.markUploaded(id(21), sha)
        assertEquals(true, store.photo(id(21))?.uploaded)
        // Marked as a problem: same file, still on the server.
        store.savePhoto(photo(21, updated = now + 1000).copy(problem = true))
        assertEquals(true, store.photo(id(21))?.uploaded)
        assertEquals(emptyList(), store.photosNotUploaded())
        // A new file: not on the server.
        val other = "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855"
        store.savePhoto(photo(21, updated = now + 2000, sha256 = other))
        assertEquals(false, store.photo(id(21))?.uploaded)
        assertEquals(listOf(id(21)), store.photosNotUploaded().map { it.id })
        // markUploaded of the old file changes nothing.
        store.markUploaded(id(21), sha)
        assertEquals(false, store.photo(id(21))?.uploaded)
    }

    @Test
    fun theServerSaysWhichFilesItHolds() = runTest {
        store.savePhoto(photo(21))
        val theirs = photo(22, device = "s22").copy(takenAt = now)
        // As LibraryServer does: the marks first, then the records of the same answer.
        store.library.filesOnServer(listOf(photo(21).copy(uploaded = true), theirs.copy(uploaded = true)))
        store.library.records.load(listOf(LibraryRecords.of(store.library.home, theirs)))
        assertEquals(listOf(id(22), id(21)), store.photosUploaded().map { it.id })
        // Another server, which has the record but not the file.
        store.library.filesOnServer(listOf(photo(21).copy(uploaded = false)))
        assertEquals(listOf(id(21)), store.photosNotUploaded().map { it.id })
    }

    @Test
    fun aVersionFromTheOtherPhoneReplacesAnOlderOne() = runTest {
        store.saveEvent(sleep(1, now - 3_600_000, now))
        store.receive(sleep(1, now - 3_600_000, now - 1000, device = "s22"))
        assertEquals("s26", store.latest(kid, "sleep")?.deviceId)
        val theirs = sleep(1, now - 3_600_000, now + 1000, device = "s22", end = now - 60_000)
        store.receive(theirs)
        assertEquals(listOf(theirs), store.everyEvent())
        // The phone's clock is behind: a change made after seeing theirs still wins.
        val mine = store.saveEvent(theirs.copy(endedAt = now - 30_000))
        assertEquals(now + 1001, mine.updatedAt)
        assertEquals(listOf(mine), store.everyEvent())
    }
}

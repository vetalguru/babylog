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
            .build()
        store = LocalStore(db) { now }
    }

    @After
    fun close() = db.close()

    @Test
    fun savesAValidEventAsPending() = runTest {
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
                deleted = false, authorUserId = null, serverSeq = null, pending = true,
            ),
            db.records().event(id(1)),
        )
        assertEquals(listOf(e.copy(payload = Json.parseToJsonElement("""{"kind":"formula","amount_ml":120}"""))), store.pendingEvents())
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
        assertNull(db.records().event(id(1)))
    }

    @Test
    fun serverEchoClearsPendingAndSetsServerFields() = runTest {
        val e = sleep(1, now - 3_600_000, now)
        store.saveEvent(e)
        store.applyFromServer(emptyList(), listOf(e.copy(authorUserId = 1, serverSeq = 7)), cursor = 7)
        assertEquals(e.toEntity(pending = false).copy(authorUserId = 1, serverSeq = 7), db.records().event(id(1)))
        assertEquals(emptyList(), store.pendingEvents())
        assertEquals(7L, store.cursor())
    }

    @Test
    fun newerServerVersionReplacesThePendingOne() = runTest {
        store.saveEvent(sleep(1, now - 3_600_000, now - 1000))
        val theirs = sleep(1, now - 3_600_000, now, device = "s22", end = now - 60_000).copy(serverSeq = 3)
        store.applyFromServer(emptyList(), listOf(theirs), cursor = 3)
        assertEquals(theirs.toEntity(pending = false), db.records().event(id(1)))
    }

    @Test
    fun tieGoesToTheLargerDeviceId() = runTest {
        store.saveEvent(sleep(1, now - 3_600_000, now, device = "s26"))
        // Same updated_at, smaller device id: the local change stays pending.
        store.applyFromServer(emptyList(), listOf(sleep(1, now - 3_600_000, now, device = "s22").copy(serverSeq = 2)), cursor = 2)
        assertEquals(sleep(1, now - 3_600_000, now, device = "s26").toEntity(pending = true), db.records().event(id(1)))
        // Same updated_at, larger device id: the server's version wins.
        val s27 = sleep(1, now - 3_600_000, now, device = "s27").copy(serverSeq = 3)
        store.applyFromServer(emptyList(), listOf(s27), cursor = 3)
        assertEquals(s27.toEntity(pending = false), db.records().event(id(1)))
    }

    @Test
    fun olderServerVersionLeavesALaterLocalChangePending() = runTest {
        val mine = sleep(1, now - 3_600_000, now, end = now - 60_000)
        store.saveEvent(mine)
        store.applyFromServer(emptyList(), listOf(sleep(1, now - 3_600_000, now - 5000).copy(serverSeq = 4)), cursor = 4)
        assertEquals(mine.toEntity(pending = true), db.records().event(id(1)))
        assertEquals(4L, store.cursor())
    }

    @Test
    fun recordsFromTheOtherPhoneAreStoredAsSynced() = runTest {
        val theirs = diaper(5, now - 1000).copy(deviceId = "s22", authorUserId = 2, serverSeq = 9)
        store.applyFromServer(emptyList(), listOf(theirs), cursor = 9)
        assertEquals(theirs.toEntity(pending = false), db.records().event(id(5)))
        assertEquals(emptyList(), store.pendingEvents())
    }

    @Test
    fun cursorStartsAtZeroAndNeverMovesBack() = runTest {
        assertEquals(0L, store.cursor())
        store.applyFromServer(emptyList(), emptyList(), cursor = 12)
        store.applyFromServer(emptyList(), emptyList(), cursor = 5)
        assertEquals(12L, store.cursor())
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
    fun childrenAreCheckedAndMergedTheSameWay() = runTest {
        val c = Child(id = kid, name = "Малыш", birthDate = "2026-11-30", deviceId = "s26", updatedAt = now)
        store.saveChild(c)
        assertEquals(listOf(c), store.pendingChildren())
        val bad = c.copy(birthDate = "2026-12-24")
        assertEquals(
            FieldError("birth_date", "must not be in the future"),
            assertFailsWith<InvalidRecordException> { store.saveChild(bad) }.error,
        )
        store.applyFromServer(listOf(c.copy(serverSeq = 1)), emptyList(), cursor = 1)
        assertEquals(c.copy(serverSeq = 1).toEntity(pending = false), db.records().child(kid))
        assertEquals(emptyList(), store.pendingChildren())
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
    fun contactsAreCheckedAndMergedTheSameWay() = runTest {
        val c = Contact(
            id = "7c3e9a51-2b4d-4f6a-9e8c-1d2f3a4b5c6d",
            name = "Др. Олена",
            role = "pediatrician",
            phone = "+380441234567",
            deviceId = "s26",
            updatedAt = now,
        )
        store.saveContact(c)
        assertEquals(listOf(c), store.pendingContacts())
        assertEquals(
            FieldError("role", "must be one of pediatrician, doctor, nurse, other"),
            assertFailsWith<InvalidRecordException> { store.saveContact(c.copy(role = "dentist")) }.error,
        )
        // An older server version leaves the local change pending ...
        store.applyFromServer(emptyList(), emptyList(), 1, listOf(c.copy(phone = "+380000000000", updatedAt = now - 1, serverSeq = 1)))
        assertEquals(listOf(c), store.pendingContacts())
        // ... the accepted one clears it, and a newer one from the other phone replaces it.
        store.applyFromServer(emptyList(), emptyList(), 2, listOf(c.copy(serverSeq = 2)))
        assertEquals(emptyList(), store.pendingContacts())
        val theirs = c.copy(telegram = "dr_olena", deviceId = "s22", updatedAt = now + 1, serverSeq = 3)
        store.applyFromServer(emptyList(), emptyList(), 3, listOf(theirs))
        assertEquals(listOf(theirs), store.contacts())
        assertEquals(3L, store.cursor())
    }

    @Test
    fun olderThanMatchesTheServersOrder() {
        assertEquals(true, LocalStore.olderThan(1, "b", 2, "a"))
        assertEquals(false, LocalStore.olderThan(2, "a", 1, "b"))
        assertEquals(true, LocalStore.olderThan(1, "a", 1, "b"))
        assertEquals(false, LocalStore.olderThan(1, "b", 1, "a"))
        assertEquals(false, LocalStore.olderThan(1, "a", 1, "a"))
    }
}

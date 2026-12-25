package org.vetalguru.babylog.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.Backup
import org.vetalguru.babylog.record.BackupFile

/** A copy of everything in a file, and back: the only second copy without a server. */
@RunWith(AndroidJUnit4::class)
class BackupStoreTest {
    private val now = 1_797_969_600_000L // 2026-12-22T20:00:00Z
    private val kid = Child(id = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f", name = "Mila", birthDate = "2026-12-20", sex = "female", deviceId = "s26", updatedAt = now)
    private val nurse = Contact(id = "6a6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f", name = "Nurse", role = "nurse", phone = "+380441234567", deviceId = "s26", updatedAt = now)
    private lateinit var db: BabyDatabase
    private lateinit var other: BabyDatabase
    private lateinit var store: LocalStore

    private fun id(n: Int) = "00000000-0000-4000-8000-%012d".format(n)

    private fun diaper(n: Int, at: Long, updated: Long = now, deleted: Boolean = false, device: String = "s26") = Event(
        id = id(n), childId = kid.id, type = "diaper", startedAt = at, endedAt = at,
        payload = Json.parseToJsonElement("""{"wet":true,"dirty":false}"""),
        deviceId = device, updatedAt = updated, deleted = deleted,
    )

    private fun memory() = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BabyDatabase::class.java)
        .allowMainThreadQueries().build()

    @Before
    fun open() {
        db = memory()
        other = memory()
        store = LocalStore(db) { now }
    }

    @After
    fun close() {
        db.close()
        other.close()
    }

    @Test
    fun aCopyHoldsEverythingAndRestoresIntoAFreshInstall() = runTest {
        store.saveChild(kid)
        store.saveContact(nurse)
        store.saveEvent(diaper(1, now - 3_600_000))
        store.saveEvent(diaper(2, now - 7_200_000, deleted = true))

        val text = Backup.encode(Backup.export(store.backups(), now))
        val file = Backup.decode(text)
        assertEquals(listOf(kid), file.children)
        assertEquals(listOf(nurse), file.contacts)
        assertEquals(listOf(id(2), id(1)), file.events.map { it.id }, "deleted ones too, oldest first")

        // A new install: empty, then the copy.
        val fresh = LocalStore(other) { now }
        assertEquals(BackupStore.Restored(added = 4, updated = 0, kept = 0, refused = 0), Backup.restore(fresh.backups(), file) { true })
        assertEquals(listOf(kid), fresh.children())
        assertEquals(listOf(nurse), fresh.contacts())
        assertEquals(listOf(diaper(1, now - 3_600_000)), fresh.day(kid.id, 0, Long.MAX_VALUE))
        // All of it waits for a server, which takes an identical version as already there.
        assertEquals(2, fresh.pendingEvents().size)
        assertEquals(listOf(kid), fresh.pendingChildren())
        // Loading the same copy again changes nothing.
        assertEquals(BackupStore.Restored(added = 0, updated = 0, kept = 4, refused = 0), Backup.restore(fresh.backups(), file) { true })
    }

    @Test
    fun aNewerRecordOnThePhoneWinsAndBadRecordsAreRefused() = runTest {
        store.saveChild(kid)
        store.saveEvent(diaper(1, now - 3_600_000, updated = now - 10))
        store.saveEvent(diaper(2, now - 3_600_000, updated = now))
        val file = BackupFile(
            exportedAt = now,
            children = listOf(kid),
            events = listOf(
                diaper(1, now - 1_800_000, updated = now), // newer than the phone's: replaces it
                diaper(2, now - 1_800_000, updated = now - 10), // older: the phone's stays
                diaper(3, now - 1_800_000).copy(id = "not-a-uuid"), // breaks the rules
            ),
        )
        assertEquals(BackupStore.Restored(added = 0, updated = 1, kept = 2, refused = 1), Backup.restore(store.backups(), file) { true })
        val day = store.day(kid.id, 0, Long.MAX_VALUE).associateBy { it.id }
        assertEquals(now - 1_800_000, day.getValue(id(1)).startedAt)
        assertEquals(now - 3_600_000, day.getValue(id(2)).startedAt)
    }

    @Test
    fun onlyABabylogCopyIsRead() {
        assertFailsWith<Backup.NotABackup> { Backup.decode("not json") }
        assertFailsWith<Backup.NotABackup> { Backup.decode("""{"format":"other","version":1,"exported_at":1}""") }
        assertFailsWith<Backup.NotABackup> { Backup.decode("""{"format":"babylog-backup","version":2,"exported_at":1}""") }
        assertEquals(BackupFile(exportedAt = 1), Backup.decode("""{"format":"babylog-backup","version":1,"exported_at":1,"later":true}"""))
        // 23:00 UTC on Dec 22 is already Dec 23 in Kyiv: the name follows the phone's day.
        val lateEvening = now + 3 * 3_600_000L
        assertEquals("babylog-2026-12-23.json", Backup.fileName(lateEvening, ZoneId.of("Europe/Kyiv")))
        assertEquals("babylog-2026-12-22.json", Backup.fileName(lateEvening, ZoneOffset.UTC))
    }
}

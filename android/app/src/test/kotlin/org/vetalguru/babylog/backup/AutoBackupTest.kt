package org.vetalguru.babylog.backup

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.IOException
import java.time.ZoneId
import java.time.ZoneOffset
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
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
import org.vetalguru.babylog.data.BackupStore
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.data.asPhone
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.Photo
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.babylog.record.Backup

/** The automatic copy into a folder outside the app, and loading it into a new install. */
@RunWith(AndroidJUnit4::class)
class AutoBackupTest {
    @get:Rule val tmp = TemporaryFolder()

    private var clock = 1_797_969_600_000L // 2026-12-22T20:00:00Z
    private val kid = Child(id = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f", name = "Mila", birthDate = "2026-12-20", sex = "female", deviceId = "s26", updatedAt = clock)
    private val phoneA = "1a2b3c4d-0000-4000-8000-000000000001"
    private val phoneB = "9f8e7d6c-0000-4000-8000-000000000002"
    private lateinit var db: BabyDatabase
    private lateinit var other: BabyDatabase
    private lateinit var store: LocalStore
    private lateinit var photos: PhotoFiles
    private val folder = MemoryFolder()

    private fun id(n: Int) = "00000000-0000-4000-8000-%012d".format(n)

    private fun diaper(n: Int, at: Long) = Event(
        id = id(n),
        childId = kid.id,
        type = "diaper",
        startedAt = at,
        endedAt = at,
        payload = Json.parseToJsonElement("""{"wet":true,"dirty":false}"""),
        deviceId = "s26",
        updatedAt = clock,
    )

    private fun memory() = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BabyDatabase::class.java)
        .allowMainThreadQueries().build().asPhone("s26")

    private fun auto(s: BackupStore = store.backups(), files: PhotoFiles = photos, device: String = phoneA, f: BackupFolder = folder) = AutoBackup(s, files, f, device, { clock }, ZoneOffset.UTC)

    @Before
    fun open() {
        db = memory()
        other = memory()
        store = LocalStore(db) { clock }
        photos = PhotoFiles(tmp.newFolder("photos"))
    }

    @After
    fun close() {
        db.close()
        other.close()
    }

    @Test
    fun copiesTheFolderRenamedAreKeptAndClearedLikeAnyAndTheNewestLoads() = runTest {
        folder.lengthen = true
        store.saveChild(kid)
        store.saveEvent(diaper(1, clock - 3_600_000))
        var last = auto().run(null)
        assertEquals(listOf("babylog-auto-1a2b3c4d-2026-12-22-200000-n2.json.gz.json"), folder.files.keys.toList())

        clock += 60_000
        assertNull(auto().run(last.hash).written, "nothing changed: no new copy, though the name was lengthened")

        for (n in 2..15) {
            clock += 60_000
            store.saveEvent(diaper(n, clock))
            last = auto().run(last.hash)
        }
        assertEquals(Retention.LATEST, folder.files.size, "the extra copies are cleared by the usual rules")
        assertTrue(folder.files.keys.all { it.endsWith(".json.gz.json") })

        // A copy with the proper name, older than the newest renamed one: the newest by time loads.
        folder.lengthen = false
        folder.put("babylog-auto-1a2b3c4d-2026-12-22-195900-n1.json.gz", "x", 0)
        val found = assertNotNull(auto().newest())
        assertEquals(folder.files.entries.maxBy { it.value.second }.key, found.name)
        assertEquals(16, Backup.liveCount(found.file))
    }

    @Test
    fun aCopyIsWrittenAfterAChangeAndOnlyThen() = runTest {
        store.saveChild(kid)
        store.saveEvent(diaper(1, clock - 3_600_000))
        val first = auto().run(null)
        assertEquals("babylog-auto-1a2b3c4d-2026-12-22-200000-n2.json.gz", first.written)

        clock += 60_000
        val same = auto().run(first.hash)
        assertNull(same.written, "nothing changed, nothing written")
        assertEquals(first.hash, same.hash, "the time of the copy is not part of the data")

        store.saveEvent(diaper(2, clock))
        val next = auto().run(same.hash)
        assertEquals("babylog-auto-1a2b3c4d-2026-12-22-200100-n3.json.gz", next.written)
        assertEquals(2, folder.files.size, "a new file each time: the one before stays whole")
        assertTrue(next.hash != first.hash)

        // The copy written last is gone (deleted by hand): the next run writes one even though nothing changed.
        folder.files.clear()
        assertNotNull(auto().run(next.hash).written)
    }

    @Test
    fun eachPhoneKeepsItsNewestTenAndLeavesTheOtherPhonesCopies() = runTest {
        store.saveChild(kid)
        folder.put("babylog-auto-9f8e7d6c-2026-12-01-080000.json", "{}", 1)
        folder.put("babylog-2026-12-20.json", "{}", 2)
        var hash: String? = null
        for (n in 1..12) {
            store.saveEvent(diaper(n, clock - n))
            hash = auto().run(hash).hash
            clock += 1_000
        }
        val mine = folder.files.keys.filter { it.startsWith(AutoBackup.prefix(phoneA)) }
        assertEquals(Retention.LATEST, mine.size, "all from one day: the newest 10")
        assertEquals("babylog-auto-1a2b3c4d-2026-12-22-200002-n4.json.gz", mine.first(), "the two oldest went")
        assertTrue("babylog-auto-9f8e7d6c-2026-12-01-080000.json" in folder.files, "the other phone's copy stays")
        assertTrue("babylog-2026-12-20.json" in folder.files, "a copy saved by hand stays")
        assertEquals("babylog-auto-9f8e7d6c-", AutoBackup.prefix(phoneB))
    }

    @Test
    fun aNewInstallLoadsTheNewestCopyWithItsPhotos() = runTest {
        store.saveChild(kid)
        store.saveEvent(diaper(1, clock - 3_600_000))
        val jpeg = byteArrayOf(-1, -40, -1, 1, 2, 3, -1, -39)
        val sha = photos.write(jpeg)
        store.savePhoto(Photo(id = id(9), eventId = id(1), takenAt = clock - 3_600_000, sha256 = sha, size = jpeg.size.toLong(), deviceId = "s26", updatedAt = clock))
        auto().run(null)
        // A newer file that is cut off, and an older one: the newest that reads wins.
        folder.put("babylog-auto-1a2b3c4d-2026-12-23-090000.json", """{"format":"babylog-backup","vers""", Long.MAX_VALUE)
        folder.put("babylog-2026-12-01.json", "{}", 0)

        val freshStore = LocalStore(other) { clock }
        val freshPhotos = PhotoFiles(tmp.newFolder("fresh"))
        val restoring = auto(freshStore.backups(), freshPhotos, device = phoneB)
        val found = assertNotNull(restoring.newest())
        assertEquals("babylog-auto-1a2b3c4d-2026-12-22-200000-n3.json.gz", found.name)
        assertEquals(BackupStore.Restored(added = 3, updated = 0, kept = 0, refused = 0), restoring.restore(found))
        assertEquals(listOf(kid), freshStore.children())
        assertEquals(listOf(id(9)), freshStore.photos(id(1)).map { it.id })
        assertContentEquals(jpeg, freshPhotos.read(sha), "the photo file came back from photos/")
    }

    @Test
    fun aPhotoWhoseFileIsMissingOrWrongStaysOut() = runTest {
        store.saveChild(kid)
        store.saveEvent(diaper(1, clock))
        val jpeg = byteArrayOf(1, 2, 3)
        val sha = photos.write(jpeg)
        store.savePhoto(Photo(id = id(9), eventId = id(1), takenAt = clock, sha256 = sha, size = 3, deviceId = "s26", updatedAt = clock))
        auto().run(null)
        folder.dir(AutoBackup.PHOTOS).write("$sha.jpg", byteArrayOf(9, 9, 9))

        val fresh = LocalStore(other) { clock }
        val restoring = auto(fresh.backups(), PhotoFiles(tmp.newFolder("fresh")))
        val r = restoring.restore(assertNotNull(restoring.newest()))
        assertEquals(1, r.refused, "a file that doesn't match its name is not taken, nor its record")
        assertEquals(emptyList(), fresh.photos(id(1)))
        assertEquals(1, fresh.day(kid.id, 0, Long.MAX_VALUE).size)
    }

    @Test
    fun aSharpDropOfRecordsKeepsTheFullCopy() = runTest {
        store.saveChild(kid)
        for (n in 1..50) store.saveEvent(diaper(n, clock - n * 60_000L))
        val full = auto().run(null)
        assertEquals("babylog-auto-1a2b3c4d-2026-12-22-200000-n51.json.gz", full.written)
        assertNull(full.drop)
        // 40 records gone at once (a mistake, or a bug): the copy is written, and the drop is reported.
        clock += 1_000
        for (n in 1..40) store.saveEvent(diaper(n, clock - n * 60_000L).copy(deleted = true, updatedAt = clock))
        val after = auto().run(full.hash)
        assertEquals(51 to 11, after.drop)
        // Many copies later, the full one is still there.
        var hash = after.hash
        for (n in 51..70) {
            clock += 1_000
            store.saveEvent(diaper(n, clock))
            val s = auto().run(hash)
            assertNull(s.drop, "a few records more is no drop")
            hash = s.hash
        }
        assertTrue(full.written!! in folder.files, "the copy with the most records stays")
        assertEquals(Retention.LATEST + 1, folder.files.size)
    }

    @Test
    fun theCopyIsCompressedAndAPlainOneStillReads() = runTest {
        store.saveChild(kid)
        for (n in 1..200) store.saveEvent(diaper(n, clock - n * 60_000L))
        val saved = auto().run(null)
        val bytes = folder.read(saved.written!!)
        assertTrue(bytes.size * 5 < saved.size, "gzip: ${bytes.size} bytes for ${saved.size}")
        assertEquals(201, Backup.liveCount(Backup.decodeBytes(bytes)))
        assertEquals(201, Backup.liveCount(Backup.decodeBytes(Backup.encode(Backup.decodeBytes(bytes)).toByteArray())))
        assertFailsWith<Backup.NotABackup> { Backup.decodeBytes(byteArrayOf(0x1f, 0x8b.toByte(), 1, 2)) }
    }

    @Test
    fun aFolderThatCantBeReachedFails() = runTest {
        store.saveChild(kid)
        folder.broken = true
        assertFailsWith<IOException> { auto().run(null) }
        assertFailsWith<IOException> { auto().newest() }
        folder.broken = false
        assertNull(auto().newest(), "an empty folder has no copy")
    }

    @Test
    fun aCopyFrom040LoadsIntoThisVersion() = runTest {
        // Written by babylog 0.4.0 ("Save a copy"): no photos field.
        val v040 = """
            {"format":"babylog-backup","version":1,"exported_at":1797969600000,
             "children":[{"id":"${kid.id}","name":"Mila","birth_date":"2026-12-20","sex":"female","device_id":"s26","updated_at":1797969600000,"deleted":false}],
             "events":[{"id":"${id(1)}","child_id":"${kid.id}","type":"diaper","started_at":1797966000000,"ended_at":1797966000000,
                        "payload":{"wet":true,"dirty":false},"device_id":"s26","updated_at":1797969600000,"deleted":false}],
             "contacts":[]}
        """.trimIndent()
        folder.put("babylog-2026-12-22.json", v040, 5)
        val found = assertNotNull(auto().newest())
        assertEquals(emptyList(), found.file.photos)
        assertEquals(BackupStore.Restored(added = 2, updated = 0, kept = 0, refused = 0), auto().restore(found))
        assertEquals(listOf(kid), store.children())
        assertEquals(listOf(id(1)), store.day(kid.id, 0, Long.MAX_VALUE).map { it.id })
    }

    @Test
    fun copyNamesFollowThePhonesClock() {
        assertEquals("babylog-auto-1a2b3c4d-2026-12-22-220000-n7.json.gz", AutoBackup.autoName(phoneA, clock, ZoneId.of("Europe/Kyiv"), 7))
        assertEquals("babylog-auto-abc-", AutoBackup.prefix("a-b-c"))
    }
}

package org.vetalguru.babylog.backup

import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.data.asPhone
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.babylog.record.Backup
import org.vetalguru.babylog.record.ChartPeriod
import org.vetalguru.babylog.ui.loadDiary
import org.vetalguru.babylog.ui.loadNow

/**
 * Five years of records, 24 a day, as a phone without a server keeps them:
 * nothing is lost through the copy and back, the copy stays small, and the
 * screens that refresh every 30 seconds stay quick.
 */
@RunWith(AndroidJUnit4::class)
class YearsOfRecordsTest {
    @get:Rule val tmp = TemporaryFolder()

    private val now = 1_797_969_600_000L // 2026-12-22T20:00:00Z
    private val day = 86_400_000L
    private val days = 5 * 365
    private val born = now - days * day
    private val kid = Child(id = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f", name = "Mila", birthDate = "2021-12-23", sex = "female", deviceId = "s26", updatedAt = born)
    private lateinit var db: BabyDatabase
    private lateinit var fresh: BabyDatabase

    private fun memory() = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BabyDatabase::class.java).allowMainThreadQueries().build().asPhone("s26")

    private var n = 0L

    private fun event(type: String, at: Long, end: Long?, payload: String) = Event(
        id = "%08x-0000-4000-8000-%012x".format(n.toInt(), n++),
        childId = kid.id,
        type = type,
        startedAt = at,
        endedAt = end,
        payload = Json.parseToJsonElement(payload),
        deviceId = "s26",
        updatedAt = at,
    )

    /** One day: 8 breast feedings, 12 diapers, 4 sleeps. */
    private fun dayOf(start: Long): List<Event> = buildList {
        for (i in 0 until 8) {
            val at = start + i * 3 * 3_600_000L
            add(event("feeding", at, at + 20 * 60_000L, """{"kind":"breast","side":"${if (i % 2 == 0) "left" else "right"}"}"""))
        }
        for (i in 0 until 12) {
            val at = start + i * 2 * 3_600_000L + 30 * 60_000L
            add(event("diaper", at, at, """{"wet":true,"dirty":${i % 3 == 0}}"""))
        }
        for (i in 0 until 4) {
            val at = start + i * 6 * 3_600_000L + 60 * 60_000L
            add(event("sleep", at, at + 90 * 60_000L, "{}"))
        }
    }

    private fun fillAsBefore(sql: SupportSQLiteDatabase) {
        sql.beginTransaction()
        sql.execSQL("INSERT INTO children VALUES (?, ?, ?, ?, 's26', ?, 0, NULL, 1)", arrayOf<Any?>(kid.id, kid.name, kid.birthDate, kid.sex, kid.updatedAt))
        for (d in 0 until days) {
            for (e in dayOf(born + d * day)) {
                sql.execSQL(
                    "INSERT INTO events VALUES (?, ?, ?, ?, ?, ?, 's26', ?, 0, NULL, NULL, 1)",
                    arrayOf<Any?>(e.id, e.childId, e.type, e.startedAt, e.endedAt, e.payload.toString(), e.updatedAt),
                )
            }
        }
        sql.setTransactionSuccessful()
        sql.endTransaction()
    }

    private inline fun <T> timed(what: String, block: () -> T): Pair<T, Long> {
        val t0 = System.nanoTime()
        val r = block()
        val ms = (System.nanoTime() - t0) / 1_000_000
        println("years: $what took $ms ms")
        return r to ms
    }

    @Before
    fun open() {
        db = memory()
        fresh = memory()
    }

    @After
    fun close() {
        db.close()
        fresh.close()
    }

    @Test
    fun fiveYearsOfRecordsStayWholeAndQuick() = runTest(timeout = 10.minutes) {
        val store = LocalStore(db) { now }
        val total = days * 24
        // As 0.8.0 left them, and then the first start of this version.
        timed("filling the database") { fillAsBefore(db.openHelper.writableDatabase) }
        val before = store.backups().everything()
        val (_, overMs) = timed("bringing the records over to the library") { store.prepare() }
        assertTrue(overMs < 120_000, "over in $overMs ms")
        assertEquals(total + 1, store.library.records.all(deleted = null).size)
        assertEquals(before, store.backups().everything(), "what the screens read is as it was")
        val folder = MemoryFolder()
        val auto = AutoBackup(store.backups(), PhotoFiles(tmp.newFolder("p")), folder, "1a2b3c4d", { now }, ZoneOffset.UTC)
        val (saved, saveMs) = timed("the automatic copy") { auto.run(null) }
        val name = assertNotNull(saved.written)
        assertTrue(name.endsWith("-n${total + 1}.json.gz"), name)
        val gz = folder.read(name).size
        println("years: copy $gz bytes compressed, ${saved.size} bytes of JSON")
        assertTrue(saved.size > AutoBackupWorker.BIG_BYTES, "five years is a big copy: written less often")
        assertTrue(gz * 8 < saved.size, "compressed well: $gz of ${saved.size}")
        assertTrue(saveMs < 60_000, "copy in $saveMs ms")

        // A new install: the copy back, every record.
        val freshStore = LocalStore(fresh) { now }
        val restoring = AutoBackup(freshStore.backups(), PhotoFiles(tmp.newFolder("q")), folder, "9f8e7d6c", { now }, ZoneOffset.UTC)
        val (r, loadMs) = timed("loading the copy") { restoring.restore(assertNotNull(restoring.newest())) }
        assertEquals(total + 1, r.added)
        assertEquals(0, r.refused)
        assertTrue(loadMs < 120_000, "load in $loadMs ms")
        assertEquals(total, Backup.liveCount(Backup.export(freshStore.backups(), now)) - 1)

        // The screens: the Now tab every 30 seconds, the whole-history chart, a day long ago in the diary.
        loadNow(freshStore, now, ZoneOffset.UTC, kid.id)
        val (state, nowMs) = timed("the Now tab") { loadNow(freshStore, now, ZoneOffset.UTC, kid.id) }
        assertEquals("left", state.nextBreast, "the last feeding of the day was on the right")
        assertTrue(nowMs < 3_000, "Now tab in $nowMs ms")
        val (all, allMs) = timed("the whole-history chart") { loadNow(freshStore, now, ZoneOffset.UTC, kid.id, ChartPeriod.ALL) }
        assertEquals(total.toLong() / 3, all.charts.bars.sumOf { it.summary.feedings.toLong() }, "every feeding counted once")
        assertTrue(allMs < 15_000, "whole-history chart in $allMs ms")
        val (diary, diaryMs) = timed("a diary day four years back") { loadDiary(freshStore, kid.id, 4 * 365, now, ZoneOffset.UTC) }
        assertEquals(24, diary.events.size)
        assertTrue(diaryMs < 2_000, "diary in $diaryMs ms")
    }
}

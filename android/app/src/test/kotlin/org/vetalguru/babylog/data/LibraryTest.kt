package org.vetalguru.babylog.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.offlinesync.Db

/** The first start after 0.8.0: every record of the old tables is in the library as it was, or nothing has changed. */
@RunWith(AndroidJUnit4::class)
class LibraryTest {
    private val now = 1_797_969_600_000L // 2026-12-22T20:00:00Z
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val name = "library-test.db"
    private val kid = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"
    private val sha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val db = Room.databaseBuilder(context, BabyDatabase::class.java, name).allowMainThreadQueries().build()

    private fun id(n: Int) = "00000000-0000-4000-8000-%012d".format(n)

    /** What 0.8.0 had on a phone: sent to the server or not, deleted, from the other phone, with and without the optional fields. */
    private fun fill() {
        val sql = db.openHelper.writableDatabase
        listOf(
            "INSERT INTO children VALUES ('$kid', 'Малыш \"М\"', '2026-11-30', 'female', 's26', $now, 0, 1, 0)",
            "INSERT INTO children VALUES ('${id(90)}', 'Old', NULL, NULL, 's22', ${now - 5}, 1, NULL, 1)",
            "INSERT INTO events VALUES ('${id(1)}', '$kid', 'feeding', ${now - 9000}, ${now - 9000}, '{\"kind\":\"formula\",\"amount_ml\":120}', 's26', $now, 0, 1, 2, 0)",
            "INSERT INTO events VALUES ('${id(2)}', '$kid', 'sleep', ${now - 8000}, NULL, '{}', 's22', ${now - 8000}, 0, 2, 3, 0)",
            "INSERT INTO events VALUES ('${id(3)}', '$kid', 'health', ${now - 7000}, ${now - 7000}, '{\"kind\":\"fever\",\"temperature_c\":38.20,\"note\":\"a\\\\b ''c''\"}', 's26', $now, 1, NULL, NULL, 1)",
            "INSERT INTO contacts VALUES ('${id(4)}', 'Др. Олена', 'pediatrician', '+380441234567', NULL, 'Пн–Пт', 's26', $now, 0, 4, 0)",
            "INSERT INTO photos VALUES ('${id(5)}', '${id(1)}', ${now - 6000}, 1, 'rash', '$sha', 3, 1, 's26', $now, 0, 5, 0)",
            "INSERT INTO photos VALUES ('${id(6)}', '${id(1)}', ${now - 5000}, 0, NULL, '$sha', 3, 0, 's26', $now, 1, NULL, 1)",
            "INSERT INTO sync_state VALUES (1, 42)",
        ).forEach(sql::execSQL)
    }

    @After
    fun close() {
        db.close()
        context.deleteDatabase(name)
    }

    @Test
    fun everythingComesOverAsItWas() = runTest {
        fill()
        val store = LocalStore(db) { now }
        val before = store.backups().everything()
        store.prepare()
        assertEquals(before, store.backups().everything(), "the tables the screens read are not touched")
        val all = store.library.records.all(deleted = null)
        assertEquals(8, all.size)
        val events = all.filter { it.kind == LibraryRecords.EVENT }.map(LibraryRecords::event).associateBy { it.id }
        for (e in before.events) assertEquals(e.copy(authorUserId = null, serverSeq = null), events[e.id])
        assertEquals("""{"kind":"fever","temperature_c":38.20,"note":"a\\b 'c'"}""", events.getValue(id(3)).payload.toString())

        // The next start changes nothing, and a change goes on from the old version.
        val again = LocalStore(db) { now }
        assertEquals(store.library.home, again.library.home)
        val stopped = again.saveEvent(again.running(kid).single().copy(endedAt = now))
        assertEquals(listOf(stopped), again.ofType(kid, "sleep"))
        assertEquals(8, again.library.records.all(deleted = null).size)
        // A photo keeps the server's word about its file.
        again.savePhoto(again.photo(id(5))!!.copy(problem = false))
        assertEquals(listOf(id(5)), again.photosUploaded().map { it.id })
    }

    @Test
    fun aFailureInTheMiddleLeavesTheOldRecordsWhole() = runTest {
        fill()
        val before = LocalStore(db) { now }.backups().everything()
        val sql = SupportDb(db.openHelper.writableDatabase)
        var tries = 0
        while (true) {
            val failing = FailingDb(sql, after = tries)
            val done = runCatching { Library(failing) { now } }
            assertEquals(before, LocalStore(db) { now }.backups().everything(), "after $tries statements")
            if (done.isSuccess) break
            assertFailsWith<IOException> { done.getOrThrow() }
            tries++
        }
        assertTrue(tries > 2 * 8, "every record is two statements, and each of them failed once: $tries")
        assertEquals(8, Library(sql) { now }.records.all(deleted = null).size)
    }

    private class FailingDb(private val db: Db, private val after: Int) : Db by db {
        private var done = 0

        override fun exec(sql: String, vararg args: Any?) {
            if (done++ == after) throw IOException("disk I/O error")
            db.exec(sql, *args)
        }
    }

    @Test
    fun aDatabaseOfThisVersionIsWholeWhenOpenedByItself() = runTest {
        LocalStore(db) { now }.saveContact(contact())
        db.close()
        SQLiteDatabase.openDatabase(context.getDatabasePath(name).path, null, SQLiteDatabase.OPEN_READONLY).use { raw ->
            raw.rawQuery("SELECT (SELECT count(*) FROM contacts), (SELECT count(*) FROM os_records)", null).use {
                it.moveToFirst()
                assertEquals(listOf(1, 1), listOf(it.getInt(0), it.getInt(1)))
            }
            assertEquals(3, raw.version, "no Room migration: the tables of the screens are the same")
        }
    }

    private fun contact() = org.vetalguru.babylog.model.Contact(id(9), "Nurse", "nurse", deviceId = "", updatedAt = 0)
}

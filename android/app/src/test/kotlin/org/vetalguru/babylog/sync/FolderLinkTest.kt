package org.vetalguru.babylog.sync

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.io.IOException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.data.everyEvent
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.babylog.record.Recorder
import org.vetalguru.offlinesync.LocalFolder
import org.vetalguru.offlinesync.Storage
import org.vetalguru.offlinesync.StorageException

/** Two phones and a folder on a NAS between them (here a folder of the test), with no server. */
@RunWith(AndroidJUnit4::class)
class FolderLinkTest {
    @get:Rule val tmp = TemporaryFolder()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val address = "//nas/share/babylog"
    private val nas by lazy { tmp.newFolder("nas") }
    private var clock = 1_797_969_600_000L // 2026-12-22T20:00:00Z
    private val phones = mutableListOf<Phone>()

    /** What the NAS answers instead of its files. */
    private var refusal: StorageException? = null

    /** A phone with a database, photos and settings of its own. */
    private inner class Phone(val name: String) {
        val db = Room.inMemoryDatabaseBuilder(context, BabyDatabase::class.java).allowMainThreadQueries().build()
        val store = LocalStore(db) { clock }
        val files = PhotoFiles(File(tmp.root, "photos-$name"))
        val recorder = Recorder(store, { clock }, photoFiles = files)
        private val own = object : ContextWrapper(context) {
            override fun getSharedPreferences(prefs: String, mode: Int): SharedPreferences = context.getSharedPreferences("$prefs-$name", mode)
        }
        val prefs = FolderPrefs(own)
        val link = FolderLink(own, store, files, { clock }) { a, user, password ->
            assertEquals(listOf(address, "sync", "secret"), listOf(a.text, user, password))
            refusal?.let { throw it }
            Nas(LocalFolder(nas.toPath()))
        }

        init {
            phones += this
        }

        suspend fun connect(code: String = "") = link.connect(address, " sync ", "secret", code)
    }

    /** The clock of the NAS is the test's. */
    private inner class Nas(private val folder: Storage) : Storage by folder {
        override fun list(dir: String) = folder.list(dir).map { it.copy(modified = clock) }
    }

    @After
    fun close() = phones.forEach { it.db.close() }

    @Test
    fun recordsAndPhotosOfTwoPhonesBecomeOne() = runTest {
        val a = Phone("a")
        val b = Phone("b")
        val kid = a.recorder.addChild("Mila", "2026-12-20")
        val diaper = a.recorder.diaper(kid.id, wet = true, dirty = false)
        val photo = a.recorder.addPhoto(diaper.id, byteArrayOf(-1, -40, -1, 7))
        val twin = b.recorder.addChild("Mila", "2026-12-20")
        val bottle = b.recorder.bottle(twin.id, Recorder.Bottle.FORMULA, 60)

        assertNull(a.connect())
        assertEquals(0, a.link.unsent())
        assertTrue(a.prefs.codeIsNew, "the code is to be put away")
        assertEquals(FolderProblem.TAKEN, b.connect())
        assertNull(b.prefs.address)
        assertNull(b.connect(a.prefs.code!!.lowercase()))
        assertEquals(false, b.prefs.codeIsNew)
        a.link.sync()
        for (p in listOf(a, b)) {
            assertEquals(setOf(kid.id, twin.id), p.store.children().map { it.id }.toSet())
            assertEquals(setOf(diaper.id, bottle.id), p.store.everyEvent().map { it.id }.toSet())
            assertEquals(byteArrayOf(-1, -40, -1, 7).toList(), p.files.read(photo.sha256).toList())
        }

        // The same baby twice: made one on a phone, it is one on both.
        clock += 60_000
        b.recorder.mergeChild(twin, kid)
        assertNotEquals(0, b.link.unsent())
        b.link.sync()
        a.link.sync()
        assertEquals(listOf(kid), a.store.children())
        assertEquals(2, a.store.day(kid.id, 0, Long.MAX_VALUE).size)

        // Nothing readable is in the folder.
        val text = nas.walkTopDown().filter { it.isFile }.joinToString { it.name + it.readText(Charsets.ISO_8859_1) }
        assertEquals(listOf(false, false, false), listOf("Mila", kid.id, photo.sha256).map { it in text })
    }

    @Test
    fun withoutTheNasEverythingWaits() = runTest {
        val a = Phone("a")
        a.recorder.addChild("Mila", null)
        assertNull(a.connect())
        a.recorder.addChild("Max", null)
        refusal = StorageException.Offline("no route to host")
        assertFailsWith<IOException> { a.link.sync() }
        assertEquals(FolderProblem.UNREACHABLE, a.prefs.problem)
        refusal = StorageException.Denied("no")
        a.link.sync()
        assertEquals(FolderProblem.DENIED, a.prefs.problem)
        refusal = StorageException.Full("no")
        a.link.sync()
        assertEquals(FolderProblem.FULL, a.prefs.problem)
        refusal = null
        assertEquals(1, a.link.unsent())
        a.link.sync()
        assertNull(a.prefs.problem)
        assertEquals(listOf(0L, clock), listOf(a.link.unsent().toLong(), a.prefs.lastOk))
    }

    @Test
    fun anEmptiedFolderTakesNothingFromThePhoneAndCanBeFilledAgain() = runTest {
        val a = Phone("a")
        a.recorder.addChild("Mila", null)
        a.connect()
        val code = a.prefs.code
        nas.listFiles()!!.forEach { it.deleteRecursively() }
        a.link.sync()
        assertEquals(FolderProblem.EMPTY, a.prefs.problem)
        assertEquals(1, a.store.children().size)

        a.link.forget()
        assertNull(a.prefs.address)
        assertEquals(1, a.store.children().size)
        assertNull(a.connect())
        assertEquals(code, a.prefs.code, "the other phone's code still fits")
        val b = Phone("b")
        assertNull(b.connect(code!!))
        assertEquals(listOf("Mila"), b.store.children().map { it.name })
    }

    @Test
    fun wrongInputConnectsNothing() = runTest {
        val a = Phone("a")
        a.recorder.addChild("Mila", null)
        assertEquals(FolderProblem.BAD_ADDRESS, a.link.connect("nas", "", "", ""))
        assertEquals(FolderProblem.WRONG_CODE, a.connect("not a code"))
        assertEquals(FolderProblem.WRONG_CODE, a.connect(HomeFolder.newCode()))
        assertNull(a.prefs.address)
        assertNull(a.prefs.problem)
        assertEquals(false, Remote.isOn(context))
        a.link.sync()
    }
}

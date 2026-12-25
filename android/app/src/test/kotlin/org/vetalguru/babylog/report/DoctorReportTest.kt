package org.vetalguru.babylog.report

import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.util.Locale
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Event

/** The doctor's report: what goes in it (Robolectric, English) and the PDF around it. */
@RunWith(AndroidJUnit4::class)
class DoctorReportTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val res = context.resources
    private val kyiv = ZoneId.of("Europe/Kyiv")
    private val now = Instant.parse("2026-12-23T10:00:00Z").toEpochMilli()
    private val day = 86_400_000L
    private var n = 0

    private companion object {
        const val KID = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"
    }

    private fun ev(type: String, at: Long, payload: String, end: Long? = at, deleted: Boolean = false) = Event(
        id = "00000000-0000-4000-8000-%012d".format(++n),
        childId = KID,
        type = type,
        startedAt = at,
        endedAt = end,
        payload = Json.parseToJsonElement(payload),
        deviceId = "d",
        updatedAt = at,
        deleted = deleted,
    )

    private val child = Child(id = KID, name = "Sofiia", birthDate = "2026-10-01", sex = "female", deviceId = "d", updatedAt = now)

    private fun input() = DoctorReport.Input(
        child,
        growth = listOf(ev("growth", now - 30 * day, """{"weight_g":4200}"""), ev("growth", now - 2 * day, """{"weight_g":5100,"length_mm":580}""")),
        vaccines = listOf(ev("vaccine", now - 80 * day, """{"name":"BCG"}""")),
        health = listOf(
            ev("health", now - 3 * day, """{"kind":"fever","temperature_c":37.8,"note":"teething"}"""),
            ev("health", now - 2 * day, """{"kind":"temperature","temperature_c":36.6}"""),
            ev("health", now - day, """{"kind":"temperature","temperature_c":38.4}"""),
            ev("health", now - 40 * day, """{"kind":"rash","note":"old rash"}"""),
        ),
        medicines = listOf(
            ev("medicine", now - day, """{"name":"Vitamin D","amount":"1 drop"}"""),
            ev("medicine", now - 60 * day, """{"name":"Old syrup"}"""),
            ev("medicine", now - day, """{"name":"Deleted drops"}""", deleted = true),
        ),
        week = listOf(
            ev("feeding", now - day, """{"kind":"formula","amount_ml":120}"""),
            ev("sleep", now - day - 7_200_000, "{}", end = now - day),
            ev("diaper", now - day, """{"wet":true,"dirty":false}"""),
        ),
    )

    @Test
    fun sectionsInOrderWithWhatADoctorAsks() {
        val s = DoctorReport.sections(res, input(), now, kyiv, Locale.UK)
        assertEquals(
            listOf(
                "Child",
                "Growth",
                "Last 7 days, a day on average",
                "Temperature, last 30 days",
                "Health, last 30 days",
                "Medicines, last 30 days",
                "Vaccinations",
                "Vaccination plan",
            ),
            s.map { it.title },
        )
        assertEquals(listOf("Born 1 Oct 2026", "Age: 2 mo 22 d", "Girl"), s[0].lines)
        // Newest first.
        assertTrue(s[1].lines[0].startsWith("21 Dec 2026: ") && "5100" in s[1].lines[0], s[1].lines[0])
        assertEquals(2, s[1].lines.size)
        // 1 feeding, 2 h of sleep and 1 wet diaper since the first recorded day (yesterday): per day over 2 days.
        assertEquals(listOf("Feedings: 0.5", "Sleep: 1.0 h", "Diapers: wet 0.5, dirty 0.0"), s[2].lines)
        // Every reading counts (an older fever note too); the raised and high ones are listed, newest first.
        assertEquals("Measurements: 3, highest 38.4 °C on 22 Dec 2026", s[3].lines[0])
        assertEquals(3, s[3].lines.size)
        assertTrue(s[3].lines[1].startsWith("22 Dec 2026 ") && s[3].lines[1].endsWith(": 38.4 °C, high"), s[3].lines[1])
        assertTrue("37.8 °C" in s[3].lines[2], s[3].lines[2])
        // Only the last 30 days, without deleted records; a measurement is not a health note.
        assertEquals(1, s[4].lines.size)
        assertTrue("teething" in s[4].lines[0], s[4].lines[0])
        assertEquals(1, s[5].lines.size)
        assertTrue("Vitamin D" in s[5].lines[0], s[5].lines[0])
        assertTrue("BCG" in s[6].lines.single())
        // The plan: the first six-in-one dose due since Dec 1, then where it comes from.
        assertEquals("DTaP-IPV-Hib-HepB, dose 1: due since 1 Dec 2026", s[7].lines[0])
        assertTrue(s[7].lines.last().startsWith("Ukraine's vaccination calendar: "))
        assertEquals("Sofiia, report of 23 Dec 2026", DoctorReport.title(res, child, now, kyiv, Locale.UK))
    }

    @Test
    fun aChildWithNothingRecordedHasOnlyThePlan() {
        val bare = Child(id = KID, name = "A", deviceId = "d", updatedAt = now)
        val empty = DoctorReport.Input(bare, emptyList(), emptyList(), emptyList(), emptyList(), emptyList())
        assertTrue(DoctorReport.sections(res, empty, now, kyiv, Locale.UK).isEmpty(), "no birth date, sex or records")
        val boy = bare.copy(birthDate = "2026-12-01", sex = "male")
        val s = DoctorReport.sections(res, empty.copy(child = boy), now, kyiv, Locale.UK)
        assertEquals(listOf("Child", "Vaccination plan"), s.map { it.title })
        assertEquals("Boy", s[0].lines.last())
    }

    @Test
    fun readsFromThePhone() = runTest {
        val db = Room.inMemoryDatabaseBuilder(context, BabyDatabase::class.java).allowMainThreadQueries().build()
        try {
            val store = LocalStore(db) { now }
            store.saveChild(child)
            for (e in input().let { it.growth + it.vaccines + it.health + it.medicines + it.week }) store.saveEvent(e)
            val read = DoctorReport.read(store, child, now, kyiv)
            assertEquals(2, read.growth.size)
            assertEquals(1, read.vaccines.size)
            // The week is every record of those seven days, of any kind.
            assertTrue(read.week.map { it.type }.containsAll(listOf("feeding", "sleep", "diaper")))
            assertEquals(
                DoctorReport.sections(res, input(), now, kyiv, Locale.UK).map { it.title },
                DoctorReport.sections(res, read, now, kyiv, Locale.UK).map { it.title },
            )
        } finally {
            db.close()
        }
    }

    @Test
    fun wrapKeepsWordsAndBreaksLongOnes() {
        val m = { s: String -> s.length.toFloat() } // one unit a character
        assertEquals(listOf("one two", "three"), DoctorPdf.wrap("one two three", 8f, m))
        assertEquals(listOf("abcde", "fghij", "k"), DoctorPdf.wrap("abcdefghijk", 5f, m))
        assertEquals(listOf(""), DoctorPdf.wrap("", 5f, m))
    }

    @Test
    fun layoutPagesAndKeepsHeadingsWithTheirFirstLine() {
        val m = { _: DoctorPdf.Kind, s: String -> s.length * 5f }
        val lines = List(120) { "line $it" }
        val pages = DoctorPdf.layout("Title", listOf(Section("A", lines.take(3)), Section("B", lines)), m)
        assertTrue(pages.size >= 2, "${pages.size} pages")
        assertEquals(DoctorPdf.Kind.TITLE, pages[0][0].kind)
        for (p in pages) {
            assertTrue(p.all { it.y <= DoctorPdf.PAGE_HEIGHT - DoctorPdf.MARGIN }, "inside the margin")
            assertTrue(p.last().kind != DoctorPdf.Kind.HEADING, "a heading never ends a page")
        }
        assertEquals(1 + 2 + 3 + 120, pages.sumOf { it.size })
    }

    @Test
    fun writesASharedPdf() {
        val file = DoctorPdf.file(context, "Софія / Sofiia", "2026-12-23")
        assertEquals("babylog-Софія_Sofiia-2026-12-23.pdf", file.name)
        assertEquals(File(context.cacheDir, "reports"), file.parentFile)
        assertEquals("babylog-child-2026-12-23.pdf", DoctorPdf.file(context, "../", "2026-12-23").name)
        // Robolectric has no PdfDocument; the pages and what's drawn on them are checked instead.
        val paints = DoctorPdf.paints()
        val pages = DoctorPdf.pages("Sofiia", DoctorReport.sections(res, input(), now, kyiv, Locale.UK), paints)
        assertEquals(1, pages.size)
        val drawn = mutableListOf<String>()
        val canvas = object : Canvas() {
            override fun drawText(text: String, x: Float, y: Float, paint: Paint) {
                drawn += text
            }
        }
        DoctorPdf.draw(canvas, pages[0], paints)
        assertEquals(pages[0].map { it.text }, drawn)
        assertEquals("Sofiia", drawn.first())
        assertTrue("Vaccination plan" in drawn)
        val share = DoctorPdf.shareIntent(context, file)
        val send = share.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        assertEquals("application/pdf", send.type)
        val uri = send.getParcelableExtra<Uri>(Intent.EXTRA_STREAM)!!
        assertEquals("content", uri.scheme)
        assertTrue(uri.path!!.endsWith("/reports/${file.name}"), uri.toString())
    }
}

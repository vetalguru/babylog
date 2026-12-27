package org.vetalguru.babylog.ui

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.data.asPhone
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.ChartPeriod
import org.vetalguru.babylog.record.LatestGrowth
import org.vetalguru.babylog.record.Measured

/** What the main screen loads beyond today: growth, vaccinations, next breast; per child. */
@RunWith(AndroidJUnit4::class)
class LoadNowTest {
    private val now = 1_797_969_600_000L
    private val day = 86_400_000L
    private val anna = Child(id = "11111111-1111-4111-8111-111111111111", name = "Anna", deviceId = "s26", updatedAt = now)
    private val bohdan = Child(id = "22222222-2222-4222-8222-222222222222", name = "Bohdan", deviceId = "s26", updatedAt = now)
    private lateinit var db: BabyDatabase
    private lateinit var store: LocalStore

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BabyDatabase::class.java)
            .allowMainThreadQueries().build().asPhone("s26")
        store = LocalStore(db) { now }
    }

    @After fun close() = db.close()

    private var n = 0

    private fun ev(child: String, type: String, at: Long, payload: String, end: Long? = at) = Event(
        id = "00000000-0000-4000-8000-%012d".format(++n),
        childId = child,
        type = type,
        startedAt = at,
        endedAt = end,
        payload = Json.parseToJsonElement(payload),
        deviceId = "s26",
        updatedAt = now,
    )

    @Test
    fun growthVaccinesAndNextBreastBelongToTheCurrentChild() = runTest {
        store.saveChild(anna)
        store.saveChild(bohdan)
        store.saveEvent(ev(anna.id, "growth", now - 30 * day, """{"weight_g":3300,"length_mm":510}"""))
        store.saveEvent(ev(anna.id, "growth", now - 2 * day, """{"weight_g":3900}"""))
        val bcg = ev(anna.id, "vaccine", now - 40 * day, """{"name":"BCG"}""")
        val hexa = ev(anna.id, "vaccine", now - 3 * day, """{"name":"Hexaxim","dose":1}""")
        store.saveEvent(bcg)
        store.saveEvent(hexa)
        store.saveEvent(ev(anna.id, "feeding", now - 3_600_000, """{"kind":"breast","side":"left"}""", now - 3_000_000))
        store.saveEvent(ev(anna.id, "feeding", now - 600_000, """{"kind":"formula","amount_ml":90}"""))
        store.saveEvent(ev(bohdan.id, "growth", now - day, """{"head_mm":400}"""))
        store.saveEvent(ev(anna.id, "medicine", now - 2 * day, """{"name":"Paracetamol"}"""))
        store.saveEvent(ev(anna.id, "medicine", now - day, """{"name":"Vitamin D","amount":"1 drop"}"""))

        val a = loadNow(store, now, ZoneOffset.UTC, anna.id)
        assertEquals(LatestGrowth(Measured(now - 2 * day, 3900), Measured(now - 30 * day, 510), null), a.growth)
        assertEquals(listOf(hexa.id, bcg.id), a.vaccines.map { it.id })
        assertEquals("right", a.nextBreast)
        assertEquals("Vitamin D", a.lastMedicine)

        val b = loadNow(store, now, ZoneOffset.UTC, bohdan.id)
        assertEquals(LatestGrowth(headMm = Measured(now - day, 400)), b.growth)
        assertEquals(emptyList(), b.vaccines)
        assertNull(b.nextBreast)
        assertNull(b.lastMedicine)
    }

    @Test
    fun theChartsStartAtTheFirstRecordAndAreEmptyWithoutOne() = runTest {
        store.saveChild(anna.copy(birthDate = "2026-10-01"))
        assertTrue(loadNow(store, now, ZoneOffset.UTC, anna.id, ChartPeriod.MONTH).charts.bars.isEmpty(), "nothing recorded: no zeros")
        // Two days of records: two bars, not a month of empty days.
        store.saveEvent(ev(anna.id, "feeding", now - day, """{"kind":"formula","amount_ml":60}"""))
        store.saveEvent(ev(anna.id, "diaper", now - 600_000, """{"wet":true,"dirty":false}"""))
        val two = loadNow(store, now, ZoneOffset.UTC, anna.id, ChartPeriod.MONTH)
        assertEquals(2, two.charts.bars.size)
        assertEquals(listOf(1, 0), two.charts.bars.map { it.summary.feedings })
        assertEquals(listOf(0, 1), two.charts.bars.map { it.summary.diapers })
        assertEquals(2, two.charts.rhythm.size)
    }

    @Test
    fun theChartFollowsThePeriodAndTheWholeHistoryStartsAtBirth() = runTest {
        // now is 2026-12-22 20:00 UTC; born 1 Oct, so 83 days to today.
        val born = anna.copy(birthDate = "2026-10-01")
        store.saveChild(born)
        store.saveEvent(ev(anna.id, "feeding", now - 100 * day, """{"kind":"formula","amount_ml":60}"""))
        store.saveEvent(ev(anna.id, "feeding", now - 60 * day, """{"kind":"formula","amount_ml":60}"""))
        store.saveEvent(ev(anna.id, "feeding", now + 3_600_000, """{"kind":"formula","amount_ml":90}"""))

        // An older choice (8 weeks) shows a week; a bar a day.
        val first = loadNow(store, now + 7_200_000, ZoneOffset.UTC, anna.id)
        assertEquals(ChartPeriod.WEEK, first.charts.period)
        assertEquals(List(7) { 1 }, first.charts.bars.map { it.days })
        assertEquals(1, first.charts.bars.last().summary.feedings)
        assertEquals(1, first.charts.bars.sumOf { it.summary.feedings })
        assertEquals(7, first.charts.rhythm.size)

        // The whole history: from the birth date, a week a bar (83 days), the record before birth left out.
        val all = loadNow(store, now + 7_200_000, ZoneOffset.UTC, anna.id, ChartPeriod.ALL)
        assertEquals(7, all.charts.barDays)
        assertEquals(83, all.charts.bars.sumOf { it.days })
        assertEquals(LocalDate.of(2026, 10, 1), all.charts.bars.first().first)
        assertEquals(LocalDate.of(2026, 10, 1).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(), all.charts.from)
        assertEquals(2, all.charts.bars.sumOf { it.summary.feedings })
    }
}

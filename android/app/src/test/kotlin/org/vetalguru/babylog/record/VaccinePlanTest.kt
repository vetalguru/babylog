package org.vetalguru.babylog.record

import java.time.LocalDate
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.Test
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.VaccinePlan.Series
import org.vetalguru.babylog.record.VaccinePlan.State

class VaccinePlanTest {
    private val born = LocalDate.of(2026, 10, 1)
    private var n = 0

    private fun vax(day: String, name: String, dose: Int? = null, deleted: Boolean = false): Event {
        val at = LocalDate.parse(day).atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()
        val payload = if (dose == null) """{"name":"$name"}""" else """{"name":"$name","dose":$dose}"""
        return Event(
            id = "00000000-0000-4000-8000-%012d".format(++n),
            childId = "c",
            type = "vaccine",
            startedAt = at,
            endedAt = at,
            payload = Json.parseToJsonElement(payload),
            deviceId = "d",
            updatedAt = at,
            deleted = deleted,
        )
    }

    @Test
    fun theCalendarByAge() {
        // MOZ order 595 as worded from 01.01.2026: BCG at birth, the six-in-one
        // at 2, 4, 6 and 18 months, MMR at 12 months and 4 years, DT and IPV
        // at 6 years, HPV for girls at 12, Td at 16.
        val ages = VaccinePlan.DOSES.map { "${it.id}@${it.months}" }
        assertEquals(
            listOf(
                "BCG-1@0", "DTaP-IPV-Hib-HepB-1@2", "DTaP-IPV-Hib-HepB-2@4", "DTaP-IPV-Hib-HepB-3@6", "MMR-1@12",
                "DTaP-IPV-Hib-HepB-4@18", "MMR-2@48", "DT-IPV-1@72", "HPV-1@144", "Td-1@192",
            ),
            ages,
        )
        assertTrue(VaccinePlan.DOSES.single { it.series == Series.HPV }.femaleOnly)
        assertEquals(1, VaccinePlan.DOSES.count { it.femaleOnly })
    }

    @Test
    fun seriesFromWhatWasRecorded() {
        assertEquals(Series.HEXA, Series.of("Hexaxim"))
        assertEquals(Series.HEXA, Series.of("Гексаксим"))
        assertEquals(Series.HEXA, Series.of("Infanrix Hexa"))
        assertEquals(Series.HEXA, Series.of("DTaP-IPV-Hib-HepB"))
        assertEquals(Series.BCG, Series.of("БЦЖ"))
        assertEquals(Series.BCG, Series.of("BCG"))
        assertEquals(Series.MMR, Series.of("Пріорікс"))
        assertEquals(Series.MMR, Series.of("КПК"))
        assertEquals(Series.HPV, Series.of("Gardasil 9"))
        assertEquals(Series.TD, Series.of("АДП-М"))
        assertEquals(Series.TD, Series.of("Td"))
        assertEquals(Series.DT_IPV, Series.of("АДП"))
        assertEquals(Series.DT_IPV, Series.of("Тетраксим"))
        assertEquals(Series.DT_IPV, Series.of("DT-IPV"))
        // Short words count only whole: "td" isn't in "std", "dt" isn't in "dtp-like".
        assertNull(Series.of("STD test"))
        assertNull(Series.of("Rotarix"))
        assertNull(Series.of(""))
        // What the app records for each series is read back as that series.
        for (s in Series.entries) assertEquals(s, Series.of(s.code), s.code)
    }

    @Test
    fun dueUpcomingAndDone() {
        val today = LocalDate.of(2026, 12, 23) // 2 months 22 days old
        val items = VaccinePlan.items(born, "male", listOf(vax("2026-10-03", "БЦЖ")), today)
        assertEquals(9, items.size, "no HPV dose for a boy")
        assertEquals(State.DONE, items[0].state)
        assertEquals("2026-10-03", items[0].given!!.let { LocalDate.ofEpochDay(it.startedAt / 86_400_000).toString() })
        assertEquals(State.DUE, items[1].state)
        assertEquals(LocalDate.of(2026, 12, 1), items[1].due)
        assertEquals(State.UPCOMING, items[2].state)
        assertEquals(LocalDate.of(2027, 2, 1), items[2].due)
        // Due on the very day its age comes.
        assertEquals(State.DUE, VaccinePlan.items(born, null, emptyList(), LocalDate.of(2026, 12, 1))[1].state)
        assertEquals(State.UPCOMING, VaccinePlan.items(born, null, emptyList(), LocalDate.of(2026, 11, 30))[1].state)
    }

    @Test
    fun hpvOnlyForGirlsAsTheOrderHasIt() {
        val today = LocalDate.of(2026, 12, 23)
        assertTrue(VaccinePlan.items(born, "female", emptyList(), today).any { it.dose.series == Series.HPV })
        assertTrue(VaccinePlan.items(born, null, emptyList(), today).none { it.dose.series == Series.HPV })
    }

    @Test
    fun dosesNumberedOrInOrder() {
        val today = LocalDate.of(2027, 6, 1)
        val given = listOf(
            vax("2026-12-02", "Hexaxim"), // no number: the first free, 1
            vax("2027-02-02", "Hexaxim", dose = 3), // says 3
            vax("2027-03-01", "Гексаксим"), // no number: the next free, 2
            vax("2027-04-01", "Hexaxim", deleted = true),
            vax("2027-04-02", "Rotarix"),
        )
        val items = VaccinePlan.items(born, null, given, today).filter { it.dose.series == Series.HEXA }
        assertEquals(listOf(State.DONE, State.DONE, State.DONE, State.UPCOMING), items.map { it.state })
        assertEquals(listOf(given[0], given[2], given[1]), items.take(3).map { it.given })
    }

    @Test
    fun aRepeatedDoseNumberKeepsTheFirst() {
        val a = vax("2026-12-02", "MMR", dose = 1)
        val b = vax("2026-12-03", "MMR", dose = 1)
        assertEquals(mapOf(1 to a), VaccinePlan.numbered(listOf(a, b)))
    }

    @Test
    fun shownIsWhatIsDueThenTheNext() {
        val today = LocalDate.of(2027, 2, 2)
        val items = VaccinePlan.items(born, null, emptyList(), today)
        assertEquals(listOf("BCG-1", "DTaP-IPV-Hib-HepB-1", "DTaP-IPV-Hib-HepB-2", "DTaP-IPV-Hib-HepB-3"), VaccinePlan.shown(items).map { it.dose.id })
        val grown = VaccinePlan.items(LocalDate.of(2000, 1, 1), null, VaccinePlan.DOSES.map { vax("2020-01-01", it.series.code, it.number) }, today)
        assertTrue(VaccinePlan.shown(grown).isEmpty())
    }

    @Test
    fun fromAChildRecord() {
        val now = LocalDate.of(2026, 12, 23).atTime(12, 0).atZone(ZoneId.of("Europe/Kyiv")).toInstant().toEpochMilli()
        assertEquals(9, VaccinePlan.items("2026-10-01", null, emptyList(), now, ZoneId.of("Europe/Kyiv")).size)
        assertTrue(VaccinePlan.items(null, null, emptyList(), now, ZoneId.of("Europe/Kyiv")).isEmpty())
        assertTrue(VaccinePlan.items("1 Oct", null, emptyList(), now, ZoneId.of("Europe/Kyiv")).isEmpty())
    }
}

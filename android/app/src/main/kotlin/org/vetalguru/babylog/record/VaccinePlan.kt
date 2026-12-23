package org.vetalguru.babylog.record

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.vetalguru.babylog.model.Event

/**
 * The routine childhood vaccinations of Ukraine's Calendar of preventive
 * vaccinations (MOZ order No. 595 of 16.09.2011, chapter 1 of section II as
 * worded by order No. 396 of 05.03.2025, in force from 01.01.2026, with the
 * changes of order No. 1722 of 14.11.2025). See docs/vaccine-calendar.md for
 * the sources. Only the doses every child gets by age are here; doses for
 * risk groups (hepatitis B on day one and the like) are the doctor's call.
 */
object VaccinePlan {
    /** The edition this plan follows, shown with the plan and in the doctor's report. */
    const val EDITION = "MOZ 595 (396/2025, 1722/2025), 2026-01-01"

    /**
     * A vaccine series: its name as recorded by the app, and words that mark
     * a recorded vaccination (in any of the app's languages, or a brand) as
     * part of it. The series are tried in this order, first match wins.
     */
    enum class Series(val code: String, val words: List<String>) {
        HEXA(
            "DTaP-IPV-Hib-HepB",
            listOf("dtap-ipv-hib-hepb", "акдп-іпв-hib-гепb", "hexa", "гекса", "hexaxim", "гексаксим", "vaxelis", "вакселіс"),
        ),
        BCG("BCG", listOf("bcg", "бцж")),
        MMR("MMR", listOf("mmr", "кпк", "priorix", "пріорікс", "приорикс")),
        HPV("HPV", listOf("hpv", "впл", "впч", "gardasil", "гардасил", "cervarix", "церварикс")),
        TD("Td", listOf("адп-м", "адс-м", "td", "td-ipv")),
        DT_IPV("DT-IPV", listOf("dt-ipv", "адп", "адс", "dtap-ipv", "tetraxim", "тетраксим", "dt", "ipv", "іпв", "ипв")),
        ;

        companion object {
            /** The series a vaccine's name belongs to, or null. */
            fun of(name: String): Series? {
                val n = name.lowercase()
                val tokens = n.split(' ', ',', ';', '(', ')', '/', '+').filter { it.isNotEmpty() }.toSet()
                return entries.firstOrNull { s -> s.words.any { w -> if (w.length <= SHORT) w in tokens else n.contains(w) } }
            }

            /** Words this short only count as a whole word: "dt" isn't in "dtap", "td" isn't in "std". */
            private const val SHORT = 3
        }
    }

    /** One planned dose: the [number]th of its series, due at [months] of age. */
    data class Dose(val series: Series, val number: Int, val months: Int, val femaleOnly: Boolean = false) {
        val id: String get() = "${series.code}-$number"
    }

    /** The routine doses, by age. */
    @Suppress("MagicNumber")
    val DOSES = listOf(
        Dose(Series.BCG, 1, 0),
        Dose(Series.HEXA, 1, 2),
        Dose(Series.HEXA, 2, 4),
        Dose(Series.HEXA, 3, 6),
        Dose(Series.MMR, 1, 12),
        Dose(Series.HEXA, 4, 18),
        Dose(Series.MMR, 2, 48),
        Dose(Series.DT_IPV, 1, 72),
        Dose(Series.HPV, 1, 144, femaleOnly = true),
        Dose(Series.TD, 1, 192),
    )

    enum class State { DONE, DUE, UPCOMING }

    /** A dose and where it stands; [given] is the record that covers it. */
    data class Item(val dose: Dose, val due: LocalDate, val state: State, val given: Event? = null)

    /**
     * Every dose for a child born on [birthDate] (and of [sex], which only
     * matters for the HPV dose: it's shown only for "female", as the order
     * has it). A dose is done when a recorded vaccination of its series says
     * it is that dose, or, without a dose number, is that many in order.
     * DUE means its age has come on [today] and it isn't done.
     */
    fun items(birthDate: LocalDate, sex: String?, vaccines: List<Event>, today: LocalDate): List<Item> {
        val given = vaccines.filter { it.type == "vaccine" && !it.deleted }.sortedWith(compareBy({ it.startedAt }, { it.id }))
        val bySeries = given.groupBy { name(it)?.let(Series::of) }.mapValues { (_, r) -> numbered(r) }
        return DOSES.filter { !it.femaleOnly || sex == "female" }.map { d ->
            val due = birthDate.plusMonths(d.months.toLong())
            val hit = bySeries[d.series]?.get(d.number)
            val state = when {
                hit != null -> State.DONE
                !due.isAfter(today) -> State.DUE
                else -> State.UPCOMING
            }
            Item(d, due, state, hit)
        }
    }

    /** [items] for a child record's birth date ("2026-10-01") at [now]; empty without a valid date. */
    fun items(birthDate: String?, sex: String?, vaccines: List<Event>, now: Long, zone: ZoneId): List<Item> {
        val born = birthDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return emptyList()
        return items(born, sex, vaccines, Instant.ofEpochMilli(now).atZone(zone).toLocalDate())
    }

    /** What to show: every dose due now, then the next upcoming one. */
    fun shown(items: List<Item>): List<Item> =
        items.filter { it.state == State.DUE } + listOfNotNull(items.firstOrNull { it.state == State.UPCOMING })

    /**
     * The dose number of each record of one series: a record that names its
     * dose takes that number (the first such record does, if two do); the
     * rest take the lowest free numbers, in the order they were given.
     */
    internal fun numbered(records: List<Event>): Map<Int, Event> {
        val out = mutableMapOf<Int, Event>()
        for (r in records) dose(r)?.let { out.putIfAbsent(it, r) }
        var n = 1
        for (r in records.filter { dose(it) == null }) {
            while (n in out) n++
            out[n] = r
        }
        return out
    }

    private fun name(e: Event): String? = (e.payload as? JsonObject)?.get("name")?.jsonPrimitive?.contentOrNull

    private fun dose(e: Event): Int? = (e.payload as? JsonObject)?.get("dose")?.jsonPrimitive?.intOrNull
}

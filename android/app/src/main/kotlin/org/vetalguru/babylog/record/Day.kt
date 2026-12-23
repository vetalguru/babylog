package org.vetalguru.babylog.record

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.vetalguru.babylog.model.Event

/** One local calendar day: [start, end) in Unix milliseconds. */
data class DayRange(val start: Long, val end: Long)

/** A day's totals for one child; running timers count up to "now". */
data class DaySummary(
    val feedings: Int = 0,
    val breastMs: Long = 0,
    val breastMilkMl: Int = 0,
    val formulaMl: Int = 0,
    val sleepMs: Long = 0,
    val walkMs: Long = 0,
    val diapers: Int = 0,
    val wet: Int = 0,
    val dirty: Int = 0,
    val health: Int = 0,
    val pumpedMl: Int = 0,
) {
    /** Two summaries added up, for a span of several days. */
    operator fun plus(o: DaySummary) = DaySummary(
        feedings + o.feedings,
        breastMs + o.breastMs,
        breastMilkMl + o.breastMilkMl,
        formulaMl + o.formulaMl,
        sleepMs + o.sleepMs,
        walkMs + o.walkMs,
        diapers + o.diapers,
        wet + o.wet,
        dirty + o.dirty,
        health + o.health,
        pumpedMl + o.pumpedMl,
    )
}

/** The same day rules as the web dashboard (server/web/static/js/model.js). */
object Day {
    /** The local day around [now], following the wall clock (summer time too). */
    fun of(now: Long, zone: ZoneId): DayRange {
        val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return DayRange(
            date.atStartOfDay(zone).toInstant().toEpochMilli(),
            date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
        )
    }

    /** The last seven local days, oldest first; today ends at its midnight. */
    fun week(now: Long, zone: ZoneId): List<DayRange> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return (WEEK_DAYS - 1 downTo 0).map { back ->
            val date = today.minusDays(back.toLong())
            DayRange(date.atStartOfDay(zone).toInstant().toEpochMilli(), date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
        }
    }

    /** Each of the last seven days with its summary; today counts up to now. */
    fun weekSummary(events: List<Event>, now: Long, zone: ZoneId): List<Pair<DayRange, DaySummary>> =
        week(now, zone).map { d -> d to summary(events.filter { touches(it, d.start, d.end) }, d.start, d.end, now) }

    private const val WEEK_DAYS = 7

    /** How many weeks the weekly chart shows. */
    const val WEEKS = 8

    /**
     * The last [weeks] blocks of seven local days, oldest first; the last
     * block ends with today. Each block's range runs from its first day's
     * midnight to the end of its last day.
     */
    fun weeks(now: Long, zone: ZoneId, weeks: Int = WEEKS): List<DayRange> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        return (weeks - 1 downTo 0).map { back ->
            val last = today.minusDays(back.toLong() * WEEK_DAYS)
            val first = last.minusDays(WEEK_DAYS - 1L)
            DayRange(first.atStartOfDay(zone).toInstant().toEpochMilli(), last.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli())
        }
    }

    /**
     * Each block of [weeks] with its seven days' summaries added up, day by
     * day, so a sleep across midnight is split as on the daily view.
     */
    fun weeksSummary(events: List<Event>, now: Long, zone: ZoneId, weeks: Int = WEEKS): List<Pair<DayRange, DaySummary>> =
        weeks(now, zone, weeks).map { w ->
            var date = Instant.ofEpochMilli(w.start).atZone(zone).toLocalDate()
            var total = DaySummary()
            repeat(WEEK_DAYS) {
                val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
                val to = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                total += summary(events.filter { touches(it, from, to) }, from, to, now)
                date = date.plusDays(1)
            }
            w to total
        }

    /** True when an event belongs on the day's timeline. */
    fun touches(e: Event, from: Long, to: Long): Boolean {
        if (e.startedAt >= to) return false
        val end = e.endedAt ?: return true
        if (end == e.startedAt) return e.startedAt >= from
        return end > from
    }

    private fun overlap(e: Event, from: Long, to: Long, now: Long): Long {
        val end = e.endedAt ?: maxOf(e.startedAt, now)
        return maxOf(0L, minOf(end, to) - maxOf(e.startedAt, from))
    }

    fun summary(events: List<Event>, from: Long, to: Long, now: Long): DaySummary {
        var s = DaySummary()
        for (e in events) {
            if (e.deleted) continue
            val p = e.payload as? JsonObject ?: JsonObject(emptyMap())
            val inDay = e.startedAt in from until to
            when (e.type) {
                "feeding" -> {
                    val kind = p["kind"]?.jsonPrimitive?.contentOrNull
                    val ml = p["amount_ml"]?.jsonPrimitive?.intOrNull ?: 0
                    if (kind == "breast") s = s.copy(breastMs = s.breastMs + overlap(e, from, to, now))
                    if (inDay) {
                        s = s.copy(feedings = s.feedings + 1)
                        if (kind == "bottle_breastmilk") s = s.copy(breastMilkMl = s.breastMilkMl + ml)
                        if (kind == "formula") s = s.copy(formulaMl = s.formulaMl + ml)
                    }
                }

                "sleep" -> s = s.copy(sleepMs = s.sleepMs + overlap(e, from, to, now))

                "walk" -> s = s.copy(walkMs = s.walkMs + overlap(e, from, to, now))

                "diaper" -> if (inDay) {
                    val wet = p["wet"]?.jsonPrimitive?.booleanOrNull == true
                    val dirty = p["dirty"]?.jsonPrimitive?.booleanOrNull == true
                    s = s.copy(diapers = s.diapers + 1, wet = s.wet + if (wet) 1 else 0, dirty = s.dirty + if (dirty) 1 else 0)
                }

                "health" -> if (inDay) s = s.copy(health = s.health + 1)

                "pumping" -> if (inDay) s = s.copy(pumpedMl = s.pumpedMl + (p["amount_ml"]?.jsonPrimitive?.intOrNull ?: 0))
            }
        }
        return s
    }
}

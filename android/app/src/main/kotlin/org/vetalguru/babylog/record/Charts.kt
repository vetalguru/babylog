package org.vetalguru.babylog.record

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.vetalguru.babylog.model.Event

/**
 * What the Charts tab draws for a period: a bar a day (a week or a month a
 * bar over longer periods, as a day's average), the weights and the
 * temperatures as points, and the last days as 24-hour rows. Nothing
 * before the birth date or the first record: a day that hadn't come yet
 * is not a zero.
 */
object Charts {
    /** The periods offered, shortest first. */
    val PERIODS = listOf(ChartPeriod.WEEK, ChartPeriod.MONTH, ChartPeriod.MONTHS_3, ChartPeriod.YEAR, ChartPeriod.ALL)

    /** [period] if it is offered, else a week (an older choice such as 8 weeks). */
    fun shown(period: ChartPeriod): ChartPeriod = period.takeIf { it in PERIODS } ?: ChartPeriod.WEEK

    /** One bar: its days, how many, and their totals added up. */
    data class Bar(val first: LocalDate, val days: Int, val summary: DaySummary) {
        /** A day's average of [value] over the bar's days. */
        fun perDay(value: Double): Double = value / days
    }

    data class Point(val at: Long, val value: Double)

    /** One day's 24-hour row. */
    data class RhythmDay(val day: LocalDate, val parts: List<DayBar.Part>)

    data class Data(
        val period: ChartPeriod,
        /** The bars, oldest first; empty when nothing was recorded yet. */
        val bars: List<Bar> = emptyList(),
        /** The days a bar stands for: 1, 7 or 30. */
        val barDays: Int = 1,
        val from: Long = 0,
        val to: Long = 0,
        val weights: List<Point> = emptyList(),
        /** The WHO weight percentiles over the same span, when the child's sex and birth date are known. */
        val weightCurves: List<WhoCurves.Curve> = emptyList(),
        val temperatures: List<Point> = emptyList(),
        /** The last days, newest first, at most [RHYTHM_DAYS]. */
        val rhythm: List<RhythmDay> = emptyList(),
    )

    const val RHYTHM_DAYS = 14
    private const val DAILY_UP_TO = 31
    private const val WEEKLY_UP_TO = 190
    private const val WEEK = 7
    private const val MONTH = 30

    /**
     * Where the charts start: the later of the birth date and the first
     * record's day, so neither days before birth nor days before anyone
     * recorded show as zeros; null with no records.
     */
    fun firstDay(birthDate: String?, firstRecord: Long?, zone: ZoneId): LocalDate? {
        val recorded = firstRecord?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() } ?: return null
        val born = birthDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        return if (born != null && born.isAfter(recorded)) born else recorded
    }

    /** The first and last day of [period] ending today, never before [first]. */
    fun span(period: ChartPeriod, now: Long, zone: ZoneId, first: LocalDate): Pair<LocalDate, LocalDate> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = period.days?.let { today.minusDays(it - 1L) }?.let { maxOf(it, first) } ?: first
        return minOf(start, today) to today
    }

    /** How many days one bar stands for, by the length of the span. */
    fun barDays(days: Int): Int = when {
        days <= DAILY_UP_TO -> 1
        days <= WEEKLY_UP_TO -> WEEK
        else -> MONTH
    }

    /** [events] (all of the span) summed into bars from [start] to [end], the last bar ending today. */
    fun bars(events: List<Event>, start: LocalDate, end: LocalDate, zone: ZoneId, now: Long): List<Bar> {
        val total = ChronoUnit.DAYS.between(start, end).toInt() + 1
        val size = barDays(total)
        val index = Chart.DayIndex(events)
        val count = (total + size - 1) / size
        return (count - 1 downTo 0).map { back ->
            val last = end.minusDays(back.toLong() * size)
            val first = maxOf(last.minusDays(size - 1L), start)
            val days = ChronoUnit.DAYS.between(first, last).toInt() + 1
            var sum = DaySummary()
            var d = first
            repeat(days) {
                val from = d.atStartOfDay(zone).toInstant().toEpochMilli()
                val to = d.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                sum += Day.summary(index.touching(from, to), from, to, now)
                d = d.plusDays(1)
            }
            Bar(first, days, sum)
        }
    }

    /** The weights measured between [from] and [to], in grams, oldest first. */
    fun weights(growth: List<Event>, from: Long, to: Long): List<Point> = growth
        .filter { !it.deleted && it.startedAt in from until to }
        .mapNotNull { e ->
            (e.payload as? JsonObject)?.get("weight_g")?.jsonPrimitive?.intOrNull?.let { Point(e.startedAt, it.toDouble()) }
        }
        .sortedBy { it.at }

    /** The temperatures measured between [from] and [to], oldest first. */
    fun temperatures(readings: List<Temperature.Reading>, from: Long, to: Long): List<Point> =
        readings.filter { it.at in from until to }.map { Point(it.at, it.celsius) }

    /** The last days up to [end], from [start], newest first: sleep, walks, feedings and the rest on a 24-hour row. */
    fun rhythm(events: List<Event>, start: LocalDate, end: LocalDate, zone: ZoneId, now: Long): List<RhythmDay> {
        val index = Chart.DayIndex(events)
        val days = minOf(RHYTHM_DAYS.toLong(), ChronoUnit.DAYS.between(start, end) + 1)
        return (0 until days).map { back ->
            val day = end.minusDays(back)
            val from = day.atStartOfDay(zone).toInstant().toEpochMilli()
            val to = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
            RhythmDay(day, DayBar.parts(index.touching(from, to), from, to, now))
        }
    }

    /** Everything for [period]: [events] are the child's records of the span (or more), [growth] and [readings] its measurements. */
    fun data(
        period: ChartPeriod,
        events: List<Event>,
        growth: List<Event>,
        readings: List<Temperature.Reading>,
        first: LocalDate?,
        now: Long,
        zone: ZoneId,
    ): Data {
        if (first == null) return Data(period)
        val (start, end) = span(period, now, zone, first)
        val from = start.atStartOfDay(zone).toInstant().toEpochMilli()
        val to = end.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        val bars = bars(events, start, end, zone, now)
        return Data(
            period,
            bars,
            barDays(ChronoUnit.DAYS.between(start, end).toInt() + 1),
            from,
            to,
            weights(growth, from, to),
            temperatures(readings, from, to),
            rhythm(events, start, end, zone, now),
        )
    }
}

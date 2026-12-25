package org.vetalguru.babylog.record

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.vetalguru.babylog.model.Event

/**
 * How far back the chart looks: a fixed number of days ending today, or
 * the whole history (from the birth date, or the first record without one).
 */
@Suppress("MagicNumber") // the days of each period are the definition
enum class ChartPeriod(val days: Int?) {
    WEEK(7),
    WEEKS_4(28),
    MONTH(30),
    WEEKS_8(56),
    MONTHS_3(91),
    MONTHS_6(182),
    YEAR(364),
    ALL(null),
    ;

    companion object {
        val DEFAULT = WEEKS_8

        fun of(name: String?): ChartPeriod = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** One row of the chart: its days and their summaries added up; [days] divides them into a day's average. */
data class ChartBlock(val range: DayRange, val days: Int, val summary: DaySummary)

object Chart {
    /** At most this many rows, so a long period still fits on a phone. */
    const val MAX_ROWS = 13
    private const val WEEK = 7

    /**
     * The blocks of [period] ending today, oldest first: one day each for a
     * week, otherwise a week or more each so there are at most [MAX_ROWS].
     * With [ALL] the first block starts at [first] (and may be shorter).
     */
    fun blocks(period: ChartPeriod, now: Long, zone: ZoneId, first: LocalDate?): List<Pair<DayRange, Int>> {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = first?.takeIf { !it.isAfter(today) } ?: today
        val total = period.days ?: (ChronoUnit.DAYS.between(start, today).toInt() + 1)
        val size = if (total <= WEEK) 1 else maxOf(WEEK, ceilDiv(total, MAX_ROWS))
        val count = ceilDiv(total, size)
        val oldest = today.minusDays(total - 1L)
        return (count - 1 downTo 0).map { back ->
            val last = today.minusDays(back.toLong() * size)
            val firstDay = maxOf(last.minusDays(size - 1L), oldest)
            val days = ChronoUnit.DAYS.between(firstDay, last).toInt() + 1
            DayRange(
                firstDay.atStartOfDay(zone).toInstant().toEpochMilli(),
                last.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli(),
            ) to
                days
        }
    }

    /** Each block with its days' summaries added up day by day, as the daily view splits them. */
    fun summaries(events: List<Event>, period: ChartPeriod, now: Long, zone: ZoneId, first: LocalDate?): List<ChartBlock> {
        val byDay = DayIndex(events)
        return blocks(period, now, zone, first).map { (range, days) ->
            var date = Instant.ofEpochMilli(range.start).atZone(zone).toLocalDate()
            var total = DaySummary()
            repeat(days) {
                val from = date.atStartOfDay(zone).toInstant().toEpochMilli()
                val to = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
                total += Day.summary(byDay.touching(from, to), from, to, now)
                date = date.plusDays(1)
            }
            ChartBlock(range, days, total)
        }
    }

    /**
     * Finds the records that touch a day without going through all of them:
     * years of records make the whole-history chart. Records up to a day
     * long are sorted by start, so a day's are a slice; longer ones and
     * running timers are few and are checked every time.
     */
    internal class DayIndex(events: List<Event>) {
        private val long = events.filter { (it.endedAt ?: Long.MAX_VALUE) - it.startedAt > DAY_MS }
        private val short = (events - long.toSet()).sortedBy { it.startedAt }
        private val starts = LongArray(short.size) { short[it].startedAt }

        fun touching(from: Long, to: Long): List<Event> {
            val a = lowerBound(from - DAY_MS)
            val b = lowerBound(to)
            return (long + short.subList(a, b)).filter { Day.touches(it, from, to) }.sortedBy { it.startedAt }
        }

        private fun lowerBound(x: Long): Int {
            var lo = 0
            var hi = starts.size
            while (lo < hi) {
                val mid = (lo + hi) ushr 1
                if (starts[mid] < x) lo = mid + 1 else hi = mid
            }
            return lo
        }
    }

    private const val DAY_MS = 86_400_000L

    /** Where the whole history starts: the birth date, else the first record's day. */
    fun firstDay(birthDate: String?, events: List<Event>, zone: ZoneId): LocalDate? =
        birthDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: events.minOfOrNull { it.startedAt }?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }

    private fun ceilDiv(a: Int, b: Int) = (a + b - 1) / b
}

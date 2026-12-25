package org.vetalguru.babylog.record

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import org.vetalguru.babylog.model.Event

/** Dates and times of records entered or changed by hand. */
object When {
    /** [at] moved to the day [date], keeping its time of day. */
    fun withDate(at: Long, zone: ZoneId, date: LocalDate): Long =
        Instant.ofEpochMilli(at).atZone(zone).toLocalTime().atDate(date).atZone(zone).toInstant().toEpochMilli()

    /** [at] with the time of day [time], on the same day. */
    fun withTime(at: Long, zone: ZoneId, time: LocalTime): Long =
        Instant.ofEpochMilli(at).atZone(zone).toLocalDate().atTime(time).atZone(zone).toInstant().toEpochMilli()

    fun date(at: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(at).atZone(zone).toLocalDate()

    fun time(at: Long, zone: ZoneId): LocalTime = Instant.ofEpochMilli(at).atZone(zone).toLocalTime()

    /** "25 Dec 2026", as the phone writes a date. */
    fun dateText(at: Long, zone: ZoneId, locale: Locale = Locale.getDefault()): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(Instant.ofEpochMilli(at).atZone(zone))

    /** Where a new record on [day] starts: that day at the time it is now, or now itself for today, minus [ago] ms. */
    fun start(day: LocalDate, now: Long, zone: ZoneId, ago: Long = 0): Long {
        val atDay = withDate(now, zone, day)
        return minOf(atDay, now) - ago
    }

    /** Why the times can't be saved, or null: an end before the start, or a time in the future. */
    enum class Problem { END_BEFORE_START, IN_FUTURE }

    fun problem(start: Long, end: Long?, now: Long): Problem? = when {
        end != null && end < start -> Problem.END_BEFORE_START
        start > now || (end ?: start) > now -> Problem.IN_FUTURE
        else -> null
    }

    /** Records of the same kind that overlap [start]..[end]: a warning, not a refusal (two phones, a twin). */
    fun overlaps(type: String, id: String?, start: Long, end: Long?, others: List<Event>, now: Long): List<Event> = others.filter { o ->
        o.id != id && o.type == type && !o.deleted &&
            o.startedAt < (end ?: now).coerceAtLeast(start + 1) && (o.endedAt ?: now).coerceAtLeast(o.startedAt + 1) > start
    }
}

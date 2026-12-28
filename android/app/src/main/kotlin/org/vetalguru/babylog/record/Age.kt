package org.vetalguru.babylog.record

import android.content.res.Resources
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import org.vetalguru.babylog.R

/**
 * How old the child is, in years, months, weeks and days, for "Anna (2 weeks 3 days)".
 *
 * A month is full on the same day of a later month; when that month is shorter, on its last
 * day (born on January 31: a month on February 28, or 29 in a leap year). Born on February 29:
 * a year on February 28 of a common year.
 */
object Age {
    data class Parts(val years: Int, val months: Int, val weeks: Int, val days: Int)

    private const val MONTHS_A_YEAR = 12
    private const val DAYS_A_WEEK = 7

    /** The age on [today], or null without a valid birth date or for one still to come. */
    fun of(birthDate: String?, today: LocalDate): Parts? {
        val born = birthDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
        if (born.isAfter(today)) return null
        var months = ChronoUnit.MONTHS.between(born, today)
        // plusMonths clamps to the month's last day, so a month that ends before the birth day counts on its last day.
        while (!born.plusMonths(months + 1).isAfter(today)) months++
        val days = ChronoUnit.DAYS.between(born.plusMonths(months), today).toInt()
        return Parts(
            (months / MONTHS_A_YEAR).toInt(),
            (months % MONTHS_A_YEAR).toInt(),
            days / DAYS_A_WEEK,
            days % DAYS_A_WEEK,
        )
    }

    /** "1 year 2 months 3 days": the parts that are not zero; on the day of birth "0 days". */
    fun text(res: Resources, p: Parts): String {
        val words = listOfNotNull(
            p.years.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.age_years, it, it) },
            p.months.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.age_months, it, it) },
            p.weeks.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.age_weeks, it, it) },
            p.days.takeIf { it > 0 }?.let { res.getQuantityString(R.plurals.age_days, it, it) },
        )
        return words.joinToString(" ").ifEmpty { res.getQuantityString(R.plurals.age_days, 0, 0) }
    }

    /** "(2 weeks 3 days)" at the moment [nowMs] in [zone], or null without a birth date. */
    fun label(res: Resources, birthDate: String?, nowMs: Long, zone: ZoneId): String? =
        of(birthDate, Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate())?.let { "(${text(res, it)})" }

    /** "Anna (2 weeks 3 days)", or the name alone without a birth date. */
    fun withName(res: Resources, name: String, birthDate: String?, nowMs: Long, zone: ZoneId): String =
        label(res, birthDate, nowMs, zone)?.let { "$name $it" } ?: name
}

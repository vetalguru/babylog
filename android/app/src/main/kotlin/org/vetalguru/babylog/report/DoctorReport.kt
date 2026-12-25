package org.vetalguru.babylog.report

import android.content.res.Resources
import java.time.Instant
import java.time.LocalDate
import java.time.Period
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale
import org.vetalguru.babylog.R
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.Day
import org.vetalguru.babylog.record.DayRange
import org.vetalguru.babylog.record.DaySummary
import org.vetalguru.babylog.record.Temperature
import org.vetalguru.babylog.record.VaccinePlan
import org.vetalguru.babylog.ui.describe
import org.vetalguru.babylog.ui.seriesRes

/** A titled block of lines in the doctor's report. */
data class Section(val title: String, val lines: List<String>)

/**
 * What a pediatrician wants on one sheet: who the child is, growth, the
 * last week on average, temperature, health notes and medicines of the last 30 days,
 * the vaccinations given and the ones due by the calendar.
 */
object DoctorReport {
    const val RECENT_DAYS = 30L
    const val MAX_GROWTH = 12

    /** The raised and high temperatures listed one by one, newest first. */
    const val MAX_RAISED = 10

    /** Everything the report needs, read from the phone's database. */
    data class Input(
        val child: Child,
        val growth: List<Event>,
        val vaccines: List<Event>,
        val health: List<Event>,
        val medicines: List<Event>,
        val week: List<Event>,
    )

    suspend fun read(store: LocalStore, child: Child, now: Long, zone: ZoneId): Input {
        val week = Day.week(now, zone)
        return Input(
            child,
            store.ofType(child.id, "growth"),
            store.ofType(child.id, "vaccine"),
            store.ofType(child.id, "health"),
            store.ofType(child.id, "medicine"),
            store.day(child.id, week.first().start, week.last().end),
        )
    }

    /** The report's title line: "Sofiia, report of 23 Dec 2026". */
    fun title(res: Resources, child: Child, now: Long, zone: ZoneId, locale: Locale): String =
        res.getString(R.string.report_title, child.name, date(now, zone, locale))

    fun sections(res: Resources, input: Input, now: Long, zone: ZoneId, locale: Locale): List<Section> {
        val day = { e: Event -> date(e.startedAt, zone, locale) }
        val live = { l: List<Event> -> l.filter { !it.deleted }.sortedWith(compareBy({ -it.startedAt }, { it.id })) }
        val since = now - RECENT_DAYS * DAY_MS
        val out = mutableListOf<Section>()

        val about = about(res, input.child, now, zone, locale)
        if (about.isNotEmpty()) out += Section(res.getString(R.string.report_child), about)

        val growth = live(input.growth).take(MAX_GROWTH)
        if (growth.isNotEmpty()) out += Section(res.getString(R.string.now_growth), growth.map { "${day(it)}: ${describe(res, it)}" })

        val week = recordedDays(Day.weekSummary(input.week, now, zone), input.child.birthDate, zone)
        if (week.any { it.feedings + it.diapers > 0 || it.sleepMs > 0 }) {
            val n = week.size.toDouble()
            out += Section(
                res.getString(R.string.report_week),
                listOf(
                    res.getString(R.string.report_week_feedings, String.format(locale, "%.1f", week.sumOf { it.feedings } / n)),
                    res.getString(R.string.report_week_sleep, String.format(locale, "%.1f", week.sumOf { it.sleepMs } / n / HOUR_MS)),
                    res.getString(
                        R.string.report_week_diapers,
                        String.format(locale, "%.1f", week.sumOf { it.wet } / n),
                        String.format(locale, "%.1f", week.sumOf { it.dirty } / n),
                    ),
                ),
            )
        }

        val recent = live(input.health).filter { it.startedAt >= since }
        temperature(res, recent, zone, locale)?.let { out += it }
        recent.filter { !Temperature.isMeasurement(it) }.takeIf { it.isNotEmpty() }
            ?.let { h -> out += Section(res.getString(R.string.doctor_health), h.map { "${day(it)}: ${describe(res, it)}" }) }

        val meds = live(input.medicines).filter { it.startedAt >= since }
        if (meds.isNotEmpty()) out += Section(res.getString(R.string.report_medicines), meds.map { "${day(it)}: ${describe(res, it)}" })

        val given = live(input.vaccines)
        if (given.isNotEmpty()) out += Section(res.getString(R.string.vaccines_title), given.map { "${day(it)}: ${describe(res, it)}" })

        val plan = VaccinePlan.items(input.child.birthDate, input.child.sex, input.vaccines, now, zone)
        val shown = VaccinePlan.shown(plan)
        if (shown.isNotEmpty()) {
            val fmt = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
            out += Section(
                res.getString(R.string.plan_title),
                shown.map {
                    val what = res.getString(R.string.plan_dose, res.getString(seriesRes(it.dose.series)), it.dose.number)
                    val due = it.state == VaccinePlan.State.DUE
                    "$what: " + res.getString(if (due) R.string.plan_due else R.string.plan_next, fmt.format(it.due))
                } + res.getString(R.string.plan_source, VaccinePlan.EDITION),
            )
        }
        return out
    }

    /**
     * The week's days from the first one that counts: not before the birth
     * date, nor before the first day with a record, so a baby two days old
     * is averaged over two days, not seven.
     */
    private fun recordedDays(days: List<Pair<DayRange, DaySummary>>, birthDate: String?, zone: ZoneId): List<DaySummary> {
        val born = birthDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        val dayOf = { r: DayRange -> Instant.ofEpochMilli(r.start).atZone(zone).toLocalDate() }
        val since = days.dropWhile { (r, d) ->
            (born != null && dayOf(r).isBefore(born)) || (d.feedings + d.diapers == 0 && d.sleepMs == 0L)
        }
        return since.map { it.second }
    }

    /** Born when, how old, girl or boy: what the report says of the child. */
    private fun about(res: Resources, child: Child, now: Long, zone: ZoneId, locale: Locale): List<String> = buildList {
        child.birthDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() }?.let { born ->
            val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
            val months = Period.between(born, today).toTotalMonths().toInt()
            val days = Period.between(born.plusMonths(months.toLong()), today).days
            add(res.getString(R.string.report_born, DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(born)))
            add(res.getString(R.string.report_age, months, days))
        }
        when (child.sex) {
            "female" -> add(res.getString(R.string.report_sex_female))
            "male" -> add(res.getString(R.string.report_sex_male))
        }
    }

    /** The temperatures of [recent]: how many, the highest, and each raised or high one, newest first. */
    private fun temperature(res: Resources, recent: List<Event>, zone: ZoneId, locale: Locale): Section? {
        val temps = Temperature.readings(recent)
        val top = temps.maxByOrNull { it.celsius } ?: return null
        val time = DateTimeFormatter.ofPattern("HH:mm").withZone(zone)
        val raised = temps.filter { Temperature.level(it.celsius) != Temperature.Level.NORMAL }.asReversed()
        val day = { e: Event -> date(e.startedAt, zone, locale) }
        return Section(
            res.getString(R.string.doctor_temperature),
            listOf(res.getString(R.string.doctor_temperature_summary, temps.size, Temperature.text(top.celsius, locale), day(top.event))) +
                raised.take(MAX_RAISED).map { "${day(it.event)} ${time.format(Instant.ofEpochMilli(it.at))}: ${describe(res, it.event)}" },
        )
    }

    private fun date(ms: Long, zone: ZoneId, locale: Locale): String =
        DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(Instant.ofEpochMilli(ms).atZone(zone))

    private const val DAY_MS = 86_400_000L
    private const val HOUR_MS = 3_600_000.0
}

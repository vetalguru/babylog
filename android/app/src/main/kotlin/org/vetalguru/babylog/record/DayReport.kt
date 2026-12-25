package org.vetalguru.babylog.record

import android.content.res.Resources
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.vetalguru.babylog.R
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.ui.describe
import org.vetalguru.babylog.ui.durationText

/**
 * The day as plain text, to send to the doctor from any messenger: the
 * totals first, then health notes, then every record in time order.
 */
object DayReport {
    fun text(
        res: Resources,
        childName: String,
        day: DayRange,
        events: List<Event>,
        summary: DaySummary,
        zone: ZoneId,
        locale: Locale,
    ): String {
        val date = DateTimeFormatter.ofPattern("d MMMM yyyy", locale).format(Instant.ofEpochMilli(day.start).atZone(zone))
        val hhmm = DateTimeFormatter.ofPattern("HH:mm").withZone(zone)
        val lines = mutableListOf("$childName, $date")
        lines += res.getString(R.string.report_feedings, summary.feedings)
        if (summary.breastMs > 0) lines += res.getString(R.string.report_breast, durationText(res, summary.breastMs))
        if (summary.breastMilkMl > 0) lines += res.getString(R.string.report_breast_milk, summary.breastMilkMl)
        if (summary.formulaMl > 0) lines += res.getString(R.string.report_formula, summary.formulaMl)
        if (summary.pumpedMl > 0) lines += res.getString(R.string.report_pumped, summary.pumpedMl)
        lines += res.getString(R.string.report_sleep, durationText(res, summary.sleepMs))
        lines += res.getString(R.string.report_diapers, summary.diapers, summary.wet, summary.dirty)
        if (summary.walkMs > 0) lines += res.getString(R.string.report_walks, durationText(res, summary.walkMs))
        val inOrder = events.filter { !it.deleted }.sortedWith(compareBy({ it.startedAt }, { it.id }))
        val temps = Temperature.readings(inOrder.filter(Temperature::isMeasurement))
        if (temps.isNotEmpty()) {
            lines += res.getString(R.string.report_temperature) + " " + temps.joinToString(", ") {
                "${hhmm.format(Instant.ofEpochMilli(it.at))} ${Temperature.text(it.celsius, locale)}" +
                    if (Temperature.level(it.celsius) ==
                        Temperature.Level.NORMAL
                    ) {
                        ""
                    } else {
                        " (${res.getString(org.vetalguru.babylog.ui.levelRes(Temperature.level(it.celsius)))})"
                    }
            }
        }
        val health = inOrder.filter { it.type == "health" && !Temperature.isMeasurement(it) }
        if (health.isNotEmpty()) {
            lines += ""
            lines += res.getString(R.string.report_health)
            health.forEach { lines += "${hhmm.format(Instant.ofEpochMilli(it.startedAt))} ${describe(res, it)}" }
        }
        lines += ""
        lines += res.getString(R.string.report_records)
        for (e in inOrder) {
            val time = when (val end = e.endedAt) {
                null -> "${hhmm.format(Instant.ofEpochMilli(e.startedAt))}–…"
                e.startedAt -> hhmm.format(Instant.ofEpochMilli(e.startedAt))
                else -> "${hhmm.format(Instant.ofEpochMilli(e.startedAt))}–${hhmm.format(Instant.ofEpochMilli(end))}"
            }
            val what = when (e.type) {
                "sleep", "walk" -> res.getString(org.vetalguru.babylog.ui.typeTitle(e.type))
                else -> "${res.getString(org.vetalguru.babylog.ui.titleOf(e))}: ${describe(res, e)}"
            }
            val dur = e.endedAt?.takeIf { it > e.startedAt }?.let { ", ${durationText(res, it - e.startedAt)}" } ?: ""
            lines += "$time $what$dur"
        }
        return lines.joinToString("\n")
    }
}

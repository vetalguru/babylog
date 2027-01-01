package org.vetalguru.babylog.record

import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.pow
import org.vetalguru.babylog.record.WhoGrowth.Indicator
import org.vetalguru.babylog.record.WhoGrowth.Lms

/**
 * The WHO percentile lines drawn behind a child's weights: P3, P15, P50,
 * P85 and P97 over the chart's span, from the same LMS tables as the
 * percentiles on the growth card.
 */
object WhoCurves {
    /** One percentile line: which percentile, and its value in stored units by time. */
    data class Curve(val percentile: Int, val points: List<Charts.Point>)

    /** The percentiles drawn, with their z-scores (the WHO tables give P3 as -1.881 SD). */
    val CURVES = listOf(P3 to -Z97, P15 to -Z85, P50 to 0.0, P85 to Z85, P97 to Z97)

    /** The value at z-score [z] on row [r], in the table's unit: the LMS formula turned round. */
    fun valueAt(r: Lms, z: Double): Double = if (abs(r.l) < WhoGrowth.EPS) r.m * exp(r.s * z) else r.m * (1 + r.l * r.s * z).pow(1 / r.l)

    /**
     * The [CURVES] of [indicator] from [from] to [to] (epoch ms), in stored
     * units (grams, millimetres), for a child whose sex and birth date are
     * known: a point at noon of each day of age (every few days over a long
     * span, about [MAX_POINTS] in all, the last day always), from birth at
     * the earliest, as far as the tables go. Empty otherwise.
     */
    fun of(
        tables: WhoGrowth.Tables,
        indicator: Indicator,
        sex: String?,
        birthDate: String?,
        from: Long,
        to: Long,
        zone: ZoneId,
    ): List<Curve> {
        if (tables.isEmpty || sex !in WhoGrowth.SEXES || birthDate == null || to <= from) return emptyList()
        val born = runCatching { LocalDate.parse(birthDate) }.getOrNull() ?: return emptyList()
        val firstDay = maxOf(WhoGrowth.ageDays(born, from, zone), 0)
        val lastDay = WhoGrowth.ageDays(born, to - 1, zone)
        if (lastDay < firstDay) return emptyList()
        val every = maxOf(1, (lastDay - firstDay) / MAX_POINTS)
        val days = (firstDay..lastDay).step(every).toMutableList()
        if (days.last() != lastDay) days.add(lastDay)
        val rows = days.mapNotNull { d -> tables.at(indicator, sex!!, d)?.let { d to it } }
        if (rows.isEmpty()) return emptyList()
        return CURVES.map { (p, z) ->
            Curve(
                p,
                rows.map { (d, r) ->
                    val at = born.plusDays(d.toLong()).atTime(NOON, 0).atZone(zone).toInstant().toEpochMilli().coerceIn(from, to - 1)
                    Charts.Point(at, valueAt(r, z) / indicator.toTableUnit)
                },
            )
        }
    }

    const val MAX_POINTS = 60
    private const val NOON = 12
    private const val P3 = 3
    private const val P15 = 15
    private const val P50 = 50
    private const val P85 = 85
    private const val P97 = 97
    private const val Z85 = 1.036
    private const val Z97 = 1.881
}

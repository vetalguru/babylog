package org.vetalguru.babylog.record

import java.io.InputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * Percentiles on the WHO Child Growth Standards (birth to five years), from
 * the WHO's LMS tables by day of age. The tables are data from the WHO
 * under their own licence and live outside the code, in third_party/who-growth
 * (see its LICENSE.md); without them no percentile is shown.
 */
object WhoGrowth {
    /** One row of an LMS table: age in days, Box-Cox power L, median M and coefficient of variation S. */
    data class Lms(val day: Int, val l: Double, val m: Double, val s: Double)

    /**
     * What is measured: the table's file prefix, the unit factor from the
     * stored value (grams, millimetres) to the table's (kg, cm), and whether
     * WHO's restricted z-score applies beyond ±3 (weight-based indicators).
     */
    enum class Indicator(val file: String, val toTableUnit: Double, val restricted: Boolean) {
        WEIGHT("wfa", GRAMS_TO_KG, true),
        LENGTH("lhfa", MM_TO_CM, false),
        HEAD("hcfa", MM_TO_CM, false),
    }

    /** The tables for both sexes, by indicator; an empty map when none were found. */
    class Tables(private val rows: Map<Pair<Indicator, String>, List<Lms>>) {
        val isEmpty: Boolean get() = rows.isEmpty()

        /** The row for an age in days, or null outside the table (or with no table). */
        fun at(indicator: Indicator, sex: String, day: Int): Lms? = rows[indicator to sex]?.let { t ->
            t.getOrNull(day)?.takeIf { it.day == day } ?: t.firstOrNull { it.day == day }
        }

        /** The percentile (0 to 100) of a stored value measured at [ageDays], or null without a row. */
        fun percentile(indicator: Indicator, sex: String, ageDays: Int, stored: Int): Double? {
            val row = at(indicator, sex, ageDays) ?: return null
            return percentileOf(zScore(stored * indicator.toTableUnit, row, indicator.restricted))
        }
    }

    val SEXES = listOf("male", "female")

    /**
     * The percentile of each latest value, for a child whose sex and birth
     * date are known and whose age at the measurement is in the tables.
     */
    fun percentiles(tables: Tables, sex: String?, birthDate: String?, latest: LatestGrowth, zone: ZoneId): Map<Indicator, Double> {
        if (tables.isEmpty || sex !in SEXES || birthDate == null) return emptyMap()
        val born = runCatching { LocalDate.parse(birthDate) }.getOrNull() ?: return emptyMap()
        return buildMap {
            for ((i, m) in listOf(
                Indicator.WEIGHT to latest.weightG,
                Indicator.LENGTH to latest.lengthMm,
                Indicator.HEAD to latest.headMm,
            )) {
                if (m == null) continue
                tables.percentile(i, sex!!, ageDays(born, m.at, zone), m.value)?.let { put(i, it) }
            }
        }
    }

    /** A percentile as shown: P50, and below 1 or above 99 as <P1 and >P99. */
    fun label(p: Double): String = when {
        p < 1 -> "<P1"
        p > MAX_SHOWN -> ">P99"
        else -> "P${p.toInt()}"
    }

    /** The asset path of one table: who-growth/wfa_male.csv and so on (third_party/who-growth in the repository). */
    fun path(indicator: Indicator, sex: String) = "who-growth/${indicator.file}_$sex.csv"

    /** Reads every table that [open] finds; a missing one is left out. */
    fun load(open: (String) -> InputStream?): Tables {
        val rows = buildMap {
            for (i in Indicator.entries) {
                for (sex in SEXES) {
                    val text = runCatching { open(path(i, sex))?.use { it.readBytes().decodeToString() } }.getOrNull() ?: continue
                    val table = parse(text)
                    if (table.isNotEmpty()) put(i to sex, table)
                }
            }
        }
        return Tables(rows)
    }

    /** A table as "day,l,m,s" lines after a header line; rows that don't read are an error. */
    fun parse(csv: String): List<Lms> = csv.lineSequence()
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .drop(1)
        .map { line ->
            val f = line.split(',')
            require(f.size == LMS_FIELDS) { "want day,l,m,s: $line" }
            Lms(f[0].trim().toInt(), f[1].trim().toDouble(), f[2].trim().toDouble(), f[3].trim().toDouble())
        }
        .toList()
        .sortedBy { it.day }

    /** Age in completed days on [at], from the birth date. */
    fun ageDays(birthDate: LocalDate, at: Long, zone: ZoneId): Int =
        ChronoUnit.DAYS.between(birthDate, Instant.ofEpochMilli(at).atZone(zone).toLocalDate()).toInt()

    /**
     * The z-score of [x] by the LMS method; with [restricted], beyond ±3 the
     * distance is measured in the 2-to-3 SD step, as the WHO does for weight.
     */
    fun zScore(x: Double, r: Lms, restricted: Boolean): Double {
        val z = if (abs(r.l) < EPS) ln(x / r.m) / r.s else ((x / r.m).pow(r.l) - 1) / (r.l * r.s)
        if (!restricted || abs(z) <= SD3) return z
        val sd = { k: Double -> if (abs(r.l) < EPS) r.m * exp(r.s * k) else r.m * (1 + r.l * r.s * k).pow(1 / r.l) }
        return if (z > SD3) {
            SD3 + (x - sd(SD3)) / (sd(SD3) - sd(SD2))
        } else {
            -SD3 + (x - sd(-SD3)) / (sd(-SD2) - sd(-SD3))
        }
    }

    /** The share below z of a standard normal distribution, as a percentile 0 to 100. */
    fun percentileOf(z: Double): Double = PERCENT * HALF * (1 + erf(z / sqrt(2.0)))

    /** The error function (Abramowitz and Stegun 7.1.26, error below 1.5e-7). */
    internal fun erf(x: Double): Double {
        val t = 1 / (1 + P * abs(x))
        val y = 1 - (((((A5 * t + A4) * t) + A3) * t + A2) * t + A1) * t * exp(-x * x)
        return if (x >= 0) y else -y
    }

    private const val LMS_FIELDS = 4
    private const val MAX_SHOWN = 99.0
    private const val GRAMS_TO_KG = 0.001
    private const val MM_TO_CM = 0.1
    private const val HALF = 0.5
    internal const val EPS = 1e-12
    private const val SD3 = 3.0
    private const val SD2 = 2.0
    private const val PERCENT = 100.0
    private const val P = 0.3275911
    private const val A1 = 0.254829592
    private const val A2 = -0.284496736
    private const val A3 = 1.421413741
    private const val A4 = -1.453152027
    private const val A5 = 1.061405429
}

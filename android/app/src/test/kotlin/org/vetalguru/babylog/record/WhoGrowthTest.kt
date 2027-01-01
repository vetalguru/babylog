package org.vetalguru.babylog.record

import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.vetalguru.babylog.record.WhoGrowth.Indicator
import org.vetalguru.babylog.record.WhoGrowth.Lms

/**
 * The LMS percentile math, on made-up tables (the WHO's own tables are data
 * under their own licence and aren't needed to test the method).
 */
class WhoGrowthTest {
    private val kyiv = ZoneId.of("Europe/Kyiv")

    @Test
    fun zScoreAtTheMedianIsZero() {
        assertEquals(0.0, WhoGrowth.zScore(4.0, Lms(0, 0.2, 4.0, 0.1), false), 1e-12)
        assertEquals(0.0, WhoGrowth.zScore(4.0, Lms(0, 0.0, 4.0, 0.1), false), 1e-12)
    }

    @Test
    fun zScoreFollowsTheBoxCoxFormula() {
        val r = Lms(0, 0.5, 10.0, 0.08)
        val x = 11.0
        assertEquals(((x / 10.0).pow(0.5) - 1) / (0.5 * 0.08), WhoGrowth.zScore(x, r, false), 1e-12)
        // L = 0 is the log case.
        assertEquals(ln(x / 10.0) / 0.08, WhoGrowth.zScore(x, Lms(0, 0.0, 10.0, 0.08), false), 1e-12)
    }

    @Test
    fun restrictedZScoreStretchesBeyondThreeSd() {
        val r = Lms(0, -0.5, 10.0, 0.12)
        val sd = { k: Double -> 10.0 * (1 + -0.5 * 0.12 * k).pow(1 / -0.5) }
        // Within ±3 the restricted score is the plain one.
        val inside = sd(2.5)
        assertEquals(WhoGrowth.zScore(inside, r, false), WhoGrowth.zScore(inside, r, true), 1e-9)
        // Exactly at the 3 SD cut-off it is 3, and one 2-to-3 SD step above it is 4.
        assertEquals(3.0, WhoGrowth.zScore(sd(3.0), r, true), 1e-9)
        assertEquals(4.0, WhoGrowth.zScore(sd(3.0) + (sd(3.0) - sd(2.0)), r, true), 1e-9)
        assertEquals(-4.0, WhoGrowth.zScore(sd(-3.0) - (sd(-2.0) - sd(-3.0)), r, true), 1e-9)
        // And it's below the plain score high up, where the skew stretches the plain one.
        val high = sd(3.0) * 1.3
        assertTrue(WhoGrowth.zScore(high, r, true) != WhoGrowth.zScore(high, r, false))
    }

    @Test
    fun restrictedZScoreWithLogCase() {
        val r = Lms(0, 0.0, 5.0, 0.1)
        val sd = { k: Double -> 5.0 * exp(0.1 * k) }
        assertEquals(3.0, WhoGrowth.zScore(sd(3.0), r, true), 1e-9)
        assertEquals(-3.5, WhoGrowth.zScore(sd(-3.0) - (sd(-2.0) - sd(-3.0)) / 2, r, true), 1e-9)
    }

    @Test
    fun percentileOfNormalScores() {
        assertEquals(50.0, WhoGrowth.percentileOf(0.0), 1e-6)
        assertEquals(84.134475, WhoGrowth.percentileOf(1.0), 1e-4)
        assertEquals(2.275013, WhoGrowth.percentileOf(-2.0), 1e-4)
        assertEquals(99.865010, WhoGrowth.percentileOf(3.0), 1e-4)
        assertEquals(0.842700793, WhoGrowth.erf(1.0), 1e-6)
        assertEquals(-0.842700793, WhoGrowth.erf(-1.0), 1e-6)
    }

    @Test
    fun parsesCsvAndSortsByDay() {
        val t = WhoGrowth.parse("day,l,m,s\n1,0.3,3.5,0.14\n\n0, 0.35 ,3.3,0.146\n")
        assertEquals(listOf(Lms(0, 0.35, 3.3, 0.146), Lms(1, 0.3, 3.5, 0.14)), t)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsARowWithoutFourFields() {
        WhoGrowth.parse("day,l,m,s\n0,1,2\n")
    }

    @Test
    fun loadsOnlyTheTablesThatExist() {
        val files = mapOf(WhoGrowth.path(Indicator.WEIGHT, "female") to "day,l,m,s\n0,1,3.2,0.1\n1,1,3.3,0.1\n")
        val tables = WhoGrowth.load { name -> files[name]?.let { ByteArrayInputStream(it.toByteArray()) } }
        assertTrue(!tables.isEmpty)
        assertEquals(Lms(1, 1.0, 3.3, 0.1), tables.at(Indicator.WEIGHT, "female", 1))
        assertNull(tables.at(Indicator.WEIGHT, "male", 1))
        assertNull(tables.at(Indicator.WEIGHT, "female", 2))
        // A file that can't be opened is the same as a missing one.
        assertTrue(WhoGrowth.load { error("no assets") }.isEmpty)
        assertEquals("who-growth/lhfa_male.csv", WhoGrowth.path(Indicator.LENGTH, "male"))
    }

    @Test
    fun percentileConvertsStoredUnits() {
        // L = 1, M = 3.2 kg, S = 0.1: 3520 g is z = 1.
        val tables = WhoGrowth.Tables(mapOf((Indicator.WEIGHT to "male") to listOf(Lms(0, 1.0, 3.2, 0.1))))
        assertEquals(84.134475, tables.percentile(Indicator.WEIGHT, "male", 0, 3520)!!, 1e-3)
        assertNull(tables.percentile(Indicator.WEIGHT, "male", 5, 3520))
        // Length in mm against a table in cm: 500 mm at M = 50 cm is P50.
        val len = WhoGrowth.Tables(mapOf((Indicator.LENGTH to "female") to listOf(Lms(0, 1.0, 50.0, 0.04))))
        assertEquals(50.0, len.percentile(Indicator.LENGTH, "female", 0, 500)!!, 1e-6)
    }

    @Test
    fun ageInDaysUsesTheLocalDay() {
        val born = LocalDate.of(2026, 12, 1)
        // 2026-12-22 23:30 Kyiv is 21:30 UTC: day 21 in Kyiv.
        assertEquals(21, WhoGrowth.ageDays(born, 1_797_975_000_000L, kyiv))
        assertEquals(0, WhoGrowth.ageDays(born, LocalDate.of(2026, 12, 1).atStartOfDay(kyiv).toInstant().toEpochMilli(), kyiv))
    }

    @Test
    fun percentilesForAChild() {
        val born = LocalDate.of(2026, 12, 1)
        val at = born.plusDays(2).atTime(12, 0).atZone(kyiv).toInstant().toEpochMilli()
        val rows = listOf(Lms(0, 1.0, 3.0, 0.1), Lms(1, 1.0, 3.1, 0.1), Lms(2, 1.0, 3.2, 0.1))
        val tables = WhoGrowth.Tables(
            mapOf(
                (Indicator.WEIGHT to "female") to rows,
                (Indicator.HEAD to "female") to listOf(Lms(0, 1.0, 34.0, 0.03), Lms(1, 1.0, 34.0, 0.03), Lms(2, 1.0, 34.0, 0.03)),
            ),
        )
        val latest = LatestGrowth(Measured(at, 3200), Measured(at, 500), Measured(at, 340))
        val p = WhoGrowth.percentiles(tables, "female", "2026-12-01", latest, kyiv)
        assertEquals(50.0, p[Indicator.WEIGHT]!!, 1e-6)
        assertEquals(50.0, p[Indicator.HEAD]!!, 1e-6)
        assertNull(p[Indicator.LENGTH]) // no length table
        // Unknown sex, no birth date, a bad date or no tables give nothing.
        assertTrue(WhoGrowth.percentiles(tables, null, "2026-12-01", latest, kyiv).isEmpty())
        assertTrue(WhoGrowth.percentiles(tables, "female", null, latest, kyiv).isEmpty())
        assertTrue(WhoGrowth.percentiles(tables, "female", "1 Dec", latest, kyiv).isEmpty())
        assertTrue(WhoGrowth.percentiles(WhoGrowth.Tables(emptyMap()), "female", "2026-12-01", latest, kyiv).isEmpty())
        assertTrue(WhoGrowth.percentiles(tables, "female", "2026-12-01", LatestGrowth(), kyiv).isEmpty())
    }

    @Test
    fun labels() {
        assertEquals("P50", WhoGrowth.label(50.7))
        assertEquals("P1", WhoGrowth.label(1.0))
        assertEquals("<P1", WhoGrowth.label(0.4))
        assertEquals("P99", WhoGrowth.label(99.0))
        assertEquals(">P99", WhoGrowth.label(99.6))
    }

    // The WHO percentile lines on the weight chart.

    @Test
    fun valueAtTurnsTheZScoreRound() {
        for (r in listOf(Lms(0, 0.35, 4.2, 0.13), Lms(0, 0.0, 4.2, 0.13), Lms(0, -0.4, 50.0, 0.04))) {
            for (z in listOf(-1.881, -1.036, 0.0, 1.036, 1.881)) {
                assertEquals(z, WhoGrowth.zScore(WhoCurves.valueAt(r, z), r, false), 1e-9)
            }
        }
        assertEquals(4.2, WhoCurves.valueAt(Lms(0, 0.35, 4.2, 0.13), 0.0), 1e-12)
    }

    @Test
    fun theCurvesAreTheWhoPercentiles() {
        assertEquals(listOf(3, 15, 50, 85, 97), WhoCurves.CURVES.map { it.first })
        for ((p, z) in WhoCurves.CURVES) assertEquals(p.toDouble(), WhoGrowth.percentileOf(z), 0.01)
    }

    private val threeDays = WhoGrowth.Tables(
        mapOf((Indicator.WEIGHT to "female") to listOf(Lms(0, 1.0, 3.2, 0.1), Lms(1, 1.0, 3.25, 0.1), Lms(2, 1.0, 3.3, 0.1))),
    )
    private fun kyivMs(d: String, time: String = "00:00") = java.time.LocalDateTime.parse("${d}T$time").atZone(kyiv).toInstant().toEpochMilli()

    @Test
    fun aCurveHasAPointAtNoonForEachDayOfAgeInGrams() {
        val curves = WhoCurves.of(threeDays, Indicator.WEIGHT, "female", "2026-12-01", kyivMs("2026-12-01"), kyivMs("2026-12-04"), kyiv)
        assertEquals(listOf(3, 15, 50, 85, 97), curves.map { it.percentile })
        val median = curves.single { it.percentile == 50 }.points
        assertEquals(listOf(kyivMs("2026-12-01", "12:00"), kyivMs("2026-12-02", "12:00"), kyivMs("2026-12-03", "12:00")), median.map { it.at })
        assertEquals(listOf(3200.0, 3250.0, 3300.0), median.map { it.value }.map { Math.round(it * 1e6) / 1e6 })
        // L = 1: M (1 + S z).
        assertEquals(3200 * (1 + 0.1 * 1.8808), curves.last().points.first().value, 1e-6)
        assertEquals(3200 * (1 - 0.1 * 1.8808), curves.first().points.first().value, 1e-6)
    }

    @Test
    fun noCurveBeforeBirthOrBeyondTheTablesOrWithoutSexOrBirthDate() {
        val from = kyivMs("2026-11-20")
        val to = kyivMs("2026-12-10")
        val median = WhoCurves.of(threeDays, Indicator.WEIGHT, "female", "2026-12-01", from, to, kyiv).single { it.percentile == 50 }
        // From birth, and only the days the table has.
        assertEquals(listOf(kyivMs("2026-12-01", "12:00"), kyivMs("2026-12-02", "12:00"), kyivMs("2026-12-03", "12:00")), median.points.map { it.at })
        assertTrue(WhoCurves.of(threeDays, Indicator.WEIGHT, null, "2026-12-01", from, to, kyiv).isEmpty())
        assertTrue(WhoCurves.of(threeDays, Indicator.WEIGHT, "female", null, from, to, kyiv).isEmpty())
        assertTrue(WhoCurves.of(threeDays, Indicator.WEIGHT, "male", "2026-12-01", from, to, kyiv).isEmpty())
        assertTrue(WhoCurves.of(WhoGrowth.Tables(emptyMap()), Indicator.WEIGHT, "female", "2026-12-01", from, to, kyiv).isEmpty())
        assertTrue(WhoCurves.of(threeDays, Indicator.WEIGHT, "female", "2026-12-20", from, to, kyiv).isEmpty())
    }

    @Test
    fun aLongSpanKeepsAboutSixtyPointsAndItsLastDay() {
        val year = WhoGrowth.Tables(mapOf((Indicator.WEIGHT to "male") to (0..400).map { Lms(it, 1.0, 3.3 + it * 0.02, 0.1) }))
        val median = WhoCurves.of(year, Indicator.WEIGHT, "male", "2026-01-01", kyivMs("2026-01-01"), kyivMs("2027-01-01"), kyiv)
            .single { it.percentile == 50 }.points
        assertTrue(median.size in 55..65)
        assertEquals(kyivMs("2026-12-31", "12:00"), median.last().at)
        assertEquals(3.3 + 364 * 0.02, median.last().value / 1000, 1e-9)
    }
}

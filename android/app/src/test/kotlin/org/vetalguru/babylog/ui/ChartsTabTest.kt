package org.vetalguru.babylog.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.ZoneOffset
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.record.Charts

/** A tap on a bar or a point says its day and value (the charts on their own, the clock running). */
@RunWith(AndroidJUnit4::class)
class ChartsTabTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun aTapOnABarSaysItsDay() {
        val labels = listOf("23 Dec", "24 Dec", "25 Dec")
        compose.setContent {
            BarChart(listOf(listOf(8.0, 2.0), listOf(7.0, 3.0), listOf(5.0, 1.0)), listOf(Color.Red, Color.Blue), labels, { "%.0f".format(it) }) { i ->
                "${labels[i]}: bar $i"
            }
        }
        compose.onNodeWithTag("chart_picked").assertTextEquals("Tap a bar or a point to see its day")
        compose.onNodeWithTag("chart_canvas").performTouchInput { click(centerRight.copy(x = centerRight.x - 1f)) }
        compose.onNodeWithTag("chart_picked").assertTextEquals("25 Dec: bar 2")
        compose.onNodeWithTag("chart_canvas").performTouchInput { click(centerLeft.copy(x = centerLeft.x + 1f)) }
        compose.onNodeWithTag("chart_picked").assertTextEquals("23 Dec: bar 0")
    }

    @Test
    fun aTapPicksTheNearestPoint() {
        val day = 86_400_000L
        val points = listOf(Charts.Point(0, 3400.0), Charts.Point(5 * day, 3600.0), Charts.Point(9 * day, 3750.0))
        compose.setContent {
            LineChart(points, 0, 10 * day, ZoneOffset.UTC, Color.Green, { "%.1f".format(it / 1000) }, emptyList(), 200.0) { p -> "${p.value.toInt()} g" }
        }
        compose.onNodeWithTag("chart_canvas").performTouchInput { click(center) }
        compose.onNodeWithTag("chart_picked").assertTextEquals("3600 g")
        compose.onNodeWithTag("chart_canvas").performTouchInput { click(centerRight) }
        compose.onNodeWithTag("chart_picked").assertTextEquals("3750 g")
    }

    @Test
    fun theWeightChartSaysWhichWhoLinesItDraws() {
        val day = 86_400_000L
        val curves = org.vetalguru.babylog.record.WhoCurves.CURVES.map { (p, _) ->
            org.vetalguru.babylog.record.WhoCurves.Curve(p, listOf(Charts.Point(0, 3000.0 + p * 10), Charts.Point(6 * day, 3300.0 + p * 10)))
        }
        val data = Charts.Data(
            org.vetalguru.babylog.record.ChartPeriod.WEEK,
            bars = listOf(Charts.Bar(java.time.LocalDate.of(1970, 1, 1), 1, org.vetalguru.babylog.record.DaySummary())),
            from = 0,
            to = 7 * day,
            weights = listOf(Charts.Point(day, 3400.0)),
            weightCurves = curves,
        )
        compose.setContent { ChartsTab(androidx.compose.ui.Modifier, data, ZoneOffset.UTC, 7 * day) {} }
        compose.onNodeWithTag("chart_who_curves").assertTextEquals("Lines: WHO percentiles 3, 15, 50, 85, 97")
    }

    @Test
    fun withoutCurvesThereIsNoWhoLine() {
        val day = 86_400_000L
        val data = Charts.Data(
            org.vetalguru.babylog.record.ChartPeriod.WEEK,
            bars = listOf(Charts.Bar(java.time.LocalDate.of(1970, 1, 1), 1, org.vetalguru.babylog.record.DaySummary())),
            from = 0,
            to = 7 * day,
            weights = listOf(Charts.Point(day, 3400.0)),
        )
        compose.setContent { ChartsTab(androidx.compose.ui.Modifier, data, ZoneOffset.UTC, 7 * day) {} }
        compose.onNodeWithTag("chart_who_curves").assertDoesNotExist()
    }
}

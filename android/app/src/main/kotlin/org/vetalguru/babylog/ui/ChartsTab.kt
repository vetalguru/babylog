package org.vetalguru.babylog.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.vetalguru.babylog.R
import org.vetalguru.babylog.record.ChartPeriod
import org.vetalguru.babylog.record.Charts
import org.vetalguru.babylog.record.DayBar
import org.vetalguru.babylog.record.Temperature

/**
 * The Charts tab: one period for all, bars a day (a week's or a month's
 * average over longer periods) for feedings, sleep and diapers, the
 * weights and temperatures as points, and the last days hour by hour.
 * A tap on a bar or a point says its day and value.
 */
@Composable
fun ChartsTab(modifier: Modifier, data: Charts.Data, zone: ZoneId, now: Long, onPeriod: (ChartPeriod) -> Unit) {
    val res = LocalContext.current.resources
    val locale = LocalConfiguration.current.locales[0]
    Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for (p in Charts.PERIODS) {
            FilterChip(
                p == data.period,
                { onPeriod(p) },
                label = { Text(stringResource(periodRes(p))) },
                modifier = Modifier.testTag("chart_period_${p.name.lowercase()}"),
            )
        }
    }
    if (data.bars.isEmpty()) {
        EmptyHint(modifier, R.string.hint_charts, "hint_charts")
        return
    }
    val dayFmt = DateTimeFormatter.ofPattern("d MMM", locale)
    val barLabel = { b: Charts.Bar ->
        if (b.days == 1) dayFmt.format(b.first) else "${dayFmt.format(b.first)}–${dayFmt.format(b.first.plusDays(b.days - 1L))}"
    }
    val avg = data.barDays > 1
    val one = { x: Double -> String.format(locale, if (avg) "%.1f" else "%.0f", x) }

    val feeds = data.bars.map { listOf(it.perDay(it.summary.feedings.toDouble())) }
    ChartCard(modifier, R.string.chart_feedings, avg, "chart_feedings") {
        if (data.bars.all { it.summary.feedings == 0 }) {
            Empty(R.string.chart_empty_feedings)
        } else {
            BarChart(feeds, listOf(actionColor(Action.FEED)), data.bars.map(barLabel), { one(it) }) { i ->
                val b = data.bars[i]
                val ml = b.summary.breastMilkMl + b.summary.formulaMl
                res.getString(R.string.chart_feedings_detail, barLabel(b), one(b.perDay(b.summary.feedings.toDouble()))) +
                    if (ml > 0) " · " + res.getString(R.string.chart_ml, one(b.perDay(ml.toDouble()))) else ""
            }
        }
    }

    val sleep = data.bars.map { listOf(it.perDay(it.summary.sleepMs / HOUR_MS)) }
    ChartCard(modifier, R.string.chart_sleep, avg, "chart_sleep") {
        if (data.bars.all { it.summary.sleepMs == 0L }) {
            Empty(R.string.chart_empty_sleep)
        } else {
            BarChart(sleep, listOf(actionColor(Action.SLEEP)), data.bars.map(barLabel), { String.format(locale, "%.0f", it) }) { i ->
                val b = data.bars[i]
                res.getString(R.string.chart_sleep_detail, barLabel(b), durationText(res, (b.summary.sleepMs / b.days)))
            }
        }
    }

    val wetColor = actionColor(Action.DIAPER)
    val dirtyColor = Palette.of(Action.FEED, LocalLook.current).copy(alpha = DIRTY_ALPHA)
    ChartCard(modifier, R.string.chart_diapers, avg, "chart_diapers") {
        if (data.bars.all { it.summary.diapers == 0 }) {
            Empty(R.string.chart_empty_diapers)
        } else {
            val stacks = data.bars.map { listOf(it.perDay(it.summary.wet.toDouble()), it.perDay(it.summary.dirty.toDouble())) }
            BarChart(stacks, listOf(wetColor, dirtyColor), data.bars.map(barLabel), { one(it) }) { i ->
                val b = data.bars[i]
                res.getString(
                    R.string.chart_diapers_detail,
                    barLabel(b),
                    one(b.perDay(b.summary.wet.toDouble())),
                    one(b.perDay(b.summary.dirty.toDouble())),
                )
            }
            Legend(listOf(wetColor to stringResource(R.string.chart_wet), dirtyColor to stringResource(R.string.chart_dirty)))
        }
    }

    val pointFmt = DateTimeFormatter.ofPattern("d MMM, HH:mm", locale).withZone(zone)
    ChartCard(modifier, R.string.chart_weight, false, "chart_weight") {
        if (data.weights.isEmpty()) {
            Empty(R.string.chart_empty_weight)
        } else {
            val curveColor = MaterialTheme.colorScheme.outline
            val curves = data.weightCurves.map { c ->
                c.points to
                    if (c.percentile == MEDIAN) curveColor else curveColor.copy(alpha = CURVE_ALPHA)
            }
            LineChart(data.weights, data.from, data.to, zone, actionColor(Action.GROWTH), {
                String.format(locale, "%.1f", it / GRAMS)
            }, emptyList(), WEIGHT_PAD, curves) { p ->
                pointFmt.format(Instant.ofEpochMilli(p.at)) + ": " + res.getString(R.string.desc_growth_weight, p.value.toInt())
            }
            if (data.weightCurves.isNotEmpty()) {
                Text(
                    stringResource(R.string.chart_who_curves, data.weightCurves.joinToString(", ") { it.percentile.toString() }),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.testTag("chart_who_curves"),
                )
            }
        }
    }

    ChartCard(modifier, R.string.now_temperature, false, "chart_temperature") {
        if (data.temperatures.isEmpty()) {
            Empty(R.string.chart_empty_temperature)
        } else {
            val lines = listOf(
                (Temperature.NORMAL_MAX + TENTH) to MaterialTheme.colorScheme.tertiary,
                Temperature.FEVER to MaterialTheme.colorScheme.error,
            )
            LineChart(data.temperatures, data.from, data.to, zone, actionColor(Action.HEALTH), {
                String.format(locale, "%.1f", it)
            }, lines, TEMP_PAD) { p ->
                pointFmt.format(Instant.ofEpochMilli(p.at)) + ": " + Temperature.text(p.value, locale) + ", " +
                    res.getString(levelRes(Temperature.level(p.value)))
            }
        }
    }

    ChartCard(modifier, R.string.chart_rhythm, false, "chart_rhythm") {
        RhythmChart(data.rhythm, DateTimeFormatter.ofPattern("EEE d", locale), now, zone)
        Legend(
            listOf(
                dayBarColor(DayBar.Kind.SLEEP) to stringResource(R.string.now_sleep),
                dayBarColor(DayBar.Kind.FEED) to stringResource(R.string.now_feeding),
                dayBarColor(DayBar.Kind.WALK) to stringResource(R.string.now_walk),
                dayBarColor(DayBar.Kind.DIAPER) to stringResource(R.string.now_diaper),
            ),
        )
    }
}

fun periodRes(p: ChartPeriod): Int = when (p) {
    ChartPeriod.WEEK -> R.string.period_week
    ChartPeriod.MONTH -> R.string.period_month
    ChartPeriod.WEEKS_4 -> R.string.period_4w
    ChartPeriod.WEEKS_8 -> R.string.period_8w
    ChartPeriod.MONTHS_3 -> R.string.period_3m
    ChartPeriod.MONTHS_6 -> R.string.period_6m
    ChartPeriod.YEAR -> R.string.period_year
    ChartPeriod.ALL -> R.string.period_all
}

@Composable
private fun ChartCard(modifier: Modifier, title: Int, average: Boolean, tag: String, content: @Composable () -> Unit) {
    Card(modifier.testTag(tag)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            if (average) {
                Text(
                    stringResource(R.string.chart_average),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            content()
        }
    }
}

@Composable
private fun Empty(text: Int) {
    Text(stringResource(text), color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.testTag("chart_empty"))
}

@Composable
private fun Legend(items: List<Pair<Color, String>>) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.horizontalScroll(rememberScrollState())) {
        for ((c, label) in items) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(10.dp).background(c, CircleShape))
                Text(label, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** The text under a chart's title when a bar or point is tapped, or the hint to tap one. */
@Composable
private fun Picked(text: String?) {
    Text(
        text ?: stringResource(R.string.chart_tap),
        style = MaterialTheme.typography.bodyMedium,
        color = if (text == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.testTag("chart_picked"),
    )
}

/**
 * Bars of stacked parts ([colors] bottom up), the top value on the left
 * axis and the first and last bar's day under it; a tap picks a bar.
 */
@Composable
fun BarChart(bars: List<List<Double>>, colors: List<Color>, labels: List<String>, axis: (Double) -> String, detail: (Int) -> String) {
    var picked by remember(bars) { mutableStateOf<Int?>(null) }
    val top = niceTop(bars.maxOf { it.sum() })
    val grid = MaterialTheme.colorScheme.outlineVariant
    val mark = MaterialTheme.colorScheme.onSurface
    Picked(picked?.let(detail))
    Row {
        Column(Modifier.height(CHART_H.dp).width(AXIS_W.dp), verticalArrangement = Arrangement.SpaceBetween) {
            AxisText(axis(top))
            AxisText(axis(top / 2))
            AxisText(axis(0.0))
        }
        Canvas(
            Modifier.weight(1f).height(CHART_H.dp).testTag("chart_canvas")
                .semantics { contentDescription = labels.indices.joinToString("; ") { detail(it) } }
                .pointerInput(bars) {
                    detectTapGestures { o -> picked = (o.x / size.width * bars.size).toInt().coerceIn(0, bars.lastIndex) }
                },
        ) {
            val slot = size.width / bars.size
            val w = (slot * BAR_SHARE).coerceAtMost(MAX_BAR.dp.toPx())
            for (y in listOf(0f, size.height / 2, size.height)) drawLine(grid, Offset(0f, y), Offset(size.width, y), 1f)
            bars.forEachIndexed { i, parts ->
                var bottom = size.height
                val x = i * slot + (slot - w) / 2
                parts.forEachIndexed { k, v ->
                    val h = (v / top).toFloat() * size.height
                    if (h > 0f) drawRoundRect(colors[k % colors.size], Offset(x, bottom - h), Size(w, h), CornerRadius(RADIUS, RADIUS))
                    bottom -= h
                }
                if (i == picked) drawRect(mark, Offset(x, 0f), Size(w, size.height), alpha = PICK_ALPHA)
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(start = AXIS_W.dp)) {
        AxisText(labels.first(), Modifier.weight(1f))
        if (labels.size > 1) AxisText(labels.last())
    }
}

/** Points joined by a line over [from]..[to], with dashed lines at [lines]; a tap picks the nearest point. */
@Composable
fun LineChart(
    points: List<Charts.Point>,
    from: Long,
    to: Long,
    zone: ZoneId,
    color: Color,
    axis: (Double) -> String,
    lines: List<Pair<Double, Color>>,
    minPad: Double,
    curves: List<Pair<List<Charts.Point>, Color>> = emptyList(),
    detail: (Charts.Point) -> String,
) {
    var picked by remember(points) { mutableStateOf<Int?>(null) }
    val values = points.map { it.value } + lines.map { it.first } + curves.flatMap { (c, _) -> c.map { it.value } }
    val pad = ((values.max() - values.min()) * LINE_PAD).coerceAtLeast(minPad)
    val low = values.min() - pad
    val high = values.max() + pad
    val grid = MaterialTheme.colorScheme.outlineVariant
    val mark = MaterialTheme.colorScheme.onSurface
    val locale = LocalConfiguration.current.locales[0]
    Picked(picked?.let { detail(points[it]) })
    Row {
        Column(Modifier.height(CHART_H.dp).width(AXIS_W.dp), verticalArrangement = Arrangement.SpaceBetween) {
            AxisText(axis(high))
            AxisText(axis((high + low) / 2))
            AxisText(axis(low))
        }
        Canvas(
            Modifier.weight(1f).height(CHART_H.dp).testTag("chart_canvas")
                .semantics { contentDescription = points.joinToString("; ") { detail(it) } }
                .pointerInput(points) {
                    detectTapGestures { o ->
                        val span = (to - from).coerceAtLeast(1L).toFloat()
                        picked = points.indices.minByOrNull { kotlin.math.abs((points[it].at - from) / span * size.width - o.x) }
                    }
                },
        ) {
            val span = (to - from).coerceAtLeast(1L).toFloat()
            fun x(at: Long) = (at - from) / span * size.width
            fun y(v: Double) = ((high - v) / (high - low)).toFloat() * size.height
            for (yy in listOf(0f, size.height / 2, size.height)) drawLine(grid, Offset(0f, yy), Offset(size.width, yy), 1f)
            val dash = PathEffect.dashPathEffect(floatArrayOf(DASH_ON, DASH_OFF))
            for ((v, c) in lines) drawLine(c, Offset(0f, y(v)), Offset(size.width, y(v)), 2f, pathEffect = dash)
            for ((c, col) in curves) {
                c.map { Offset(x(it.at), y(it.value)) }.zipWithNext().forEach { (a, b) -> drawLine(col, a, b, CURVE_W) }
            }
            val at = points.map { Offset(x(it.at), y(it.value)) }
            at.zipWithNext().forEach { (a, b) -> drawLine(color, a, b, LINE_W) }
            at.forEachIndexed { i, p ->
                drawCircle(color, DOT, p)
                if (i == picked) drawCircle(mark, DOT * 2, p, style = androidx.compose.ui.graphics.drawscope.Stroke(2f))
            }
        }
    }
    val day = DateTimeFormatter.ofPattern("d MMM", locale)
    Row(Modifier.fillMaxWidth().padding(start = AXIS_W.dp)) {
        AxisText(day.format(Instant.ofEpochMilli(from).atZone(zone)), Modifier.weight(1f))
        AxisText(day.format(Instant.ofEpochMilli(to - 1).atZone(zone)))
    }
}

/** The last days, newest on top, each a 24-hour row with the hours 0, 6, 12, 18 and 24 marked. */
@Composable
private fun RhythmChart(days: List<Charts.RhythmDay>, dayFmt: DateTimeFormatter, now: Long, zone: ZoneId) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val grid = MaterialTheme.colorScheme.outline
    val colors = DayBar.Kind.entries.associateWith { dayBarColor(it) }
    val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
    Row(Modifier.padding(start = RHYTHM_LABEL.dp)) {
        for (h in listOf("0", "6", "12", "18")) AxisText(h, Modifier.weight(1f))
        AxisText("24")
    }
    for (d in days) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.testTag("rhythm_${d.day}")) {
            AxisText(if (d.day == today) stringResource(R.string.diary_today) else dayFmt.format(d.day), Modifier.width(RHYTHM_LABEL.dp))
            Canvas(Modifier.weight(1f).height(ROW_H.dp)) {
                drawRoundRect(track, cornerRadius = CornerRadius(RADIUS, RADIUS))
                for (p in d.parts) {
                    drawRect(colors.getValue(p.kind), Offset(p.from * size.width, 0f), Size((p.to - p.from) * size.width, size.height))
                }
                for (q in 1..3) {
                    drawLine(
                        grid,
                        Offset(size.width * q / 4, 0f),
                        Offset(size.width * q / 4, size.height),
                        1f,
                        alpha = GRID_ALPHA,
                    )
                }
            }
        }
    }
}

@Composable
private fun AxisText(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier,
        maxLines = 1,
    )
}

/** A round top for the axis: 1, 2, 5 or 10 times a power of ten, above [max]. */
@Suppress("MagicNumber") // the round steps are the definition
fun niceTop(max: Double): Double {
    if (max <= 0.0) return 1.0
    var unit = 1.0
    while (unit * 10 < max) unit *= 10
    while (unit > max) unit /= 10
    return listOf(1.0, 2.0, 5.0, 10.0).map { it * unit }.first { it >= max }
}

private const val HOUR_MS = 3_600_000.0
private const val GRAMS = 1000.0
private const val TENTH = 0.1
private const val CHART_H = 140
private const val AXIS_W = 36
private const val MAX_BAR = 28
private const val BAR_SHARE = 0.7f
private const val RADIUS = 6f
private const val PICK_ALPHA = 0.12f
private const val DIRTY_ALPHA = 0.85f
private const val LINE_PAD = 0.15

// At least this much above and below the points: 200 g for a weight, 0.3 °C for a temperature.
private const val WEIGHT_PAD = 200.0
private const val MEDIAN = 50
private const val CURVE_ALPHA = 0.45f
private const val CURVE_W = 1.5f
private const val TEMP_PAD = 0.3
private const val DASH_ON = 10f
private const val DASH_OFF = 8f
private const val LINE_W = 3f
private const val DOT = 7f
private const val RHYTHM_LABEL = 56
private const val ROW_H = 14
private const val GRID_ALPHA = 0.4f

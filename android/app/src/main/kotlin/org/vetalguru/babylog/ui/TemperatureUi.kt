package org.vetalguru.babylog.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import org.vetalguru.babylog.R
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.Temperature
import org.vetalguru.babylog.record.When

/** The words for a level; the usual temperature says so plainly, not as an illness. */
fun levelRes(level: Temperature.Level): Int = when (level) {
    Temperature.Level.NORMAL -> R.string.temp_normal
    Temperature.Level.RAISED -> R.string.temp_raised
    Temperature.Level.FEVER -> R.string.temp_fever
}

@Composable
fun levelColor(level: Temperature.Level): Color = when (level) {
    Temperature.Level.NORMAL -> MaterialTheme.colorScheme.onSurfaceVariant
    Temperature.Level.RAISED -> MaterialTheme.colorScheme.tertiary
    Temperature.Level.FEVER -> MaterialTheme.colorScheme.error
}

/** A temperature in large digits with steps of 0.1 and 1 °C on both sides, and what it means. */
@Composable
fun TemperatureStepper(value: Double, onChange: (Double) -> Unit) {
    val locale = LocalConfiguration.current.locales[0]
    val level = Temperature.level(value)
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            Temperature.text(value, locale),
            style = MaterialTheme.typography.displaySmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.testTag("temp_value"),
        )
        Text(stringResource(levelRes(level)), color = levelColor(level), modifier = Modifier.testTag("temp_level"))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((delta, tag) in steps) {
                OutlinedButton(onClick = { onChange(Temperature.step(value, delta)) }, modifier = Modifier.testTag(tag)) {
                    Text(String.format(locale, "%+.1f", delta))
                }
            }
        }
        if (level == Temperature.Level.FEVER) {
            Text(
                stringResource(R.string.temp_fever_hint),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private val steps = listOf(-WHOLE to "temp_minus1", -STEP to "temp_minus", STEP to "temp_plus", WHOLE to "temp_plus1")

/** A new measurement: starts from the last one (or 36.6), at [start] (now, or the time picked to add a forgotten one). */
@Composable
fun TemperatureDialog(initial: Double, start: Long, now: Long, zone: ZoneId, onDismiss: () -> Unit, onSave: (Long, Double) -> Unit) {
    var value by remember { mutableDoubleStateOf(Temperature.round1(initial)) }
    var at by remember { mutableLongStateOf(start) }
    val future = When.problem(at, null, now) != null
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.now_temperature)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                TemperatureStepper(value) { value = it }
                DateTimeField(R.string.temp_at, at, zone, "temp_at", now) { at = it }
                if (future) Text(stringResource(R.string.edit_in_future), color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(at, value) }, enabled = !future, modifier = Modifier.testTag("temp_save")) {
                Text(stringResource(R.string.now_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

/** How far back the temperature chart looks. */
enum class TempPeriod(val label: Int, val days: Long?) {
    WEEK(R.string.temp_days_7, WEEK_DAYS),
    MONTH(R.string.temp_days_30, MONTH_DAYS),
    ALL(R.string.temp_all, null),
}

/**
 * The Health tab's temperature: the last measurement and when, a chart of
 * the chosen period with the 37.5 and 38.0 lines, and the latest few, each
 * opening for a fix.
 */
@Composable
fun TemperatureCard(
    modifier: Modifier,
    readings: List<Temperature.Reading>,
    now: Long,
    zone: ZoneId,
    agoText: (Long) -> String,
    onMeasure: () -> Unit,
    onOpen: (Event) -> Unit,
) {
    val locale = LocalConfiguration.current.locales[0]
    var period by remember { mutableStateOf(TempPeriod.WEEK) }
    Card(modifier.testTag("temperature")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.now_temperature), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onMeasure, modifier = Modifier.testTag("temp_measure")) { Text(stringResource(R.string.temp_measure)) }
            }
            val last = readings.lastOrNull()
            if (last == null) {
                Text(stringResource(R.string.temp_none), modifier = Modifier.testTag("temp_none"))
                return@Column
            }
            val level = Temperature.level(last.celsius)
            Text(
                stringResource(R.string.temp_last, Temperature.text(last.celsius, locale), agoText(now - last.at)) +
                    " · " + stringResource(levelRes(level)),
                color = if (level == Temperature.Level.NORMAL) MaterialTheme.colorScheme.onSurface else levelColor(level),
                modifier = Modifier.testTag("temp_last"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (p in TempPeriod.entries) {
                    FilterChip(p == period, {
                        period = p
                    }, label = { Text(stringResource(p.label)) }, modifier = Modifier.testTag("temp_period_${p.name.lowercase()}"))
                }
            }
            val from = period.days?.let { now - it * DAY_MS } ?: readings.first().at
            val shown = readings.filter { it.at >= from }
            TemperatureChart(shown, from, now, locale)
            Text(stringResource(R.string.temp_recent), style = MaterialTheme.typography.labelLarge)
            val time = DateTimeFormatter.ofPattern("d MMM, HH:mm", locale).withZone(zone)
            for (r in readings.takeLast(RECENT).asReversed()) {
                val l = Temperature.level(r.celsius)
                Row(Modifier.fillMaxWidth().clickable { onOpen(r.event) }.padding(vertical = 4.dp).testTag("temp_row_${r.event.id}")) {
                    Text(time.format(Instant.ofEpochMilli(r.at)), modifier = Modifier.weight(1f))
                    Text(
                        Temperature.text(r.celsius, locale),
                        fontWeight = FontWeight.SemiBold,
                        color = if (l ==
                            Temperature.Level.NORMAL
                        ) {
                            Color.Unspecified
                        } else {
                            levelColor(l)
                        },
                    )
                }
            }
        }
    }
}

/** The readings as dots joined by a line, 35 to 40 °C (wider if a reading is outside), with dashed lines at 37.5 and 38.0. */
@Composable
fun TemperatureChart(readings: List<Temperature.Reading>, from: Long, to: Long, locale: Locale) {
    val low = minOf(CHART_LOW, readings.minOfOrNull { it.celsius } ?: CHART_LOW)
    val high = maxOf(CHART_HIGH, readings.maxOfOrNull { it.celsius } ?: CHART_HIGH)
    val line = MaterialTheme.colorScheme.primary
    val grid = MaterialTheme.colorScheme.outlineVariant
    val raised = MaterialTheme.colorScheme.tertiary
    val fever = MaterialTheme.colorScheme.error
    val normal = MaterialTheme.colorScheme.onSurfaceVariant
    val top = readings.maxByOrNull { it.celsius }
    val description = stringResource(R.string.temp_chart, readings.size, top?.let { Temperature.text(it.celsius, locale) } ?: "–")
    Canvas(Modifier.fillMaxWidth().height(160.dp).testTag("temp_chart").semantics { contentDescription = description }) {
        val span = (to - from).coerceAtLeast(1L).toFloat()
        fun x(at: Long) = (at - from) / span * size.width
        fun y(c: Double) = ((high - c) / (high - low)).toFloat() * size.height
        val dash = PathEffect.dashPathEffect(floatArrayOf(DASH_ON, DASH_OFF))
        drawLine(
            raised,
            Offset(0f, y(Temperature.NORMAL_MAX + STEP)),
            Offset(size.width, y(Temperature.NORMAL_MAX + STEP)),
            2f,
            pathEffect = dash,
        )
        drawLine(fever, Offset(0f, y(Temperature.FEVER)), Offset(size.width, y(Temperature.FEVER)), 2f, pathEffect = dash)
        drawLine(grid, Offset(0f, size.height), Offset(size.width, size.height), 1f)
        val points = readings.map { Offset(x(it.at), y(it.celsius)) to Temperature.level(it.celsius) }
        points.zipWithNext().forEach { (a, b) -> drawLine(line, a.first, b.first, 3f) }
        for ((p, level) in points) {
            val c = when (level) {
                Temperature.Level.NORMAL -> normal
                Temperature.Level.RAISED -> raised
                Temperature.Level.FEVER -> fever
            }
            drawCircle(c, DOT, p)
        }
    }
}

private const val DAY_MS = 86_400_000L
private const val RECENT = 5
private const val CHART_LOW = 35.0
private const val CHART_HIGH = 40.0
private const val STEP = 0.1
private const val WHOLE = 1.0
private const val WEEK_DAYS = 7L
private const val MONTH_DAYS = 30L
private const val DASH_ON = 10f
private const val DASH_OFF = 8f
private const val DOT = 7f

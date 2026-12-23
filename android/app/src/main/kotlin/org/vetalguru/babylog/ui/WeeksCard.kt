package org.vetalguru.babylog.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.vetalguru.babylog.R
import org.vetalguru.babylog.record.DayRange
import org.vetalguru.babylog.record.DaySummary

/** Days in one block of the weekly chart. */
private const val DAYS = 7
private const val DAY_MS = 24 * 3_600_000.0

/** A week's averages a day: hours of sleep, and feedings. */
data class WeekAverage(val sleepHours: Double, val feedings: Double) {
    /** Sleep as a share of the day, 0 to 1, for the bar. */
    val sleepShare: Float get() = (sleepHours / 24.0).coerceIn(0.0, 1.0).toFloat()

    companion object {
        fun of(s: DaySummary) = WeekAverage(s.sleepMs / DAY_MS * 24.0 / DAYS, s.feedings.toDouble() / DAYS)
    }
}

/**
 * The last eight weeks, newest last: average hours of sleep a day as a bar
 * on a 24-hour scale, and average feedings a day.
 */
@Composable
fun WeeksCard(modifier: Modifier, weeks: List<Pair<DayRange, DaySummary>>, zone: ZoneId) {
    val locale = LocalConfiguration.current.locales[0]
    val fmt = DateTimeFormatter.ofPattern("d MMM", locale)
    Card(modifier.testTag("weeks")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.weeks_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.weeks_legend), style = MaterialTheme.typography.labelMedium)
            for ((i, w) in weeks.withIndex()) {
                val (range, s) = w
                val avg = WeekAverage.of(s)
                val from = Instant.ofEpochMilli(range.start).atZone(zone)
                val sleep = String.format(locale, "%.1f", avg.sleepHours)
                val feedings = String.format(locale, "%.1f", avg.feedings)
                Row(
                    Modifier.testTag("weeks_row_$i").semantics { contentDescription = "${fmt.format(from)}: $sleep, $feedings" },
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(fmt.format(from), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(64.dp))
                    Box(
                        Modifier
                            .weight(1f)
                            .height(12.dp)
                            .background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(6.dp)),
                    ) {
                        Box(
                            Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(avg.sleepShare)
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(6.dp))
                                .testTag("weeks_bar_$i"),
                        )
                    }
                    Text(
                        stringResource(R.string.weeks_hours, sleep),
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.width(56.dp),
                        textAlign = TextAlign.End,
                    )
                    Text(feedings, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(40.dp), textAlign = TextAlign.End)
                }
            }
        }
    }
}

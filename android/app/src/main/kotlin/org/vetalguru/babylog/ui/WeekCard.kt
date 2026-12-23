package org.vetalguru.babylog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.vetalguru.babylog.R
import org.vetalguru.babylog.record.DayRange
import org.vetalguru.babylog.record.DaySummary

/** The last seven days, today last: hours of sleep, feedings and diapers a day. */
@Composable
fun WeekCard(modifier: Modifier, week: List<Pair<DayRange, DaySummary>>, zone: ZoneId) {
    val res = LocalContext.current.resources
    val day = DateTimeFormatter.ofPattern("EEE d", LocalConfiguration.current.locales[0])
    Card(modifier.testTag("week")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.week_title), style = MaterialTheme.typography.titleMedium)
            WeekRow(
                Modifier,
                "",
                stringResource(R.string.week_sleep),
                stringResource(R.string.week_feedings),
                stringResource(R.string.week_diapers),
                header = true,
            )
            for ((i, d) in week.withIndex()) {
                val (range, s) = d
                WeekRow(
                    Modifier.testTag("week_row_$i"),
                    day.format(Instant.ofEpochMilli(range.start).atZone(zone)),
                    durationText(res, s.sleepMs),
                    "${s.feedings}",
                    "${s.diapers}",
                )
            }
        }
    }
}

@Composable
private fun WeekRow(modifier: Modifier, day: String, sleep: String, feedings: String, diapers: String, header: Boolean = false) {
    val style = if (header) MaterialTheme.typography.labelMedium else MaterialTheme.typography.bodyMedium
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(day, style = style, modifier = Modifier.weight(1f))
        Text(sleep, style = style, modifier = Modifier.width(96.dp), textAlign = TextAlign.End)
        Text(feedings, style = style, modifier = Modifier.width(72.dp), textAlign = TextAlign.End)
        Text(diapers, style = style, modifier = Modifier.width(72.dp), textAlign = TextAlign.End)
    }
}

package org.vetalguru.babylog.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import org.vetalguru.babylog.R
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.Day
import org.vetalguru.babylog.record.DayRange
import org.vetalguru.babylog.record.DaySummary

/** One day of the diary: its records, newest first, and its totals. */
data class Diary(val range: DayRange, val daysBack: Int, val events: List<Event>, val summary: DaySummary)

/** The day [daysBack] days before today, by the calendar, so a clock change does not shift it. */
fun diaryRange(daysBack: Int, now: Long, zone: ZoneId): DayRange {
    val date = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().minusDays(daysBack.toLong())
    return Day.of(date.atTime(LocalTime.NOON).atZone(zone).toInstant().toEpochMilli(), zone)
}

suspend fun loadDiary(store: LocalStore, childId: String, daysBack: Int, now: Long, zone: ZoneId): Diary {
    val range = diaryRange(daysBack, now, zone)
    val events = store.day(childId, range.start, range.end)
    return Diary(range, daysBack, events, Day.summary(events, range.start, range.end, now))
}

/** Back a day down to the birth date (when known), the day's name, and forward a day up to today. */
@Composable
fun DayStepper(modifier: Modifier, diary: Diary, zone: ZoneId, birthDate: String? = null, onStep: (Int) -> Unit) {
    val born = birthDate?.let { runCatching { java.time.LocalDate.parse(it) }.getOrNull() }
    val shown = Instant.ofEpochMilli(diary.range.start).atZone(zone).toLocalDate()
    val name = when (diary.daysBack) {
        0 -> stringResource(R.string.diary_today)
        1 -> stringResource(R.string.diary_yesterday)
        else -> DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(Instant.ofEpochMilli(diary.range.start).atZone(zone))
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        TextButton(
            onClick = { onStep(diary.daysBack + 1) },
            enabled = born == null || shown.isAfter(born),
            modifier = Modifier.testTag("diary_back"),
        ) { Text("‹") }
        Text(
            name,
            style = MaterialTheme.typography.titleMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f).testTag("diary_day"),
        )
        TextButton(
            onClick = { onStep(diary.daysBack - 1) },
            enabled = diary.daysBack > 0,
            modifier = Modifier.testTag("diary_forward"),
        ) { Text("›") }
    }
}

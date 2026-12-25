package org.vetalguru.babylog.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.vetalguru.babylog.record.When

/** Android's own date picker, no later than [max]. */
fun pickDate(context: Context, at: Long, zone: ZoneId, max: Long, onPick: (Long) -> Unit) {
    val d = When.date(at, zone)
    DatePickerDialog(context, { _, y, m, day ->
        onPick(When.withDate(at, zone, LocalDate.of(y, m + 1, day)))
    }, d.year, d.monthValue - 1, d.dayOfMonth)
        .apply { datePicker.maxDate = max }
        .show()
}

/** Android's own time picker: the dial, or digits with the keyboard button; 24 hours when the phone uses them. */
fun pickTime(context: Context, at: Long, zone: ZoneId, onPick: (Long) -> Unit) {
    val t = When.time(at, zone)
    TimePickerDialog(context, { _, h, m ->
        onPick(When.withTime(at, zone, LocalTime.of(h, m)))
    }, t.hour, t.minute, DateFormat.is24HourFormat(context))
        .show()
}

private val hhmm = DateTimeFormatter.ofPattern("HH:mm")

/**
 * A record's date and time: the label with the value, then a button for the
 * date and one for the time, each opening Android's picker.
 */
@Composable
fun DateTimeField(label: Int, value: Long, zone: ZoneId, tag: String, max: Long, onChange: (Long) -> Unit) {
    val context = LocalContext.current
    val time = hhmm.format(When.time(value, zone))
    Column {
        Text("${stringResource(label)}: $time", modifier = Modifier.testTag("${tag}_value"))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { pickDate(context, value, zone, max, onChange) }, modifier = Modifier.testTag("${tag}_date")) {
                Text(When.dateText(value, zone))
            }
            OutlinedButton(onClick = { pickTime(context, value, zone, onChange) }, modifier = Modifier.testTag("${tag}_time")) {
                Text(time)
            }
        }
    }
}

package org.vetalguru.babylog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.vetalguru.babylog.R
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.When

/**
 * A timer that has run for more than a day can't end now, since a record is at most a day long:
 * this asks when it really ended. The end starts at the timer's start, so nothing is saved until
 * the person picks a later time, up to [latestEnd] (now, or a day after the start).
 */
private val hhmm = DateTimeFormatter.ofPattern("HH:mm")

@Composable
fun LongTimerDialog(event: Event, zone: ZoneId, latestEnd: Long, onDismiss: () -> Unit, onSave: (Long) -> Unit) {
    var end by remember(event.id) { mutableLongStateOf(event.startedAt) }
    val ok = end > event.startedAt && end <= latestEnd
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.long_timer_title, stringResource(typeTitle(event.type)))) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(
                        R.string.long_timer_text,
                        When.dateText(event.startedAt, zone) + ", " + hhmm.format(When.time(event.startedAt, zone)),
                    ),
                    modifier = Modifier.testTag("long_timer_text"),
                )
                DateTimeField(R.string.edit_end, end, zone, "long_end", latestEnd) { end = it }
                if (end > latestEnd) Text(stringResource(R.string.long_timer_too_late), modifier = Modifier.testTag("long_timer_too_late"))
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(end) }, enabled = ok, modifier = Modifier.testTag("long_timer_save")) {
                Text(stringResource(R.string.now_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

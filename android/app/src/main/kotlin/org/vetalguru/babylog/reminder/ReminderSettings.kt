package org.vetalguru.babylog.reminder

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.vetalguru.babylog.R

/** "Remind me to feed": off, or 2 to 4 hours after the last feeding began. */
@Composable
fun ReminderSettings(modifier: Modifier, minutes: Int, onChange: (Int) -> Unit) {
    val context = LocalContext.current
    var denied by remember { mutableStateOf(false) }
    var asked by remember { mutableIntStateOf(0) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok
        onChange(asked)
    }
    Card(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.reminder_setting), style = MaterialTheme.typography.titleMedium)
            for (row in FeedingReminder.CHOICES.chunked(CHIPS_PER_ROW)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (m in row) {
                        FilterChip(
                            minutes == m,
                            {
                                val needsYes = m > 0 && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !FeedingReminder.allowed(context)
                                if (needsYes) {
                                    asked = m
                                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onChange(m)
                                }
                            },
                            label = { Text(choiceLabel(m)) },
                            modifier = Modifier.testTag("reminder_$m"),
                        )
                    }
                }
            }
            if (denied) Text(stringResource(R.string.reminder_denied), color = MaterialTheme.colorScheme.error)
        }
    }
}

private const val CHIPS_PER_ROW = 3

/** "Off", "2 h", "2 h 30 min". */
@Composable
private fun choiceLabel(m: Int): String = when {
    m == 0 -> stringResource(R.string.reminder_off)
    m % 60 == 0 -> stringResource(R.string.reminder_hours, m / 60)
    else -> stringResource(R.string.reminder_hours_minutes, m / 60, m % 60)
}

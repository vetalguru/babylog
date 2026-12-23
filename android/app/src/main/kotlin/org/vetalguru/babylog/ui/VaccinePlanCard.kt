package org.vetalguru.babylog.ui

import android.Manifest
import android.content.Context
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import org.vetalguru.babylog.R
import org.vetalguru.babylog.record.VaccinePlan
import org.vetalguru.babylog.reminder.FeedingReminder
import org.vetalguru.babylog.reminder.VaccineReminder
import org.vetalguru.babylog.settings.Settings

/**
 * The vaccination plan by Ukraine's calendar: every dose due now, then the
 * next one with its date; "Given today" records it. Also the switch for the
 * reminder when a dose comes due.
 */
@Composable
fun VaccinePlanCard(
    modifier: Modifier,
    plan: List<VaccinePlan.Item>,
    onRemindChanged: (Context) -> Unit = { VaccineReminder.reschedule(it) },
    onGiven: (VaccinePlan.Dose) -> Unit,
) {
    val context = LocalContext.current
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(LocalConfiguration.current.locales[0])
    val shown = VaccinePlan.shown(plan)
    val settings = remember { Settings(context) }
    var remind by remember { mutableStateOf(settings.vaccineReminder) }
    var denied by remember { mutableStateOf(false) }
    fun set(on: Boolean) {
        settings.vaccineReminder = on
        remind = on
        onRemindChanged(context)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok
        set(ok)
    }
    Card(modifier.testTag("vaccine_plan")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.plan_title), style = MaterialTheme.typography.titleMedium)
            if (shown.isEmpty()) {
                Text(stringResource(R.string.plan_all_done), modifier = Modifier.testTag("plan_all_done"))
            }
            for (item in shown) {
                val due = item.state == VaccinePlan.State.DUE
                Row(
                    Modifier.fillMaxWidth().testTag("plan_${item.dose.id}"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            stringResource(R.string.plan_dose, seriesName(item.dose.series), item.dose.number),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            stringResource(if (due) R.string.plan_due else R.string.plan_next, date.format(item.due)),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (due) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (due) {
                        TextButton(onClick = { onGiven(item.dose) }, modifier = Modifier.testTag("plan_given_${item.dose.id}")) {
                            Text(stringResource(R.string.plan_given))
                        }
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.plan_remind), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Switch(
                    remind,
                    { on ->
                        if (on && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && !FeedingReminder.allowed(context)) {
                            permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            set(on)
                        }
                    },
                    modifier = Modifier.testTag("plan_remind"),
                )
            }
            if (denied) Text(stringResource(R.string.reminder_denied), color = MaterialTheme.colorScheme.error)
            Text(stringResource(R.string.plan_source, VaccinePlan.EDITION), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** A series' name in the app's language. */
@Composable
fun seriesName(s: VaccinePlan.Series): String = stringResource(seriesRes(s))

fun seriesRes(s: VaccinePlan.Series): Int = when (s) {
    VaccinePlan.Series.HEXA -> R.string.series_hexa
    VaccinePlan.Series.BCG -> R.string.series_bcg
    VaccinePlan.Series.MMR -> R.string.series_mmr
    VaccinePlan.Series.HPV -> R.string.series_hpv
    VaccinePlan.Series.TD -> R.string.series_td
    VaccinePlan.Series.DT_IPV -> R.string.series_dt_ipv
}

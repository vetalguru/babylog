package org.vetalguru.babylog.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import org.vetalguru.babylog.R
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.DayBar
import org.vetalguru.babylog.record.DaySummary
import org.vetalguru.babylog.record.TimeAgo
import org.vetalguru.babylog.record.VaccinePlan

/** The colour of a part of the day bar. */
@Composable
fun dayBarColor(kind: DayBar.Kind): Color = actionColor(
    when (kind) {
        DayBar.Kind.SLEEP -> Action.SLEEP
        DayBar.Kind.WALK -> Action.WALK
        DayBar.Kind.FEED -> Action.FEED
        DayBar.Kind.DIAPER -> Action.DIAPER
        DayBar.Kind.HEALTH -> Action.HEALTH
        DayBar.Kind.GROWTH -> Action.GROWTH
    },
)

/** A timer that is running, in its colour, with how long and a Stop button. */
@Composable
fun RunningBanner(modifier: Modifier, event: Event, tick: Long, onStop: () -> Unit) {
    val res = LocalContext.current.resources
    val action = Palette.actionOf(event.type) ?: Action.FEED
    val color = actionColor(action)
    Card(
        modifier.testTag("running_${event.type}"),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = color),
    ) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(typeTitle(event.type)), color = Color.White, style = MaterialTheme.typography.titleMedium)
                Text(
                    stringResource(R.string.now_running, TimeAgo.of(tick - event.startedAt).text(res)),
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
            }
            Button(
                onClick = onStop,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = color),
                modifier = Modifier.testTag("stop_${event.type}"),
            ) { Text(stringResource(R.string.now_stop)) }
        }
    }
}

/** A big coloured tile: what it records, and how long since the last one. */
@Composable
fun ActionTile(modifier: Modifier, action: Action, title: String, since: String, hint: String?, tag: String, onClick: () -> Unit) {
    val color = actionColor(action)
    Card(
        modifier.heightIn(min = 112.dp).testTag(tag).clickable(onClick = onClick),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = TILE_BG)),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Box(Modifier.size(12.dp).background(color, CircleShape))
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(since, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("${tag}_since"))
            if (hint != null) Text(hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private const val TILE_BG = 0.22f

/** Today on a 24-hour strip, coloured by what happened, with a line at now; the totals under it. */
@Composable
fun DayBarCard(modifier: Modifier, parts: List<DayBar.Part>, nowAt: Float?, summary: DaySummary, totals: String) {
    val colors = DayBar.Kind.entries.associateWith { dayBarColor(it) }
    val track = MaterialTheme.colorScheme.surfaceVariant
    val line = MaterialTheme.colorScheme.onSurface
    Card(modifier.testTag("day_bar")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.now_today), style = MaterialTheme.typography.titleMedium)
            Canvas(
                Modifier.fillMaxWidth().height(28.dp).semantics { contentDescription = totals },
            ) {
                val r = CornerRadius(size.height / 3)
                drawRoundRect(track, cornerRadius = r)
                for (p in parts) {
                    drawRect(
                        colors.getValue(p.kind),
                        topLeft = Offset(p.from * size.width, 0f),
                        size = Size((p.to - p.from) * size.width, size.height),
                    )
                }
                nowAt?.let { x -> drawRect(line, Offset(x * size.width - 1f, 0f), Size(2f, size.height)) }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                for (h in listOf("0", "6", "12", "18", "24")) {
                    Text(h, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Text(totals, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("now_totals"))
            if (summary.feedings + summary.diapers == 0 && summary.sleepMs == 0L) {
                Text(stringResource(R.string.now_today_empty), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** The next vaccination of the plan: due ones first, else the next upcoming. */
fun nextVaccine(plan: List<VaccinePlan.Item>): VaccinePlan.Item? =
    plan.firstOrNull { it.state == VaccinePlan.State.DUE } ?: plan.firstOrNull { it.state == VaccinePlan.State.UPCOMING }

/** One line for the next vaccination; a tap goes to the Health tab. */
@Composable
fun NextVaccineCard(modifier: Modifier, item: VaccinePlan.Item, onOpen: () -> Unit) {
    val due = item.state == VaccinePlan.State.DUE
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).format(item.due)
    Card(modifier.testTag("next_vaccine").clickable(onClick = onOpen)) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(12.dp).background(actionColor(Action.HEALTH), CircleShape))
            Column(Modifier.padding(start = 12.dp).weight(1f)) {
                Text(
                    stringResource(R.string.plan_dose, seriesName(item.dose.series), item.dose.number),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    stringResource(if (due) R.string.plan_due else R.string.plan_next, date),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (due) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** A short list of choices, for a tile that records more than one kind of thing. */
@Composable
fun ChoiceDialog(title: String, choices: List<Pair<String, String>>, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for ((tag, label) in choices) {
                    Button(onClick = { onPick(tag) }, modifier = Modifier.fillMaxWidth().testTag("btn_$tag")) { Text(label) }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

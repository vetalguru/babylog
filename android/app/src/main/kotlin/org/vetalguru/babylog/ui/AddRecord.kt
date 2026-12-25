package org.vetalguru.babylog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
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
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import org.vetalguru.babylog.R
import org.vetalguru.babylog.model.Event

/** The kinds of record that can be entered afterwards, with their labels, two to a row. */
val addKinds: List<Pair<String, Int>> = listOf(
    "breast" to R.string.add_breast,
    "bottle" to R.string.now_bottle,
    "solid" to R.string.now_solid,
    "pumping" to R.string.now_pumping,
    "sleep" to R.string.now_sleep,
    "walk" to R.string.now_walk,
    "diaper" to R.string.now_diaper,
    "temperature" to R.string.add_temperature,
    "health" to R.string.now_health,
    "medicine" to R.string.now_medicine,
    "vaccine" to R.string.now_vaccine,
    "growth" to R.string.now_growth,
)

/** How long a timer entered afterwards lasts at first, in minutes. */
@Suppress("MagicNumber")
private val defaultMinutes = mapOf("breast" to 15L, "sleep" to 60L, "walk" to 30L)

/**
 * The record a kind starts from when entered afterwards, at [at]: a
 * timer gets a usual length that ends by [now]. Null for the kinds that
 * have a dialog of their own (pumping, temperature, medicine, vaccine, growth).
 */
fun draftOf(kind: String, childId: String, at: Long, now: Long): Event? {
    val (type, payload) = when (kind) {
        "breast" -> "feeding" to """{"kind":"breast","side":"left"}"""
        "bottle" -> "feeding" to """{"kind":"bottle_breastmilk","amount_ml":0}"""
        "solid" -> "feeding" to """{"kind":"solid"}"""
        "sleep" -> "sleep" to "{}"
        "walk" -> "walk" to "{}"
        "diaper" -> "diaper" to """{"wet":true,"dirty":false}"""
        "health" -> "health" to """{"kind":"other"}"""
        else -> return null
    }
    val length = defaultMinutes[kind]?.times(60_000L)
    val start = if (length == null) at else minOf(at, now - length)
    return Event(
        id = DRAFT_ID,
        childId = childId,
        type = type,
        startedAt = start,
        endedAt = length?.let { start + it } ?: start,
        payload = Json.parseToJsonElement(payload),
        deviceId = "",
        updatedAt = 0,
    )
}

/** A vaccination from the plan, not saved yet: its name and dose, at [at] until the date is moved. */
fun vaccineDraft(childId: String, name: String, dose: Int, at: Long): Event = Event(
    id = DRAFT_ID,
    childId = childId,
    type = "vaccine",
    startedAt = at,
    endedAt = at,
    payload = buildJsonObject {
        put("name", JsonPrimitive(name))
        put("dose", JsonPrimitive(dose))
    },
    deviceId = "",
    updatedAt = 0,
)

/** The id of a record not saved yet. */
const val DRAFT_ID = "draft"

/**
 * "Add a record" for a past time: when it was (Android's date and time
 * pickers, starting at [at]), then what it was. The pick opens that kind's
 * usual form at that time.
 */
@Composable
fun AddRecordDialog(at: Long, zone: ZoneId, now: Long, onDismiss: () -> Unit, onPick: (kind: String, at: Long) -> Unit) {
    var time by remember { mutableLongStateOf(at) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.add_record)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                DateTimeField(R.string.add_when, time, zone, "add_when", now) { time = minOf(it, now) }
                Text(stringResource(R.string.add_what), style = MaterialTheme.typography.labelLarge)
                for (row in addKinds.chunked(2)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((kind, label) in row) {
                            FilledTonalButton(onClick = { onPick(kind, time) }, modifier = Modifier.weight(1f).testTag("add_$kind")) {
                                Text(stringResource(label), maxLines = 1)
                            }
                        }
                        if (row.size == 1) Column(Modifier.weight(1f)) {}
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

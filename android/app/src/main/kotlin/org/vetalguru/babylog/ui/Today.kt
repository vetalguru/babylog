package org.vetalguru.babylog.ui

import android.content.res.Resources
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.vetalguru.babylog.R
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.DaySummary
import org.vetalguru.babylog.record.StoolColor
import org.vetalguru.babylog.record.Temperature
import org.vetalguru.babylog.record.When

private const val MIN = 60_000L

private fun JsonElement.obj(): JsonObject = this as? JsonObject ?: JsonObject(emptyMap())
private fun JsonObject.str(k: String) = this[k]?.jsonPrimitive?.contentOrNull

/** The name in a vaccine's or medicine's details. */
fun nameOf(e: Event): String? = e.payload.obj().str("name")

/** The food of the latest solid feeding, to offer it again; null when it named none. */
fun lastFood(feedings: List<Event>): String? = feedings
    .filter { !it.deleted && it.payload.obj().str("kind") == "solid" }
    .maxByOrNull { it.startedAt }
    ?.payload
    ?.obj()
    ?.str("food")
private fun JsonObject.bool(k: String) = this[k]?.jsonPrimitive?.booleanOrNull == true

/** "25 min", "2 h 05 min", as on the web dashboard. */
fun durationText(res: Resources, ms: Long): String {
    val m = maxOf(0L, ms) / MIN
    return if (m < 60) {
        res.getString(R.string.dur_minutes, m.toInt())
    } else {
        res.getString(R.string.dur_hours, (m / 60).toInt(), (m % 60).toInt())
    }
}

/** One line about a record: "Breast, left", "Bottle, formula, 120 ml", "Wet and dirty". */
fun describe(res: Resources, e: Event): String {
    val p = e.payload.obj()
    return when (e.type) {
        "feeding" -> when (p.str("kind")) {
            "breast" -> res.getString(
                when (p.str("side")) {
                    "right" -> R.string.desc_breast_right
                    "both" -> R.string.desc_breast_both
                    else -> R.string.desc_breast_left
                },
            )

            "bottle_breastmilk" -> res.getString(R.string.desc_bottle_breastmilk, p["amount_ml"]?.jsonPrimitive?.intOrNull ?: 0)

            "formula" -> res.getString(R.string.desc_formula, p["amount_ml"]?.jsonPrimitive?.intOrNull ?: 0)

            else -> listOfNotNull(res.getString(R.string.desc_solid), p.str("food")).joinToString(", ")
        }

        "pumping" -> pumpingText(res, p)

        "diaper" -> listOfNotNull(
            res.getString(
                when {
                    p.bool("wet") && p.bool("dirty") -> R.string.desc_wet_dirty
                    p.bool("wet") -> R.string.desc_wet
                    else -> R.string.desc_dirty
                },
            ),
            p.str("color")?.let { c -> stoolColors[c]?.let { res.getString(it) } },
        ).joinToString(", ")

        "health" -> healthText(res, p)

        "growth" -> buildList {
            p["weight_g"]?.jsonPrimitive?.intOrNull?.let { add(res.getString(R.string.desc_growth_weight, it)) }
            p["length_mm"]?.jsonPrimitive?.intOrNull?.let { add(res.getString(R.string.desc_growth_length, GrowthText.mmToCm(it))) }
            p["head_mm"]?.jsonPrimitive?.intOrNull?.let { add(res.getString(R.string.desc_growth_head, GrowthText.mmToCm(it))) }
        }.joinToString(", ")

        "medicine" -> listOfNotNull(p.str("name"), p.str("amount"), p.str("note")).joinToString(", ")

        "vaccine" -> buildList {
            add(p.str("name") ?: "")
            p["dose"]?.jsonPrimitive?.intOrNull?.let { add(res.getString(R.string.desc_vaccine_dose, it)) }
            p.str("note")?.let { add(it) }
        }.joinToString(", ")

        else -> res.getString(typeTitle(e.type))
    }
}

/** A health record: a measurement as the number and what it means, a symptom with its temperature and note. */
private fun healthText(res: Resources, p: JsonObject): String {
    val locale = res.configuration.locales[0]
    val celsius = p["temperature_c"]?.jsonPrimitive?.doubleOrNull
    if (p.str("kind") == Temperature.KIND && celsius != null) {
        val what = Temperature.text(celsius, locale) + ", " + res.getString(levelRes(Temperature.level(celsius)))
        return listOfNotNull(what, p.str("note")).joinToString(", ")
    }
    return buildList {
        add(res.getString(healthKinds.firstOrNull { it.first == p.str("kind") }?.second ?: R.string.health_other))
        celsius?.let { add(Temperature.text(it, locale)) }
        p.str("note")?.let { add(it) }
    }.joinToString(", ")
}

private fun pumpingText(res: Resources, p: JsonObject): String = listOfNotNull(
    res.getString(R.string.desc_pumping, p["amount_ml"]?.jsonPrimitive?.intOrNull ?: 0),
    when (p.str("side")) {
        "left" -> res.getString(R.string.side_left)
        "right" -> res.getString(R.string.side_right)
        "both" -> res.getString(R.string.side_both)
        else -> null
    },
).joinToString(", ")

val stoolColors = mapOf(
    "yellow" to R.string.stool_yellow,
    "green" to R.string.stool_green,
    "brown" to R.string.stool_brown,
    "orange" to R.string.stool_orange,
    "black" to R.string.stool_black,
    "red" to R.string.stool_red,
    "white" to R.string.stool_white,
    "gray" to R.string.stool_gray,
)

val healthKinds = listOf(
    "rash" to R.string.health_rash,
    "fever" to R.string.health_fever,
    "vomiting" to R.string.health_vomiting,
    "cough" to R.string.health_cough,
    "other" to R.string.health_other,
)

/** A record's title: a temperature measurement is "Temperature", not a health note. */
fun titleOf(e: Event): Int = if (Temperature.isMeasurement(e)) R.string.now_temperature else typeTitle(e.type)

fun typeTitle(type: String): Int = when (type) {
    "feeding" -> R.string.now_feeding
    "sleep" -> R.string.now_sleep
    "diaper" -> R.string.now_diaper
    "health" -> R.string.desc_health
    "growth" -> R.string.now_growth
    "vaccine" -> R.string.now_vaccine
    "medicine" -> R.string.now_medicine
    "pumping" -> R.string.now_pumping
    else -> R.string.now_walk
}

private fun hhmm(ms: Long, zone: ZoneId): String = DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochMilli(ms).atZone(zone))

/** Today's totals and records, newest first; a tap opens the record. */
@Composable
fun TodayCard(
    modifier: Modifier,
    events: List<Event>,
    summary: DaySummary,
    zone: ZoneId,
    onShare: (() -> Unit)? = null,
    title: String? = null,
    onOpen: (Event) -> Unit,
) {
    val res = LocalContext.current.resources
    Card(modifier.testTag("today")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    title ?: stringResource(R.string.today_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                if (onShare != null && events.isNotEmpty()) {
                    TextButton(onClick = onShare, modifier = Modifier.testTag("today_share")) { Text(stringResource(R.string.today_share)) }
                }
            }
            Text(
                stringResource(R.string.today_totals, summary.feedings, durationText(res, summary.sleepMs), summary.diapers),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("today_totals"),
            )
            if (events.isEmpty()) {
                Text(stringResource(R.string.today_empty), style = MaterialTheme.typography.bodyMedium)
            }
            for ((i, e) in events.withIndex()) {
                if (i > 0) HorizontalDivider()
                val time = when (e.endedAt) {
                    null -> "${hhmm(e.startedAt, zone)}–…"
                    e.startedAt -> hhmm(e.startedAt, zone)
                    else -> "${hhmm(e.startedAt, zone)}–${hhmm(e.endedAt, zone)}"
                }
                val tail = when (val end = e.endedAt) {
                    null -> stringResource(R.string.desc_running)
                    e.startedAt -> ""
                    else -> durationText(res, end - e.startedAt)
                }
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(e) }.padding(vertical = 10.dp).testTag("today_${e.id}"),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        Modifier.size(10.dp).background(
                            Palette.actionOf(e.type)?.let { actionColor(it) } ?: MaterialTheme.colorScheme.outline,
                            CircleShape,
                        ),
                    )
                    Text(time, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.width(96.dp))
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(titleOf(e)), style = MaterialTheme.typography.bodyLarge)
                        if (e.type != "sleep" && e.type != "walk") {
                            Text(describe(res, e), style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    if (tail.isNotEmpty()) Text(tail, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** Record types with a start and an end (a timer); the rest are moments. */
private val timerTypes = setOf("sleep", "walk")

private fun isTimer(e: Event) = e.type in timerTypes || (e.type == "feeding" && e.payload.obj().str("kind") == "breast")

/** A stopped timer can be started again for this long after it ended. */
private const val RESUME_MS = 12 * 3_600_000L

/** The "it was N minutes ago" buttons of a new record. */
@Suppress("MagicNumber")
private val agoMinutes = listOf(0, 5, 10, 20, 30, 60)

/**
 * Changes a record's dates, times and details, or deletes it (two taps);
 * with [isNew], fills in a record entered by hand afterwards. Dates and
 * times come from Android's pickers. An end before the start or a time in
 * the future can't be saved; an overlap with a record of the same kind in
 * [others] is only a warning. The caller saves through Recorder, so the
 * server's rules apply.
 */
@Composable
fun EditEventDialog(
    event: Event,
    zone: ZoneId,
    onDismiss: () -> Unit,
    onSave: (startedAt: Long, endedAt: Long?, payload: JsonElement) -> Unit,
    onDelete: () -> Unit,
    photos: @Composable () -> Unit = {},
    now: () -> Long = { System.currentTimeMillis() },
    isNew: Boolean = false,
    others: List<Event> = emptyList(),
) {
    val p = event.payload.obj()
    val moment = event.type in setOf("diaper", "health", "growth", "vaccine", "medicine", "pumping")
    val form = rememberMomentForm(event.type, p)
    var start by remember { mutableLongStateOf(event.startedAt) }
    var end by remember { mutableStateOf(event.endedAt) }
    var side by remember { mutableStateOf(p.str("side") ?: "left") }
    var bottleKind by remember { mutableStateOf(p.str("kind") ?: "bottle_breastmilk") }
    var ml by remember { mutableStateOf(p["amount_ml"]?.jsonPrimitive?.intOrNull?.toString() ?: "") }
    var wet by remember { mutableStateOf(p.bool("wet")) }
    var dirty by remember { mutableStateOf(p.bool("dirty")) }
    var color by remember { mutableStateOf(p.str("color")) }
    var healthKind by remember { mutableStateOf(p.str("kind") ?: "other") }
    var temp by remember {
        mutableStateOf(p["temperature_c"]?.jsonPrimitive?.doubleOrNull?.let { String.format(Locale.ROOT, "%.1f", it) } ?: "")
    }
    var note by remember { mutableStateOf(p.str("note") ?: "") }
    var food by remember { mutableStateOf(p.str("food") ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }
    val feedingKind = p.str("kind")
    val timeNow = now()

    fun payload(): JsonElement = when (event.type) {
        "feeding" -> buildJsonObject {
            when (feedingKind) {
                "breast" -> {
                    put("kind", JsonPrimitive("breast"))
                    put("side", JsonPrimitive(side))
                }

                "bottle_breastmilk", "formula" -> {
                    put("kind", JsonPrimitive(bottleKind))
                    put("amount_ml", JsonPrimitive(ml.toIntOrNull() ?: 0))
                }

                else -> {
                    put("kind", JsonPrimitive(feedingKind ?: "solid"))
                    food.trim().takeIf { it.isNotEmpty() }?.let { put("food", JsonPrimitive(it)) }
                }
            }
        }

        "diaper" -> buildJsonObject {
            put("wet", JsonPrimitive(wet))
            put("dirty", JsonPrimitive(dirty))
            color?.takeIf { dirty }?.let { put("color", JsonPrimitive(it)) }
        }

        "health" -> buildJsonObject {
            put("kind", JsonPrimitive(healthKind))
            temp.toDoubleOrNull()?.let { put("temperature_c", JsonPrimitive(it)) }
            note.trim().takeIf { it.isNotEmpty() }?.let { put("note", JsonPrimitive(it)) }
        }

        in MomentForm.TYPES -> form.payload()

        else -> event.payload
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (isNew) R.string.add_title else R.string.edit_title, stringResource(titleOf(event)))) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (isNew) {
                    // "I forgot to tap it, it was 20 minutes ago": one tap moves the record back, keeping its length.
                    Text(stringResource(R.string.add_ago), style = MaterialTheme.typography.labelLarge)
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (m in agoMinutes) {
                            AssistChip(onClick = {
                                val length = (end ?: start) - start
                                start = timeNow - m * MIN - if (moment) 0 else length
                                end = end?.let { start + length }
                            }, label = {
                                Text(
                                    if (m ==
                                        0
                                    ) {
                                        stringResource(R.string.add_now)
                                    } else {
                                        stringResource(R.string.add_min_ago, m)
                                    },
                                )
                            }, modifier = Modifier.testTag("add_ago_$m"))
                        }
                    }
                }
                if (moment) {
                    DateTimeField(R.string.edit_at, start, zone, "edit_start", timeNow) {
                        start = it
                        end = it
                    }
                } else {
                    DateTimeField(R.string.edit_start, start, zone, "edit_start", timeNow) { start = it }
                    end?.let { e -> DateTimeField(R.string.edit_end, e, zone, "edit_end", timeNow) { end = it } }
                }
                when (When.problem(start, end, timeNow)) {
                    When.Problem.END_BEFORE_START -> Text(
                        stringResource(R.string.edit_end_before_start),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("edit_problem"),
                    )

                    When.Problem.IN_FUTURE -> Text(
                        stringResource(R.string.edit_in_future),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("edit_problem"),
                    )

                    null -> When.overlaps(event.type, event.id, start, end, others, timeNow).firstOrNull()?.let { o ->
                        Text(
                            stringResource(R.string.edit_overlap, stringResource(titleOf(o)), hhmm(o.startedAt, zone)),
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.testTag("edit_overlap"),
                        )
                    }
                }
                when {
                    event.type == "feeding" && feedingKind == "breast" -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((s, label) in listOf(
                            "left" to R.string.side_left,
                            "right" to R.string.side_right,
                            "both" to R.string.side_both,
                        )) {
                            FilterChip(side == s, {
                                side = s
                            }, label = { Text(stringResource(label)) }, modifier = Modifier.testTag("edit_side_$s"))
                        }
                    }

                    event.type == "feeding" && (feedingKind == "bottle_breastmilk" || feedingKind == "formula") -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                bottleKind == "bottle_breastmilk",
                                { bottleKind = "bottle_breastmilk" },
                                label = { Text(stringResource(R.string.bottle_breast_milk)) },
                            )
                            FilterChip(
                                bottleKind == "formula",
                                { bottleKind = "formula" },
                                label = { Text(stringResource(R.string.bottle_formula)) },
                            )
                        }
                        OutlinedTextField(
                            ml,
                            { v -> ml = v.filter { it.isDigit() }.take(3) },
                            singleLine = true,
                            label = { Text(stringResource(R.string.bottle_ml)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.testTag("edit_ml"),
                        )
                    }

                    event.type == "diaper" -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(wet, {
                                wet = !wet
                            }, label = { Text(stringResource(R.string.now_wet)) }, modifier = Modifier.testTag("edit_wet"))
                            FilterChip(dirty, {
                                dirty = !dirty
                            }, label = { Text(stringResource(R.string.now_dirty)) }, modifier = Modifier.testTag("edit_dirty"))
                        }
                        if (dirty) StoolColorPicker(color) { color = it }
                    }

                    event.type == "feeding" && feedingKind == "solid" -> OutlinedTextField(
                        food,
                        { food = it.take(200) },
                        singleLine = true,
                        label = { Text(stringResource(R.string.solid_food)) },
                        modifier = Modifier.testTag("edit_food"),
                    )

                    event.type == "health" && healthKind == Temperature.KIND -> {
                        TemperatureStepper(Temperature.parse(temp) ?: Temperature.USUAL) {
                            temp = String.format(Locale.ROOT, "%.1f", it)
                        }
                        OutlinedTextField(note, { note = it.take(2000) }, label = { Text(stringResource(R.string.health_note)) })
                    }

                    event.type == "health" -> {
                        for (row in healthKinds.chunked(3)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                for ((k, label) in row) {
                                    FilterChip(healthKind == k, {
                                        healthKind = k
                                    }, label = { Text(stringResource(label)) })
                                }
                            }
                        }
                        OutlinedTextField(
                            temp,
                            { v -> temp = v.replace(',', '.').filter { it.isDigit() || it == '.' }.take(4) },
                            singleLine = true,
                            label = { Text(stringResource(R.string.health_temperature)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        )
                        OutlinedTextField(note, { note = it.take(2000) }, label = { Text(stringResource(R.string.health_note)) })
                    }
                }
                if (event.type in MomentForm.TYPES) MomentFields(form)
                if (!isNew && !moment && end == null) {
                    // Forgot to stop it: give it an end, then move that end back.
                    TextButton(onClick = { end = timeNow }, modifier = Modifier.testTag("edit_set_end")) {
                        Text(stringResource(R.string.edit_set_end))
                    }
                }
                photos()
                val ended = end
                if (!isNew && isTimer(event) && ended != null && timeNow - ended in 0..RESUME_MS) {
                    // Stopped by mistake: the same record runs on, from its start.
                    TextButton(onClick = { onSave(start, null, payload()) }, modifier = Modifier.testTag("edit_resume")) {
                        Text(stringResource(R.string.edit_resume))
                    }
                }
                if (!isNew) {
                    TextButton(
                        onClick = { if (confirmDelete) onDelete() else confirmDelete = true },
                        modifier = Modifier.testTag("edit_delete"),
                    ) {
                        Text(
                            stringResource(if (confirmDelete) R.string.edit_delete_confirm else R.string.edit_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(start, end, payload()) },
                enabled = When.problem(start, end, timeNow) == null && form.ready,
                modifier = Modifier.testTag("edit_save"),
            ) {
                Text(stringResource(R.string.now_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

/** Stool colour chips, four to a row; a second tap clears the colour. */
@Composable
private fun StoolColorPicker(color: String?, onPick: (String?) -> Unit) {
    Text(stringResource(R.string.stool_color), style = MaterialTheme.typography.labelLarge)
    for (row in StoolColor.ALL.chunked(STOOL_CHIPS_PER_ROW)) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for (c in row) {
                FilterChip(
                    color == c,
                    { onPick(if (color == c) null else c) },
                    label = { Text(stringResource(stoolColors.getValue(c))) },
                    modifier = Modifier.testTag("edit_color_$c"),
                )
            }
        }
    }
    if (StoolColor.showDoctor(color)) {
        Text(
            stringResource(if (color == "black") R.string.stool_black_hint else R.string.stool_show_doctor),
            color = MaterialTheme.colorScheme.error,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.testTag("edit_color_hint"),
        )
    }
}

private const val STOOL_CHIPS_PER_ROW = 4

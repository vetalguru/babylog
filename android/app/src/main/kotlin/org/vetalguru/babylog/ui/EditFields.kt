package org.vetalguru.babylog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.vetalguru.babylog.R
import org.vetalguru.babylog.model.Rules

/**
 * The fields of a pumping, a medicine, a vaccination or a growth measurement
 * in the edit dialog, so a typo is fixed in place rather than deleted and
 * entered again. [payload] is what they make; [ready] says it can be saved.
 */
class MomentForm(val type: String, private val p: JsonObject) {
    private fun str(k: String) = p[k]?.jsonPrimitive?.contentOrNull
    private fun int(k: String) = p[k]?.jsonPrimitive?.intOrNull

    var ml by mutableStateOf(int("amount_ml")?.toString() ?: "")
    var side by mutableStateOf(str("side"))
    var name by mutableStateOf(str("name") ?: "")
    var amount by mutableStateOf(str("amount") ?: "")
    var note by mutableStateOf(str("note") ?: "")
    var dose by mutableStateOf(int("dose"))
    var weight by mutableStateOf(int("weight_g")?.toString() ?: "")
    var length by mutableStateOf(int("length_mm")?.let(GrowthText::mmToCm) ?: "")
    var head by mutableStateOf(int("head_mm")?.let(GrowthText::mmToCm) ?: "")

    val ready: Boolean get() = when (type) {
        "pumping" -> ml.toIntOrNull() in 1..Rules.MAX_ML
        "medicine", "vaccine" -> name.isNotBlank()
        "growth" -> listOf(GrowthText.grams(weight), GrowthText.cmToMm(length), GrowthText.cmToMm(head)).any { it != null }
        else -> true
    }

    fun payload(): JsonElement = buildJsonObject {
        fun text(k: String, v: String) = v.trim().takeIf { it.isNotEmpty() }?.let { put(k, JsonPrimitive(it)) }
        when (type) {
            "pumping" -> {
                put("amount_ml", JsonPrimitive(ml.toIntOrNull() ?: 0))
                side?.let { put("side", JsonPrimitive(it)) }
            }

            "medicine" -> {
                text("name", name)
                text("amount", amount)
                text("note", note)
            }

            "vaccine" -> {
                text("name", name)
                dose?.let { put("dose", JsonPrimitive(it)) }
                text("note", note)
            }

            "growth" -> {
                GrowthText.grams(weight)?.let { put("weight_g", JsonPrimitive(it)) }
                GrowthText.cmToMm(length)?.let { put("length_mm", JsonPrimitive(it)) }
                GrowthText.cmToMm(head)?.let { put("head_mm", JsonPrimitive(it)) }
            }
        }
    }

    companion object {
        val TYPES = setOf("pumping", "medicine", "vaccine", "growth")
    }
}

@Composable
fun rememberMomentForm(type: String, p: JsonObject): MomentForm = remember { MomentForm(type, p) }

/** The editable fields of [form]'s kind, tagged edit_<field>. */
@Composable
fun MomentFields(form: MomentForm) {
    val number = KeyboardOptions(keyboardType = KeyboardType.Number)
    val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        when (form.type) {
            "pumping" -> {
                Field(form.ml, { form.ml = it.filter(Char::isDigit).take(3) }, R.string.bottle_ml, "edit_ml", number)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((s, label) in listOf("left" to R.string.side_left, "right" to R.string.side_right, "both" to R.string.side_both)) {
                        FilterChip(form.side == s, {
                            form.side = if (form.side ==
                                s
                            ) {
                                null
                            } else {
                                s
                            }
                        }, label = { Text(stringResource(label)) }, modifier = Modifier.testTag("edit_side_$s"))
                    }
                }
            }

            "medicine" -> {
                Field(form.name, { form.name = it.take(Rules.MAX_TEXT) }, R.string.medicine_name, "edit_name")
                Field(form.amount, { form.amount = it.take(Rules.MAX_AMOUNT) }, R.string.medicine_amount, "edit_amount")
                Field(form.note, { form.note = it.take(Rules.MAX_NOTE) }, R.string.health_note, "edit_note", single = false)
            }

            "vaccine" -> {
                Field(form.name, { form.name = it.take(Rules.MAX_TEXT) }, R.string.vaccine_name, "edit_name")
                Text(stringResource(R.string.vaccine_dose))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (d in 1..DOSES) {
                        FilterChip(form.dose == d, {
                            form.dose = if (form.dose ==
                                d
                            ) {
                                null
                            } else {
                                d
                            }
                        }, label = { Text("$d") }, modifier = Modifier.testTag("edit_dose_$d"))
                    }
                }
                Field(form.note, { form.note = it.take(Rules.MAX_NOTE) }, R.string.health_note, "edit_note", single = false)
            }

            "growth" -> {
                Field(form.weight, { form.weight = it.filter(Char::isDigit).take(5) }, R.string.growth_weight, "edit_weight", number)
                Field(form.length, { form.length = it.replace(',', '.').take(5) }, R.string.growth_length, "edit_length", decimal)
                Field(form.head, { form.head = it.replace(',', '.').take(5) }, R.string.growth_head, "edit_head", decimal)
            }
        }
    }
}

@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: Int,
    tag: String,
    keyboard: KeyboardOptions = KeyboardOptions.Default,
    single: Boolean = true,
) {
    OutlinedTextField(value, onChange, singleLine = single, label = {
        Text(stringResource(label))
    }, keyboardOptions = keyboard, modifier = Modifier.testTag(tag))
}

private const val DOSES = 5

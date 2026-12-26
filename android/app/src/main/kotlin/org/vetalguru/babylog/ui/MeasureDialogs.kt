package org.vetalguru.babylog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import org.vetalguru.babylog.R
import org.vetalguru.babylog.model.Rules
import org.vetalguru.babylog.record.Recorder
import org.vetalguru.babylog.scale.ScaleWeighing

// The dialogs for a vaccination, a growth measurement and a formula feeding on the main screen.

/** The amounts a night feed of formula usually takes, one tap each; any other goes in the field. */
@Suppress("MagicNumber") // the amounts themselves are the point
internal val FORMULA_ML = listOf(15, 20, 30, 50, 100, 200)

/** Millilitres: a chip for each usual amount, and a field for any other. */
@Composable
internal fun MlPicker(ml: String, onChange: (String) -> Unit, tag: String) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in FORMULA_ML.chunked(ML_PER_ROW)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (n in row) {
                    FilterChip(
                        ml == "$n",
                        { onChange("$n") },
                        label = { Text(stringResource(R.string.ml_chip, n)) },
                        modifier = Modifier.testTag("${tag}_$n"),
                    )
                }
            }
        }
        OutlinedTextField(
            ml,
            { v -> onChange(v.filter { it.isDigit() }.take(3)) },
            singleLine = true,
            label = { Text(stringResource(R.string.bottle_ml)) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            modifier = Modifier.testTag(tag),
        )
    }
}

private const val ML_PER_ROW = 3

/** A bottle of formula: how many millilitres, picked or typed. */
@Composable
internal fun FormulaDialog(onDismiss: () -> Unit, initialMl: Int? = null, onSave: (Int) -> Unit) {
    var ml by remember { mutableStateOf(initialMl?.toString() ?: "") }
    val amount = ml.toIntOrNull()?.takeIf { it in 1..Rules.MAX_ML }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.now_formula)) },
        text = { MlPicker(ml, { ml = it }, "formula_ml") },
        confirmButton = {
            TextButton(
                onClick = { amount?.let(onSave) },
                enabled = amount != null,
                modifier = Modifier.testTag("formula_save"),
            ) {
                Text(stringResource(R.string.now_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

@Composable
internal fun VaccineDialog(onDismiss: () -> Unit, onSave: (String, Int?, String?) -> Unit) {
    var name by remember { mutableStateOf("") }
    var dose by remember { mutableStateOf<Int?>(null) }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.now_vaccine)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name,
                    { name = it.take(Rules.MAX_TEXT) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.vaccine_name)) },
                    modifier = Modifier.testTag("vaccine_name"),
                )
                Text(stringResource(R.string.vaccine_dose))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (d in 1..VACCINE_DOSE_CHIPS) {
                        FilterChip(
                            dose == d,
                            { dose = if (dose == d) null else d },
                            label = { Text("$d") },
                            modifier = Modifier.testTag("vaccine_dose_$d"),
                        )
                    }
                }
                OutlinedTextField(
                    note,
                    { note = it.take(Rules.MAX_NOTE) },
                    label = { Text(stringResource(R.string.health_note)) },
                    modifier = Modifier.testTag("vaccine_note"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, dose, note) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("vaccine_save"),
            ) {
                Text(stringResource(R.string.now_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

@Composable
internal fun MedicineDialog(lastName: String?, onDismiss: () -> Unit, onSave: (String, String?, String?) -> Unit) {
    var name by remember { mutableStateOf(lastName ?: "") }
    var amount by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.now_medicine)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name,
                    { name = it.take(Rules.MAX_TEXT) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.medicine_name)) },
                    modifier = Modifier.testTag("medicine_name"),
                )
                OutlinedTextField(
                    amount,
                    { amount = it.take(Rules.MAX_AMOUNT) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.medicine_amount)) },
                    modifier = Modifier.testTag("medicine_amount"),
                )
                OutlinedTextField(
                    note,
                    { note = it.take(Rules.MAX_NOTE) },
                    label = { Text(stringResource(R.string.health_note)) },
                    modifier = Modifier.testTag("medicine_note"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(name, amount, note) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("medicine_save"),
            ) {
                Text(stringResource(R.string.now_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

@Composable
internal fun SolidDialog(lastFood: String?, onDismiss: () -> Unit, onSave: (String?) -> Unit) {
    var food by remember { mutableStateOf(lastFood ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.now_solid)) },
        text = {
            OutlinedTextField(
                food,
                { food = it.take(Rules.MAX_TEXT) },
                singleLine = true,
                label = { Text(stringResource(R.string.solid_food)) },
                modifier = Modifier.testTag("solid_food"),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(food) }, modifier = Modifier.testTag("solid_save")) {
                Text(stringResource(R.string.now_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

@Composable
internal fun PumpingDialog(onDismiss: () -> Unit, onSave: (Int, Recorder.Side?) -> Unit) {
    var ml by remember { mutableStateOf("") }
    var side by remember { mutableStateOf<Recorder.Side?>(null) }
    val amount = ml.toIntOrNull()?.takeIf { it in 1..Rules.MAX_ML }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.now_pumping)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    ml,
                    { ml = it.filter(Char::isDigit).take(3) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text(stringResource(R.string.bottle_ml)) },
                    modifier = Modifier.testTag("pumping_ml"),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        Recorder.Side.LEFT to R.string.side_left,
                        Recorder.Side.RIGHT to R.string.side_right,
                        Recorder.Side.BOTH to R.string.side_both,
                    ).forEach { (s, label) ->
                        FilterChip(
                            selected = side == s,
                            onClick = { side = if (side == s) null else s },
                            label = { Text(stringResource(label)) },
                            modifier = Modifier.testTag("pumping_${s.wire}"),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { amount?.let { onSave(it, side) } },
                enabled = amount != null,
                modifier = Modifier.testTag("pumping_save"),
            ) {
                Text(stringResource(R.string.now_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

/** Dose chips in the vaccine dialog; childhood series rarely go past five. */
private const val VACCINE_DOSE_CHIPS = 5

@Composable
internal fun GrowthDialog(
    onDismiss: () -> Unit,
    scale: @Composable (onDismiss: () -> Unit, onWeight: (Int) -> Unit) -> Unit = { d, w -> ScaleWeighing(d, w) },
    onSave: (Int?, Int?, Int?) -> Unit,
) {
    var weight by remember { mutableStateOf("") }
    var weighing by remember { mutableStateOf(false) }
    if (weighing) {
        scale({ weighing = false }) { grams ->
            weight = grams.toString()
            weighing = false
        }
    }
    var length by remember { mutableStateOf("") }
    var head by remember { mutableStateOf("") }
    val decimal = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    val cm = { v: String -> v.replace(',', '.').filter { it.isDigit() || it == '.' }.take(5) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.now_growth)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    weight,
                    { v -> weight = v.filter { it.isDigit() }.take(5) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.growth_weight)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.testTag("growth_weight"),
                )
                TextButton(onClick = { weighing = true }, modifier = Modifier.testTag("growth_from_scale")) {
                    Text(stringResource(R.string.growth_from_scale))
                }
                OutlinedTextField(
                    length,
                    { length = cm(it) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.growth_length)) },
                    keyboardOptions = decimal,
                    modifier = Modifier.testTag("growth_length"),
                )
                OutlinedTextField(
                    head,
                    { head = cm(it) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.growth_head)) },
                    keyboardOptions = decimal,
                    modifier = Modifier.testTag("growth_head"),
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(GrowthText.grams(weight), GrowthText.cmToMm(length), GrowthText.cmToMm(head)) },
                // At least one measurement, or there is nothing to save.
                enabled = listOf(GrowthText.grams(weight), GrowthText.cmToMm(length), GrowthText.cmToMm(head)).any { it != null },
                modifier = Modifier.testTag("growth_save"),
            ) {
                Text(stringResource(R.string.now_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

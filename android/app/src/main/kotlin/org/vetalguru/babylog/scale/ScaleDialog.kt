package org.vetalguru.babylog.scale

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import org.vetalguru.babylog.R

/**
 * Weighing the baby on the scale: asks for the scan permission if needed,
 * then [ScaleDialog] with the scale's readings.
 */
@Composable
fun ScaleWeighing(onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    val context = LocalContext.current
    var problem by remember { mutableStateOf(ScaleScanner.problem(context)) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        problem = ScaleScanner.problem(context)
    }
    LaunchedEffect(Unit) {
        if (problem == ScaleScanner.Problem.NOT_ALLOWED) permission.launch(ScaleScanner.PERMISSIONS)
    }
    val p = problem
    if (p == null) {
        ScaleDialog(remember { ScaleScanner.readings(context) }, onDismiss, onSave)
    } else {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(R.string.scale_title)) },
            text = {
                Text(
                    stringResource(
                        when (p) {
                            ScaleScanner.Problem.NO_BLUETOOTH -> R.string.scale_no_bluetooth
                            ScaleScanner.Problem.OFF -> R.string.scale_bluetooth_off
                            ScaleScanner.Problem.NOT_ALLOWED -> R.string.scale_not_allowed
                        },
                    ),
                    modifier = Modifier.testTag("scale_problem"),
                )
            },
            confirmButton = {
                TextButton(onClick = { problem = ScaleScanner.problem(context) }) { Text(stringResource(R.string.scale_retry)) }
            },
            dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
        )
    }
}

/** The two steps, the live weight and the result; [readings] is the scale (or a fake in tests). */
@Composable
fun ScaleDialog(readings: Flow<MiScale.Reading>, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    val weight = remember { BabyWeight() }
    var tick by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(readings) {
        readings.catch { failed = true }.collect {
            weight.accept(it)
            tick++
        }
    }
    val view = remember(tick) { weight.view() }
    val baby = view.babyG
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.scale_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    stringResource(
                        when (view.step) {
                            BabyWeight.Step.ADULT -> R.string.scale_step_adult
                            BabyWeight.Step.WITH_BABY -> R.string.scale_step_with_baby
                            BabyWeight.Step.DONE -> if (baby != null) R.string.scale_step_done else R.string.scale_implausible
                        },
                    ),
                    modifier = Modifier.testTag("scale_step"),
                )
                view.live?.let {
                    Text(kg(it), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.testTag("scale_live"))
                }
                view.adultG?.let { Text(stringResource(R.string.scale_adult, kg(it)), modifier = Modifier.testTag("scale_adult")) }
                view.togetherG?.let { Text(stringResource(R.string.scale_together, kg(it)), modifier = Modifier.testTag("scale_together")) }
                baby?.let {
                    Text(
                        stringResource(R.string.scale_baby, it),
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier.testTag("scale_baby"),
                    )
                }
                if (failed) Text(stringResource(R.string.scale_failed), color = MaterialTheme.colorScheme.error)
                Text(stringResource(R.string.scale_hint), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(onClick = { baby?.let(onSave) }, enabled = baby != null, modifier = Modifier.testTag("scale_save")) {
                Text(stringResource(R.string.now_save))
            }
        },
        dismissButton = {
            if (view.step != BabyWeight.Step.ADULT) {
                TextButton(onClick = {
                    weight.reset()
                    tick++
                }, modifier = Modifier.testTag("scale_again")) { Text(stringResource(R.string.scale_again)) }
            } else {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) }
            }
        },
    )
}

/** "72.35 kg", from grams. */
@Composable
private fun kg(g: Int): String = stringResource(R.string.scale_kg, String.format(Locale.ROOT, "%.2f", g / GRAMS_PER_KG))

private const val GRAMS_PER_KG = 1000.0

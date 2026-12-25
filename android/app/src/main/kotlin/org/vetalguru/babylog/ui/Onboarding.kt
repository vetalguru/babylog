package org.vetalguru.babylog.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import org.vetalguru.babylog.R
import org.vetalguru.babylog.model.Child

/** Three dots: which of the three steps this is. */
@Composable
private fun Steps(step: Int) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("onboarding_step_$step")) {
        for (i in 0 until ONBOARDING_STEPS) {
            Box(
                Modifier.size(if (i == step) 24.dp else 8.dp, 8.dp)
                    .background(
                        if (i == step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        RoundedCornerShape(4.dp),
                    ),
            )
        }
    }
}

const val ONBOARDING_STEPS = 3

/** Step 1: what the app is for, shown as the four tiles in their colours. */
@Composable
fun OnboardingWelcome(modifier: Modifier, onNext: () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Steps(0)
        Text(
            stringResource(R.string.onboarding_welcome_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        Text(stringResource(R.string.onboarding_welcome_text), style = MaterialTheme.typography.bodyLarge)
        for ((action, label) in listOf(
            Action.FEED to R.string.now_feeding,
            Action.SLEEP to R.string.now_sleep,
            Action.DIAPER to R.string.now_diaper,
            Action.WALK to R.string.now_walk,
        )) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(14.dp).background(actionColor(action), CircleShape))
                Text(stringResource(label), style = MaterialTheme.typography.titleMedium)
            }
        }
        Button(onClick = onNext, modifier = Modifier.fillMaxWidth().height(52.dp).testTag("onboarding_next")) {
            Text(stringResource(R.string.onboarding_next))
        }
    }
}

/** Step 2: the child, the one thing the app needs. */
@Composable
fun OnboardingChild(modifier: Modifier, onSave: (String, String?, String?) -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Steps(1)
        ChildForm(Modifier.fillMaxWidth(), null, R.string.now_add_child_title, onSave)
    }
}

/** Step 3: three things worth knowing, then the app. */
@Composable
fun OnboardingTips(modifier: Modifier, localOnly: Boolean = false, onStart: () -> Unit) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Steps(2)
        Text(
            stringResource(R.string.onboarding_tips_title),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
        )
        for ((action, text) in listOf(
            Action.FEED to R.string.onboarding_tip_tiles,
            Action.SLEEP to if (localOnly) R.string.onboarding_tip_local else R.string.onboarding_tip_second_phone,
            Action.HEALTH to R.string.onboarding_tip_night,
        )) {
            Card(colors = CardDefaults.cardColors(containerColor = actionColor(action).copy(alpha = 0.16f))) {
                Text(stringResource(text), modifier = Modifier.padding(16.dp), style = MaterialTheme.typography.bodyLarge)
            }
        }
        Button(onClick = onStart, modifier = Modifier.fillMaxWidth().height(52.dp).testTag("onboarding_start")) {
            Text(stringResource(R.string.onboarding_start))
        }
    }
}

/** A child's name, birth date (YYYY-MM-DD) and sex; [existing] fills it in for a change. */
@Composable
fun ChildForm(
    modifier: Modifier,
    existing: Child?,
    title: Int,
    onSave: (String, String?, String?) -> Unit,
    onCancel: (() -> Unit)? = null,
) {
    var name by remember { mutableStateOf(existing?.name.orEmpty()) }
    var date by remember { mutableStateOf(existing?.birthDate.orEmpty()) }
    var sex by remember { mutableStateOf(existing?.sex) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            name,
            { name = it },
            label = { Text(stringResource(R.string.now_child_name)) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("child_name"),
        )
        val context = LocalContext.current
        OutlinedTextField(
            date,
            { date = it },
            label = { Text(stringResource(R.string.now_birth_date)) },
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            trailingIcon = {
                // The calendar: no typing YYYY-MM-DD for a tired parent.
                TextButton(onClick = {
                    val today = LocalDate.now()
                    val at = runCatching { LocalDate.parse(date) }.getOrNull() ?: today
                    DatePickerDialog(context, { _, y, m, d ->
                        date = LocalDate.of(y, m + 1, d).toString()
                    }, at.year, at.monthValue - 1, at.dayOfMonth)
                        .apply { datePicker.maxDate = System.currentTimeMillis() }
                        .show()
                }, modifier = Modifier.testTag("child_birth_pick")) { Text(stringResource(R.string.child_birth_pick)) }
            },
            modifier = Modifier.fillMaxWidth().testTag("child_birth_date"),
        )
        Text(stringResource(R.string.child_sex), style = MaterialTheme.typography.labelLarge)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for ((value, label) in listOf("female" to R.string.child_sex_female, "male" to R.string.child_sex_male)) {
                FilterChip(
                    sex == value,
                    { sex = if (sex == value) null else value },
                    label = { Text(stringResource(label)) },
                    modifier = Modifier.testTag("child_sex_$value"),
                )
            }
        }
        Text(
            stringResource(R.string.child_sex_why),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onSave(name, date.trim().ifEmpty { null }, sex) },
                enabled = name.isNotBlank(),
                modifier = Modifier.testTag("child_save"),
            ) { Text(stringResource(R.string.now_save)) }
            if (onCancel !=
                null
            ) {
                TextButton(onClick = onCancel, modifier = Modifier.testTag("child_cancel")) {
                    Text(stringResource(R.string.dialog_cancel))
                }
            }
        }
    }
}

/** A hint where there is nothing to show yet: what will appear here and how to get it. */
@Composable
fun EmptyHint(modifier: Modifier, text: Int, tag: String, action: Action = Action.SLEEP) {
    Card(modifier.testTag(tag), colors = CardDefaults.cardColors(containerColor = actionColor(action).copy(alpha = 0.10f))) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.size(10.dp).background(actionColor(action), CircleShape))
            Text(stringResource(text), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

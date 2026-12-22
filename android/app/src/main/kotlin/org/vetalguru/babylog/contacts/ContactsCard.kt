package org.vetalguru.babylog.contacts

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.vetalguru.babylog.R
import org.vetalguru.babylog.model.Contact

val contactRoles = listOf(
    "pediatrician" to R.string.role_pediatrician,
    "doctor" to R.string.role_doctor,
    "nurse" to R.string.role_nurse,
    "other" to R.string.role_other,
)

fun roleTitle(role: String): Int = contactRoles.firstOrNull { it.first == role }?.second ?: R.string.role_other

private fun open(context: Context, uri: String, action: String) {
    try {
        context.startActivity(Intent(action, Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: ActivityNotFoundException) {
        // No app for it on this phone: nothing to open.
    }
}

/**
 * The household's contacts with one-tap call, SMS and Telegram. Calls open
 * the dialer with the number filled in, so the app needs no call permission.
 */
@Composable
fun ContactsCard(modifier: Modifier, contacts: List<Contact>, onAdd: () -> Unit, onEdit: (Contact) -> Unit) {
    val context = LocalContext.current
    Card(modifier.testTag("contacts")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(R.string.contacts_title), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onAdd, modifier = Modifier.testTag("contact_add")) { Text(stringResource(R.string.contacts_add)) }
            }
            if (contacts.isEmpty()) Text(stringResource(R.string.contacts_empty), style = MaterialTheme.typography.bodyMedium)
            for ((i, c) in contacts.withIndex()) {
                if (i > 0) HorizontalDivider()
                Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("contact_${c.id}")) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(c.name, style = MaterialTheme.typography.bodyLarge)
                            Text(
                                listOfNotNull(stringResource(roleTitle(c.role)), c.phone, c.telegram?.let { "@$it" }).joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            c.note?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                        }
                        TextButton(onClick = { onEdit(c) }, modifier = Modifier.testTag("contact_edit_${c.id}")) {
                            Text(stringResource(R.string.contact_edit))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        c.phone?.let { phone ->
                            FilledTonalButton(
                                onClick = { open(context, ContactLinks.dial(phone), Intent.ACTION_DIAL) },
                                modifier = Modifier.testTag("contact_call_${c.id}"),
                            ) { Text(stringResource(R.string.contact_call)) }
                            FilledTonalButton(
                                onClick = { open(context, ContactLinks.sms(phone), Intent.ACTION_SENDTO) },
                                modifier = Modifier.testTag("contact_sms_${c.id}"),
                            ) { Text(stringResource(R.string.contact_sms)) }
                        }
                        c.telegram?.let { tg ->
                            FilledTonalButton(
                                onClick = { open(context, ContactLinks.telegram(tg), Intent.ACTION_VIEW) },
                                modifier = Modifier.testTag("contact_tg_${c.id}"),
                            ) { Text(stringResource(R.string.contact_telegram_open)) }
                        }
                    }
                }
            }
        }
    }
}

/** Adds a contact (existing = null) or changes one; delete takes two taps. */
@Composable
fun ContactDialog(
    existing: Contact?,
    onDismiss: () -> Unit,
    onSave: (name: String, role: String, phone: String, telegram: String, note: String) -> Unit,
    onDelete: () -> Unit,
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var role by remember { mutableStateOf(existing?.role ?: "pediatrician") }
    var phone by remember { mutableStateOf(existing?.phone ?: "") }
    var telegram by remember { mutableStateOf(existing?.telegram ?: "") }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var confirmDelete by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.contact_new_title else R.string.contact_edit_title)) },
        text = {
            // Scrolls: on a small or landscape screen the fields and Delete do not fit.
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    name,
                    { name = it.take(64) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.contact_name)) },
                    modifier = Modifier.testTag("contact_name"),
                )
                for (row in contactRoles.chunked(2)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        for ((r, label) in row) {
                            FilterChip(role == r, {
                                role = r
                            }, label = { Text(stringResource(label)) }, modifier = Modifier.testTag("contact_role_$r"))
                        }
                    }
                }
                OutlinedTextField(
                    phone,
                    {
                        phone = it.take(32)
                    },
                    singleLine = true,
                    label = { Text(stringResource(R.string.contact_phone)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    modifier = Modifier.testTag("contact_phone"),
                )
                OutlinedTextField(
                    telegram,
                    { telegram = it.take(64) },
                    singleLine = true,
                    label = { Text(stringResource(R.string.contact_telegram)) },
                    modifier = Modifier.testTag("contact_telegram"),
                )
                OutlinedTextField(
                    note,
                    { note = it.take(500) },
                    label = { Text(stringResource(R.string.contact_note)) },
                    modifier = Modifier.testTag("contact_note"),
                )
                if (existing != null) {
                    TextButton(onClick = {
                        if (confirmDelete) onDelete() else confirmDelete = true
                    }, modifier = Modifier.testTag("contact_delete")) {
                        Text(
                            stringResource(if (confirmDelete) R.string.edit_delete_confirm else R.string.edit_delete),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(name, role, phone, telegram, note) }, modifier = Modifier.testTag("contact_save")) {
                Text(stringResource(R.string.now_save))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.dialog_cancel)) } },
    )
}

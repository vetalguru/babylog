package org.vetalguru.babylog.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.time.ZoneId
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vetalguru.babylog.R
import org.vetalguru.babylog.data.BackupStore
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.babylog.record.Backup

/** Writes a copy of everything to a file the person picks; the count of records written. */
suspend fun saveBackup(context: Context, uri: Uri, store: LocalStore, now: Long): Int {
    val file = Backup.export(store.backups(), now)
    val text = Backup.encode(file)
    withContext(Dispatchers.IO) {
        context.contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: throw IOException("can't write")
    }
    return file.children.size + file.events.size + file.contacts.size
}

/** Reads a copy from a file and merges it into the phone's records. */
suspend fun loadBackup(context: Context, uri: Uri, store: LocalStore): BackupStore.Restored {
    val bytes = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: throw IOException("can't read")
    }
    // A copy saved by hand carries no photo files: a photo goes in only if its file is already here.
    return Backup.restore(store.backups(), Backup.decodeBytes(bytes), PhotoFiles.of(context)::has)
}

/**
 * A copy of the data in a file: to keep a second copy without a server, and
 * to carry the records over when the app has to be installed again.
 */
@Composable
fun BackupCard(modifier: Modifier, store: LocalStore, now: () -> Long, zone: ZoneId, localOnly: Boolean, onRestored: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var result by remember { mutableStateOf<String?>(null) }
    val saved = stringResource(R.string.backup_saved)
    val restored = stringResource(R.string.backup_restored)
    val failed = stringResource(R.string.backup_failed)
    val notCopy = stringResource(R.string.backup_not_a_copy)
    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(Backup.MIME)) { uri ->
        if (uri != null) {
            scope.launch {
                result = runCatching { saveBackup(context, uri, store, now()) }
                    .fold({ saved.format(it) }, { failed })
            }
        }
    }
    val load = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                result = try {
                    val r = loadBackup(context, uri, store)
                    onRestored()
                    restored.format(r.added, r.updated, r.kept)
                } catch (_: Backup.NotABackup) {
                    notCopy
                } catch (_: IOException) {
                    failed
                }
            }
        }
    }
    Card(modifier.testTag("backup")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.backup_title), style = MaterialTheme.typography.titleMedium)
            Text(
                stringResource(if (localOnly) R.string.backup_hint_local else R.string.backup_hint),
                style = MaterialTheme.typography.bodySmall,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { save.launch(Backup.fileName(now(), zone)) }, modifier = Modifier.testTag("backup_save")) {
                    Text(stringResource(R.string.backup_save))
                }
                OutlinedButton(onClick = {
                    load.launch(arrayOf(Backup.MIME, "application/gzip", "application/x-gzip", "application/octet-stream", "text/plain"))
                }, modifier = Modifier.testTag("backup_load")) {
                    Text(stringResource(R.string.backup_load))
                }
            }
            result?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("backup_result")) }
        }
    }
}

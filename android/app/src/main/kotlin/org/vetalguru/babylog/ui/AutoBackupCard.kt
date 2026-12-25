package org.vetalguru.babylog.ui

import android.content.Context
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vetalguru.babylog.R
import org.vetalguru.babylog.backup.AutoBackup
import org.vetalguru.babylog.backup.AutoBackupWorker
import org.vetalguru.babylog.backup.BackupPrefs
import org.vetalguru.babylog.backup.folderLabel
import org.vetalguru.babylog.data.BackupStore

/** A date and time as the phone shows them. */
fun shortTime(at: Long, zone: ZoneId): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).format(Instant.ofEpochMilli(at).atZone(zone))

/**
 * Opens the system's folder picker; the picked folder becomes the place
 * for the automatic copies, with a lasting permission to read and write it.
 */
@Composable
fun rememberFolderPicker(onPicked: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            runCatching { context.contentResolver.takePersistableUriPermission(uri, flags) }
            BackupPrefs(context).folder = uri.toString()
            onPicked()
        }
    }
    return { launcher.launch(null) }
}

/** The newest copy in the picked folder, or null when there is none or the folder can't be read. */
suspend fun findNewest(context: Context): AutoBackup.Found? = withContext(Dispatchers.IO) {
    runCatching { AutoBackupWorker.of(context)?.newest() }.getOrNull()
}

/** Loads [found] with its photos, then writes a fresh copy. */
suspend fun loadFound(context: Context, found: AutoBackup.Found): BackupStore.Restored {
    val backup = AutoBackupWorker.of(context) ?: throw IOException("no folder")
    val r = withContext(Dispatchers.IO) { backup.restore(found) }
    BackupPrefs(context).dropSeen()
    AutoBackupWorker.soon(context)
    return r
}

/** Offers to load a copy found in the folder: when it was made and what is in it. */
@Composable
fun FoundCopyDialog(found: AutoBackup.Found, zone: ZoneId, onLoad: () -> Unit, onSkip: () -> Unit) {
    val f = found.file
    AlertDialog(
        onDismissRequest = onSkip,
        title = { Text(stringResource(R.string.found_title)) },
        text = {
            Text(
                stringResource(
                    R.string.found_text,
                    shortTime(f.exportedAt, zone),
                    f.children.count { !it.deleted },
                    f.events.count { !it.deleted },
                    f.photos.count { !it.deleted },
                ),
            )
        },
        confirmButton = {
            Button(onClick = onLoad, modifier = Modifier.testTag("found_load")) { Text(stringResource(R.string.found_load)) }
        },
        dismissButton = {
            TextButton(onClick = onSkip, modifier = Modifier.testTag("found_skip")) { Text(stringResource(R.string.found_skip)) }
        },
    )
}

/**
 * The automatic copy in More → Data: the folder, when the last copy was
 * made or why it failed, and buttons to save now or load the newest copy.
 */
@Composable
fun AutoBackupCard(modifier: Modifier, zone: ZoneId, onRestored: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { BackupPrefs(context) }
    val scope = rememberCoroutineScope()
    // Bumped after each change here, to read the prefs again.
    var version by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<AutoBackup.Found?>(null) }
    val restored = stringResource(R.string.backup_restored)
    val noneFound = stringResource(R.string.auto_none_found)
    val failed = stringResource(R.string.backup_failed)
    fun saveNow() = scope.launch {
        AutoBackupWorker.runNow(context)
        AutoBackupWorker.soon(context)
        version++
    }
    val pick = rememberFolderPicker {
        message = null
        saveNow()
    }
    Card(modifier.testTag("auto_backup")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.auto_title), style = MaterialTheme.typography.titleMedium)
            Text(stringResource(R.string.auto_hint), style = MaterialTheme.typography.bodySmall)
            val folder = version.let { prefs.folder }
            if (folder != null) {
                Text(stringResource(R.string.auto_folder, folderLabel(folder)), style = MaterialTheme.typography.bodyMedium)
                val problem = prefs.problem
                when {
                    problem != null -> Text(
                        stringResource(R.string.auto_failed, problem),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("auto_problem"),
                    )

                    prefs.lastOk > 0 -> Text(
                        stringResource(R.string.auto_last, shortTime(prefs.lastOk, zone)),
                        modifier = Modifier.testTag("auto_last"),
                    )

                    else -> Text(stringResource(R.string.auto_never))
                }
                prefs.drop?.let { (before, now) ->
                    Text(
                        stringResource(R.string.auto_drop, before, now),
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("auto_drop"),
                    )
                    TextButton(onClick = {
                        prefs.dropSeen()
                        version++
                    }, modifier = Modifier.testTag("auto_drop_ok")) { Text(stringResource(R.string.auto_drop_ok)) }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (folder == null) {
                    Button(onClick = pick, modifier = Modifier.testTag("auto_pick")) { Text(stringResource(R.string.auto_pick)) }
                } else {
                    Button(onClick = {
                        saveNow()
                    }, modifier = Modifier.testTag("auto_save")) { Text(stringResource(R.string.auto_save_now)) }
                    OutlinedButton(onClick = {
                        scope.launch {
                            found = findNewest(context)
                            if (found == null) message = noneFound
                        }
                    }, modifier = Modifier.testTag("auto_restore")) { Text(stringResource(R.string.auto_restore)) }
                    TextButton(onClick = pick, modifier = Modifier.testTag("auto_change")) { Text(stringResource(R.string.auto_change)) }
                }
            }
            message?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("auto_message")) }
        }
    }
    found?.let { f ->
        FoundCopyDialog(f, zone, onLoad = {
            found = null
            scope.launch {
                message = runCatching { loadFound(context, f) }.fold({
                    onRestored()
                    restored.format(it.added, it.updated, it.kept)
                }, { failed })
                version++
            }
        }, onSkip = { found = null })
    }
}

/** A line on the Now tab when the copies are not being saved; a tap opens More. */
@Composable
fun BackupWarning(modifier: Modifier, text: String, onOpen: () -> Unit) {
    Card(modifier.testTag("backup_warning").clickable(onClick = onOpen)) {
        Text(text, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
    }
}

/**
 * The step after "Start without a server": choose the folder for the copies,
 * and load the newest copy if the folder has one (a new install, after an
 * update). "Later" goes on without one; More → Data offers it again.
 */
@Composable
fun BackupSetupScreen(zone: ZoneId = ZoneId.systemDefault(), onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var found by remember { mutableStateOf<AutoBackup.Found?>(null) }
    fun finish() {
        BackupPrefs(context).asked = true
        AutoBackupWorker.soon(context)
        onDone()
    }
    val pick = rememberFolderPicker {
        scope.launch {
            found = findNewest(context)
            if (found == null) finish()
        }
    }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().padding(24.dp).testTag("backup_setup"),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
    ) {
        Text(stringResource(R.string.setup_title), style = MaterialTheme.typography.headlineSmall)
        Text(stringResource(R.string.setup_text), style = MaterialTheme.typography.bodyLarge)
        Button(onClick = pick, modifier = Modifier.fillMaxWidth().testTag("setup_pick")) { Text(stringResource(R.string.auto_pick)) }
        TextButton(onClick = {
            finish()
        }, modifier = Modifier.fillMaxWidth().testTag("setup_later")) { Text(stringResource(R.string.setup_later)) }
    }
    found?.let { f ->
        FoundCopyDialog(f, zone, onLoad = {
            found = null
            scope.launch {
                runCatching { loadFound(context, f) }
                finish()
            }
        }, onSkip = {
            found = null
            finish()
        })
    }
}

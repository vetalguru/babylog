package org.vetalguru.babylog.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.time.ZoneId
import kotlinx.coroutines.launch
import org.vetalguru.babylog.R
import org.vetalguru.babylog.sync.FolderLink
import org.vetalguru.babylog.sync.FolderPrefs
import org.vetalguru.babylog.sync.FolderProblem

/** The text shown for each problem with the folder. */
fun FolderProblem.message(): Int = when (this) {
    FolderProblem.BAD_ADDRESS -> R.string.folder_problem_address
    FolderProblem.UNREACHABLE -> R.string.folder_problem_unreachable
    FolderProblem.DENIED -> R.string.folder_problem_denied
    FolderProblem.FULL -> R.string.folder_problem_full
    FolderProblem.TAKEN -> R.string.folder_problem_taken
    FolderProblem.WRONG_CODE -> R.string.folder_problem_code
    FolderProblem.EMPTY -> R.string.folder_problem_empty
    FolderProblem.NEWER -> R.string.folder_problem_newer
    FolderProblem.OTHER -> R.string.folder_problem_other
    FolderProblem.CLOCK -> R.string.folder_problem_clock
}

/**
 * The folder on a NAS in More: how the phones exchange records without a
 * server. Not connected, it asks for the address; connected, it shows how
 * the last sync went and the code for the other phone. [onChanged] comes
 * after a connection, a sync or a disconnection.
 */
@Composable
fun FolderCard(modifier: Modifier, link: FolderLink, zone: ZoneId, onChanged: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { FolderPrefs(context) }
    // Bumped after each change here, to read the prefs again.
    var version by remember { mutableIntStateOf(0) }
    val address = version.let { prefs.address }
    Card(modifier.testTag("folder")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.folder_title), style = MaterialTheme.typography.titleMedium)
            val done = {
                version++
                onChanged()
            }
            if (address == null) {
                Text(stringResource(R.string.folder_text), style = MaterialTheme.typography.bodyMedium)
                FolderForm(link, done)
            } else {
                Connected(link, prefs, address.text, version, zone, done)
            }
        }
    }
}

/** The address, a sign-in, and the code where the folder has records already. */
@Composable
private fun FolderForm(link: FolderLink, onConnected: () -> Unit) {
    var address by remember { mutableStateOf("") }
    var user by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<FolderProblem?>(null) }
    val scope = rememberCoroutineScope()
    val field = Modifier.fillMaxWidth()
    OutlinedTextField(
        address,
        { address = it },
        singleLine = true,
        label = { Text(stringResource(R.string.folder_address)) },
        supportingText = { Text(stringResource(R.string.folder_address_hint)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
        modifier = field.testTag("folder_address"),
    )
    OutlinedTextField(
        user,
        { user = it },
        singleLine = true,
        label = { Text(stringResource(R.string.folder_user)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii),
        modifier = field.testTag("folder_user"),
    )
    OutlinedTextField(
        password,
        { password = it },
        singleLine = true,
        label = { Text(stringResource(R.string.signin_password)) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
        modifier = field.testTag("folder_password"),
    )
    OutlinedTextField(
        code,
        { code = it },
        label = { Text(stringResource(R.string.folder_code)) },
        supportingText = { Text(stringResource(R.string.folder_code_hint)) },
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, capitalization = KeyboardCapitalization.Characters),
        modifier = field.testTag("folder_code"),
    )
    problem?.let { Problem(it) }
    Button(
        enabled = !busy && address.isNotBlank(),
        onClick = {
            busy = true
            problem = null
            scope.launch {
                problem = link.connect(address, user, password, code)
                busy = false
                if (problem == null) onConnected()
            }
        },
        modifier = field.testTag("folder_connect"),
    ) { Text(stringResource(if (busy) R.string.folder_connecting else R.string.folder_connect)) }
}

@Composable
private fun Problem(p: FolderProblem) =
    Text(stringResource(p.message()), color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("folder_problem"))

/** The connected folder. */
@Composable
private fun Connected(link: FolderLink, prefs: FolderPrefs, address: String, version: Int, zone: ZoneId, onChanged: () -> Unit) {
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var waiting by remember { mutableIntStateOf(0) }
    LaunchedEffect(version) { waiting = link.unsent() }
    fun act(what: suspend () -> Unit) {
        busy = true
        scope.launch {
            what()
            busy = false
            onChanged()
        }
    }
    Text(address, style = MaterialTheme.typography.bodyMedium)
    prefs.problem?.let { Problem(it) }
    if (prefs.lastOk > 0) {
        Text(stringResource(R.string.folder_last, shortTime(prefs.lastOk, zone)), modifier = Modifier.testTag("folder_last"))
    }
    if (waiting > 0) Text(stringResource(R.string.now_pending, waiting), style = MaterialTheme.typography.bodySmall)
    Code(prefs)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            act {
                try {
                    link.sync()
                } catch (_: IOException) {
                    // Said on the card: the folder can't be reached.
                }
            }
        }, enabled = !busy, modifier = Modifier.testTag("folder_sync")) {
            Text(stringResource(if (busy) R.string.folder_syncing else R.string.folder_sync))
        }
        OutlinedButton(onClick = { act { link.forget() } }, enabled = !busy, modifier = Modifier.testTag("folder_disconnect")) {
            Text(stringResource(R.string.folder_disconnect))
        }
    }
    Text(stringResource(R.string.folder_disconnect_text), style = MaterialTheme.typography.bodySmall)
}

/** The code for the other phone: open right after it was made, later behind a button. */
@Composable
private fun Code(prefs: FolderPrefs) {
    val context = LocalContext.current
    var shown by remember { mutableStateOf(prefs.codeIsNew) }
    var copied by remember { mutableStateOf(false) }
    if (!shown) {
        TextButton(onClick = { shown = true }, modifier = Modifier.testTag("folder_code_show")) {
            Text(stringResource(R.string.folder_code_show))
        }
        return
    }
    val code = prefs.code.orEmpty()
    Text(stringResource(R.string.folder_code_title), style = MaterialTheme.typography.titleSmall)
    // Lines of the same length: it is easier to check against a paper.
    Text(
        code.split('-').chunked(CODE_GROUPS).joinToString("\n") { it.joinToString("-") },
        fontFamily = FontFamily.Monospace,
        style = MaterialTheme.typography.titleMedium,
        modifier = Modifier.testTag("folder_code_value"),
    )
    Text(stringResource(R.string.folder_code_text), style = MaterialTheme.typography.bodySmall)
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = {
            copySecret(context, code)
            copied = true
        }, modifier = Modifier.testTag("folder_code_copy")) {
            Text(stringResource(if (copied) R.string.folder_code_copied else R.string.folder_code_copy))
        }
        TextButton(onClick = {
            prefs.codeIsNew = false
            shown = false
        }, modifier = Modifier.testTag("folder_code_done")) { Text(stringResource(R.string.folder_code_done)) }
    }
}

private const val CODE_GROUPS = 4

/** To the clipboard, marked so that Android 13 and later do not show it on the screen. */
private fun copySecret(context: Context, text: String) {
    val clip = ClipData.newPlainText("babylog", text)
    clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}

/** The first start with a folder: the records of the other phone come in at once. */
@Composable
fun FolderSetupScreen(link: FolderLink, zone: ZoneId = ZoneId.systemDefault(), onCancel: () -> Unit, onDone: () -> Unit) {
    val prefs = FolderPrefs(LocalContext.current)
    var connected by remember { mutableStateOf(prefs.address != null) }
    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp).testTag("folder_setup"),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        FolderCard(Modifier.fillMaxWidth(), link, zone) {
            connected = prefs.address != null
            // A code made just now waits to be put away first.
            if (connected && !prefs.codeIsNew) onDone()
        }
        if (connected) {
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth().testTag("folder_setup_next")) {
                Text(stringResource(R.string.onboarding_next))
            }
        } else {
            TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth().testTag("folder_setup_cancel")) {
                Text(stringResource(R.string.dialog_cancel))
            }
        }
    }
}

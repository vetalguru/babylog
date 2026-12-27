package org.vetalguru.babylog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import org.vetalguru.babylog.R
import org.vetalguru.babylog.net.User
import org.vetalguru.babylog.settings.SignIn

/** The text shown for each sign-in problem. */
fun SignIn.Problem.message(): Int = when (this) {
    SignIn.Problem.URL_EMPTY -> R.string.signin_problem_url_empty
    SignIn.Problem.URL_INVALID -> R.string.signin_problem_url_invalid
    SignIn.Problem.URL_SCHEME -> R.string.signin_problem_url_scheme
    SignIn.Problem.URL_HTTPS_ONLY -> R.string.signin_problem_url_https_only
    SignIn.Problem.UNREACHABLE -> R.string.signin_problem_unreachable
    SignIn.Problem.NOT_BABYLOG -> R.string.signin_problem_not_babylog
    SignIn.Problem.WRONG_LOGIN_OR_PASSWORD -> R.string.signin_problem_wrong_login_or_password
    SignIn.Problem.LOGIN_FORMAT -> R.string.signin_problem_login_format
    SignIn.Problem.TOO_MANY_ATTEMPTS -> R.string.signin_problem_too_many_attempts
    SignIn.Problem.SERVER_ERROR -> R.string.signin_problem_server_error
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SignInScreen(
    signIn: SignIn,
    initialServer: String,
    onLocal: (() -> Unit)? = null,
    onFolder: () -> Unit = {},
    onCancel: (() -> Unit)? = null,
    onSignedIn: (User) -> Unit,
) {
    var server by remember { mutableStateOf(initialServer) }
    var login by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<SignIn.Problem?>(null) }
    val scope = rememberCoroutineScope()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(if (onCancel != null) R.string.signin_connect_title else R.string.signin_title)) },
                actions = {
                    if (onCancel != null) {
                        TextButton(onClick = onCancel, modifier = Modifier.testTag("signin_cancel")) {
                            Text(stringResource(R.string.dialog_cancel))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            val field = Modifier.fillMaxWidth().widthIn(max = 480.dp)
            if (onLocal != null) {
                // The first choice: start on this phone now, or sign in to a server.
                Card(field.testTag("signin_local_card")) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.signin_local_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.signin_local_text), style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = onLocal, modifier = Modifier.fillMaxWidth().testTag("signin_local")) {
                            Text(stringResource(R.string.signin_local_button))
                        }
                    }
                }
                Card(field.testTag("signin_folder_card")) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(stringResource(R.string.signin_folder_title), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(R.string.signin_folder_text), style = MaterialTheme.typography.bodyMedium)
                        OutlinedButton(onClick = onFolder, modifier = Modifier.fillMaxWidth().testTag("signin_folder")) {
                            Text(stringResource(R.string.signin_folder_button))
                        }
                    }
                }
                Text(stringResource(R.string.signin_or_server), style = MaterialTheme.typography.titleMedium)
            } else if (onCancel != null) {
                Text(stringResource(R.string.signin_connect_text), style = MaterialTheme.typography.bodyMedium, modifier = field)
            }
            OutlinedTextField(
                value = server,
                onValueChange = { server = it },
                singleLine = true,
                label = { Text(stringResource(R.string.signin_server)) },
                supportingText = { Text(stringResource(R.string.signin_server_hint)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                modifier = field.testTag("signin_server"),
            )
            OutlinedTextField(
                value = login,
                onValueChange = { login = it },
                singleLine = true,
                label = { Text(stringResource(R.string.signin_login)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next),
                modifier = field.testTag("signin_login"),
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                singleLine = true,
                label = { Text(stringResource(R.string.signin_password)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                modifier = field.testTag("signin_password"),
            )
            problem?.let {
                Text(
                    stringResource(it.message()),
                    color = MaterialTheme.colorScheme.error,
                    modifier = field.testTag("signin_problem"),
                )
            }
            Button(
                enabled = !busy,
                onClick = {
                    busy = true
                    problem = null
                    scope.launch {
                        when (val r = signIn.run(server, login, password)) {
                            is SignIn.Outcome.SignedIn -> onSignedIn(r.user)
                            is SignIn.Outcome.Failed -> problem = r.problem
                        }
                        busy = false
                    }
                },
                modifier = field.testTag("signin_button"),
            ) {
                Text(stringResource(if (busy) R.string.signin_progress else R.string.signin_button))
            }
        }
    }
}

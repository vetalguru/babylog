package org.vetalguru.babylog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import org.vetalguru.babylog.R

/** Sprint 0 placeholder: the app name and its version. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(version: String, signedInAs: String? = null, onSignOut: () -> Unit = {}) {
    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.app_name)) }) },
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(R.string.home_title),
                style = MaterialTheme.typography.titleLarge,
            )
            Text(
                text = stringResource(R.string.app_version, version),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("app_version"),
            )
            if (signedInAs != null) {
                Text(
                    text = stringResource(R.string.home_signed_in_as, signedInAs),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.testTag("signed_in_as"),
                )
                TextButton(onClick = onSignOut, modifier = Modifier.testTag("sign_out")) {
                    Text(stringResource(R.string.sign_out))
                }
            }
        }
    }
}

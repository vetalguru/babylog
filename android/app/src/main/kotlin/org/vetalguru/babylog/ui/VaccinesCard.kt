package org.vetalguru.babylog.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import org.vetalguru.babylog.R
import org.vetalguru.babylog.model.Event

/** Every vaccination given, newest first; a tap opens the record. */
@Composable
fun VaccinesCard(modifier: Modifier, vaccines: List<Event>, zone: ZoneId, onOpen: (Event) -> Unit) {
    val res = LocalContext.current.resources
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(LocalConfiguration.current.locales[0])
    Card(modifier.testTag("vaccines")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.vaccines_title), style = MaterialTheme.typography.titleMedium)
            for (v in vaccines) {
                Row(
                    Modifier.fillMaxWidth().clickable { onOpen(v) }.padding(vertical = 4.dp).testTag("vaccine_${v.id}"),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(date.format(Instant.ofEpochMilli(v.startedAt).atZone(zone)), style = MaterialTheme.typography.bodyMedium)
                    Text(describe(res, v), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                }
            }
        }
    }
}

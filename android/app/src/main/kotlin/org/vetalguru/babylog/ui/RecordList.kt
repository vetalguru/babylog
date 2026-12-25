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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.vetalguru.babylog.R
import org.vetalguru.babylog.model.Event

/**
 * Past records of one kind, newest first, each opening for a fix: the
 * latest few, and all of them on a tap.
 */
@Composable
fun RecordList(modifier: Modifier, title: Int, events: List<Event>, zone: ZoneId, tag: String, onOpen: (Event) -> Unit) {
    if (events.isEmpty()) return
    val res = LocalContext.current.resources
    val time = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", LocalConfiguration.current.locales[0]).withZone(zone)
    var all by remember { mutableStateOf(false) }
    Card(modifier.testTag(tag)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            for (e in if (all) events else events.take(SHOWN)) {
                Row(Modifier.fillMaxWidth().clickable { onOpen(e) }.padding(vertical = 6.dp).testTag("${tag}_${e.id}")) {
                    Column {
                        Text(
                            time.format(Instant.ofEpochMilli(e.startedAt)),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(describe(res, e), style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            if (!all && events.size > SHOWN) {
                TextButton(onClick = {
                    all = true
                }, modifier = Modifier.testTag("${tag}_all")) { Text(stringResource(R.string.history_more, events.size)) }
            }
        }
    }
}

private const val SHOWN = 5

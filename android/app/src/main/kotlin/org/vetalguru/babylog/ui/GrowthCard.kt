package org.vetalguru.babylog.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import org.vetalguru.babylog.R
import org.vetalguru.babylog.record.LatestGrowth
import org.vetalguru.babylog.record.Measured
import org.vetalguru.babylog.record.WhoGrowth

/** The latest weight, length and head size, each with the day it was measured. */
@Composable
fun GrowthCard(modifier: Modifier, growth: LatestGrowth, zone: ZoneId, percentiles: Map<WhoGrowth.Indicator, Double> = emptyMap()) {
    val locale = LocalConfiguration.current.locales[0]
    val date = DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
    val day = { m: Measured -> date.format(Instant.ofEpochMilli(m.at).atZone(zone)) }
    Card(modifier.testTag("growth")) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.now_growth), style = MaterialTheme.typography.titleMedium)
            growth.weightG?.let {
                Line(
                    "growth_weight_value",
                    stringResource(R.string.growth_label_weight),
                    stringResource(R.string.desc_growth_weight, it.value),
                    day(it),
                    percentiles[WhoGrowth.Indicator.WEIGHT],
                )
            }
            growth.lengthMm?.let {
                Line(
                    "growth_length_value",
                    stringResource(R.string.growth_label_length),
                    stringResource(R.string.desc_growth_length, GrowthText.mmToCm(it.value)),
                    day(it),
                    percentiles[WhoGrowth.Indicator.LENGTH],
                )
            }
            growth.headMm?.let {
                Line(
                    "growth_head_value",
                    stringResource(R.string.growth_label_head),
                    stringResource(R.string.desc_growth_length, GrowthText.mmToCm(it.value)),
                    day(it),
                    percentiles[WhoGrowth.Indicator.HEAD],
                )
            }
        }
    }
}

@Composable
private fun Line(tag: String, label: String, value: String, day: String, percentile: Double? = null) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.testTag(tag))
        percentile?.let {
            Text(
                WhoGrowth.label(it),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.testTag("${tag}_percentile"),
            )
        }
        Text(day, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

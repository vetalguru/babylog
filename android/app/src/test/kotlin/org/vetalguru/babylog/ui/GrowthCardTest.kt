package org.vetalguru.babylog.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.record.LatestGrowth
import org.vetalguru.babylog.record.Measured
import org.vetalguru.babylog.record.WhoGrowth

/** The growth card on the main screen (Robolectric, English). */
@RunWith(AndroidJUnit4::class)
class GrowthCardTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun showsEachLatestValue() {
        val t = 1_797_955_200_000L // 2026-12-22 18:00 Kyiv
        compose.setContent {
            GrowthCard(Modifier, LatestGrowth(Measured(t, 3450), Measured(t, 525), null), ZoneId.of("Europe/Kyiv"))
        }
        compose.onNodeWithTag("growth_weight_value").assertTextEquals("3450 g")
        compose.onNodeWithTag("growth_length_value").assertTextEquals("52.5 cm")
        compose.onNodeWithTag("growth_head_value").assertDoesNotExist()
        compose.onNodeWithTag("growth_weight_value_percentile").assertDoesNotExist()
    }

    @Test
    fun showsPercentilesWhenKnown() {
        val t = 1_797_955_200_000L
        compose.setContent {
            GrowthCard(
                Modifier,
                LatestGrowth(Measured(t, 3450), Measured(t, 525), Measured(t, 350)),
                ZoneId.of("Europe/Kyiv"),
                mapOf(WhoGrowth.Indicator.WEIGHT to 42.6, WhoGrowth.Indicator.HEAD to 99.7),
            )
        }
        compose.onNodeWithTag("growth_weight_value_percentile").assertTextEquals("P42")
        compose.onNodeWithTag("growth_head_value_percentile").assertTextEquals(">P99")
        compose.onNodeWithTag("growth_length_value_percentile").assertDoesNotExist()
    }
}

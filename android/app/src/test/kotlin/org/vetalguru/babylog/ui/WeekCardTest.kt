package org.vetalguru.babylog.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.record.Day
import org.vetalguru.babylog.record.DaySummary

/** The last seven days on the main screen (Robolectric, English). */
@RunWith(AndroidJUnit4::class)
class WeekCardTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun showsSevenDaysTodayLast() {
        val kyiv = ZoneId.of("Europe/Kyiv")
        val now = 1_797_976_800_000L + 12 * 3_600_000L // 2026-12-23 12:00 Kyiv, a Wednesday
        val week = Day.week(now, kyiv).mapIndexed { i, d ->
            d to DaySummary(feedings = i, sleepMs = (13 * 60 + 20) * 60_000L, diapers = 6)
        }
        compose.setContent { WeekCard(Modifier, week, kyiv) }
        compose.onNodeWithText("Last 7 days").assertIsDisplayed()
        compose.onNodeWithTag("week_row_6").assertIsDisplayed()
        compose.onNodeWithTag("week_row_7").assertDoesNotExist()
        compose.onNodeWithText("Wed 23").assertIsDisplayed()
        compose.onNodeWithText("Thu 17").assertIsDisplayed()
    }
}

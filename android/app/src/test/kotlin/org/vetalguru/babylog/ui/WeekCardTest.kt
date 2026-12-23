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

    @Test
    fun weeksShowAveragesADay() {
        val kyiv = ZoneId.of("Europe/Kyiv")
        val now = 1_797_976_800_000L + 12 * 3_600_000L // 2026-12-23 12:00 Kyiv
        val weeks = Day.weeks(now, kyiv).mapIndexed { i, d ->
            // 7 days of 14 h sleep and 8 feedings in the last block.
            d to if (i == 7) DaySummary(feedings = 56, sleepMs = 7 * 14 * 3_600_000L) else DaySummary()
        }
        compose.setContent { WeeksCard(Modifier, weeks, kyiv) }
        compose.onNodeWithText("Last 8 weeks").assertIsDisplayed()
        compose.onNodeWithTag("weeks_row_7").assertIsDisplayed()
        compose.onNodeWithTag("weeks_row_8").assertDoesNotExist()
        compose.onNodeWithText("14.0 h").assertIsDisplayed()
        compose.onNodeWithText("8.0").assertIsDisplayed()
        compose.onNodeWithText("17 Dec").assertIsDisplayed()
    }

    @Test
    fun weekAverageIsADayOfTheWeek() {
        val a = WeekAverage.of(DaySummary(feedings = 7, sleepMs = 7 * 12 * 3_600_000L))
        kotlin.test.assertEquals(12.0, a.sleepHours, 1e-9)
        kotlin.test.assertEquals(1.0, a.feedings, 1e-9)
        kotlin.test.assertEquals(0.5f, a.sleepShare)
        kotlin.test.assertEquals(1f, WeekAverage.of(DaySummary(sleepMs = 7 * 30 * 3_600_000L)).sleepShare, "capped")
    }
}

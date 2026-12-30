package org.vetalguru.babylog.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.DialogInterface
import android.os.Looper
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.serialization.json.JsonObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.Rules

/** The window that asks when a timer over a day ended: nothing is saved until a real end is picked. */
@RunWith(AndroidJUnit4::class)
class LongTimerDialogTest {
    @get:Rule val compose = createComposeRule()

    private val kyiv = ZoneId.of("Europe/Kyiv")
    private val hour = 3_600_000L
    private val start = 1_798_488_000_000L // 2026-12-28 22:00 in Kyiv
    private val now = start + 34 * hour // 2026-12-30 08:00
    private val sleep = Event(
        id = "00000000-0000-4000-8000-000000000001",
        childId = "00000000-0000-4000-8000-000000000000",
        type = "sleep",
        startedAt = start,
        payload = JsonObject(emptyMap()),
        deviceId = "s26",
        updatedAt = start,
    )
    private var saved: Long? = null
    private var closed = false

    private fun show() = compose.setContent {
        LongTimerDialog(sleep, kyiv, minOf(now, start + Rules.DAY), onDismiss = { closed = true }) { saved = it }
    }

    private fun pickDate(year: Int, month: Int, day: Int) {
        compose.onNodeWithTag("long_end_date").performClick()
        val d = ShadowDialog.getLatestDialog() as DatePickerDialog
        d.updateDate(year, month - 1, day)
        d.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    private fun pickTime(h: Int, m: Int) {
        compose.onNodeWithTag("long_end_time").performClick()
        val d = ShadowDialog.getLatestDialog() as TimePickerDialog
        d.updateTime(h, m)
        d.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    @Test
    fun itSaysWhenItStartedAndSavesOnlyARealEnd() {
        show()
        compose.onNodeWithText("Sleep has run for over a day").assertExists()
        compose.onNodeWithTag("long_timer_text").assertTextContains("22:00", substring = true)
        // The end starts at the start: nothing to save yet.
        compose.onNodeWithTag("long_end_value").assertTextEquals("End: 22:00")
        compose.onNodeWithTag("long_timer_save").assertIsNotEnabled()
        // 07:30 on the same day is before the start.
        pickTime(7, 30)
        compose.onNodeWithTag("long_timer_save").assertIsNotEnabled()
        // The next morning, across midnight: the date counts.
        pickDate(2026, 12, 29)
        compose.onNodeWithTag("long_end_value").assertTextEquals("End: 07:30")
        compose.onNodeWithTag("long_timer_save").assertIsEnabled().performClick()
        assertEquals(start + 9 * hour + 30 * 60_000, saved)
    }

    @Test
    fun moreThanADayAfterTheStartIsRefusedWithTheReason() {
        show()
        pickDate(2026, 12, 29)
        pickTime(23, 0)
        compose.onNodeWithTag("long_timer_too_late").assertExists()
        compose.onNodeWithTag("long_timer_save").assertIsNotEnabled()
        pickTime(22, 0)
        compose.onNodeWithTag("long_timer_save").assertIsEnabled().performClick()
        assertEquals(start + Rules.DAY, saved)
    }

    @Test
    fun cancelKeepsTheTimerAsItIs() {
        show()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(true, closed)
        assertNull(saved)
    }

    @Test
    @Config(qualifiers = "ru")
    fun inRussian() {
        show()
        compose.onNodeWithText("Сон идёт больше суток").assertExists()
    }
}

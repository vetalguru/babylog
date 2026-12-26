package org.vetalguru.babylog.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.DialogInterface
import android.os.Looper
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowDialog
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.DaySummary

/** The "Today" card and the edit dialog (Robolectric, English). */
@RunWith(AndroidJUnit4::class)
class TodayUiTest {
    @get:Rule val compose = createComposeRule()

    private val kyiv = ZoneId.of("Europe/Kyiv")
    private val min = 60_000L
    private val t18 = 1_797_955_200_000L // 2026-12-22 18:00 Kyiv = 16:00Z

    private fun ev(n: Int, type: String, start: Long, end: Long?, payload: String) = Event(
        id = "00000000-0000-4000-8000-%012d".format(n),
        childId = "c",
        type = type,
        startedAt = start,
        endedAt = end,
        payload = Json.parseToJsonElement(payload),
        deviceId = "d",
        updatedAt = start,
    )

    private val breast = ev(1, "feeding", t18, t18 + 20 * min, """{"kind":"breast","side":"left"}""")
    private val diaper = ev(2, "diaper", t18 + 60 * min, t18 + 60 * min, """{"wet":true,"dirty":false}""")
    private val bottle = ev(3, "feeding", t18 + 90 * min, t18 + 90 * min, """{"kind":"formula","amount_ml":120}""")
    private val sleep = ev(4, "sleep", t18 + 100 * min, null, "{}")

    @Test
    fun todayCardListsRecordsAndTotals() {
        var opened: Event? = null
        compose.setContent {
            TodayCard(
                androidx.compose.ui.Modifier,
                listOf(sleep, bottle, diaper, breast),
                DaySummary(feedings = 2, sleepMs = 95 * min, diapers = 1),
                kyiv,
            ) { opened = it }
        }
        compose.onNodeWithTag("today_totals").assertTextEquals("Feedings: 2 · sleep: 1 h 35 min · diapers: 1")
        compose.onNodeWithText("18:00–18:20").assertExists()
        compose.onNodeWithText("20 min").assertExists()
        compose.onNodeWithText("Breast, left").assertExists()
        compose.onNodeWithText("Bottle, formula, 120 ml").assertExists()
        compose.onNodeWithText("Wet").assertExists()
        compose.onNodeWithText("19:40–…").assertExists()
        compose.onNodeWithText("running").assertExists()
        compose.onNodeWithTag("today_${diaper.id}").performClick()
        assertEquals(diaper, opened)
    }

    @Test
    fun emptyDay() {
        compose.setContent { TodayCard(androidx.compose.ui.Modifier, emptyList(), DaySummary(), kyiv) {} }
        compose.onNodeWithText("Nothing recorded today yet.").assertExists()
        compose.onNodeWithTag("today_totals").assertTextEquals("Feedings: 0 · sleep: 0 min · diapers: 0")
    }

    private data class Saved(val start: Long, val end: Long?, val payload: JsonElement)

    /** Picks a time in Android's time picker, as a person taps it and presses OK. */
    private fun pickTime(tag: String, hour: Int, minute: Int) {
        compose.onNodeWithTag("${tag}_time").performClick()
        val d = ShadowDialog.getLatestDialog() as TimePickerDialog
        d.updateTime(hour, minute)
        d.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    /** Picks a day in Android's date picker (month 1 to 12) and presses OK. */
    private fun pickDate(tag: String, year: Int, month: Int, day: Int) {
        compose.onNodeWithTag("${tag}_date").performClick()
        val d = ShadowDialog.getLatestDialog() as DatePickerDialog
        d.updateDate(year, month - 1, day)
        d.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        compose.waitForIdle()
    }

    @Test
    fun aSleepGoesPastMidnightWithTheDatePicker() {
        val nap = ev(11, "sleep", t18 + 5 * 60 * min, t18 + 5 * 60 * min + 30 * min, "{}")
        var saved: Saved? = null
        compose.setContent { EditEventDialog(nap, kyiv, {}, { s, e, p -> saved = Saved(s, e, p) }, {}) }
        compose.onNodeWithTag("edit_start_value").assertTextEquals("Start: 23:00")
        pickDate("edit_end", 2026, 12, 23)
        pickTime("edit_end", 1, 30)
        compose.onNodeWithTag("edit_end_value").assertTextEquals("End: 01:30")
        compose.onNodeWithTag("edit_problem").assertDoesNotExist()
        compose.onNodeWithTag("edit_save").performClick()
        assertEquals(Saved(t18 + 5 * 60 * min, t18 + 7 * 60 * min + 30 * min, nap.payload), saved)
    }

    @Test
    fun anEndBeforeTheStartOrATimeAheadCantBeSaved() {
        compose.setContent { EditEventDialog(breast, kyiv, {}, { _, _, _ -> }, {}, now = { t18 + 30 * min }) }
        pickTime("edit_end", 17, 50)
        compose.onNodeWithTag("edit_problem").assertTextEquals("The end is before the start.")
        compose.onNodeWithTag("edit_save").assertIsNotEnabled()
        pickTime("edit_end", 18, 45)
        compose.onNodeWithTag("edit_problem").assertTextEquals("The time is in the future.")
        compose.onNodeWithTag("edit_save").assertIsNotEnabled()
        pickTime("edit_end", 18, 25)
        compose.onNodeWithTag("edit_problem").assertDoesNotExist()
        compose.onNodeWithTag("edit_save").assertIsEnabled()
    }

    @Test
    fun aForgottenDiaperGoesBackInOneTapAndAnOverlapIsOnlyAWarning() {
        val earlier = ev(12, "diaper", t18 - 20 * min, t18 - 20 * min, """{"wet":true,"dirty":false}""")
        val d = draftOf("diaper", "c", t18, t18)!!
        var saved: Saved? = null
        compose.setContent {
            EditEventDialog(d, kyiv, {}, { s, e, p -> saved = Saved(s, e, p) }, {}, now = { t18 }, isNew = true, others = listOf(earlier))
        }
        compose.onNodeWithText("New: Diaper").assertExists()
        compose.onNodeWithTag("edit_delete").assertDoesNotExist()
        compose.onNodeWithTag("edit_overlap").assertDoesNotExist()
        compose.onNodeWithTag("add_ago_20").performClick()
        compose.onNodeWithTag("edit_start_value").assertTextEquals("Time: 17:40")
        compose.onNodeWithTag("edit_overlap").assertExists()
        compose.onNodeWithTag("edit_save").assertIsEnabled().performClick()
        assertEquals(Saved(t18 - 20 * min, t18 - 20 * min, d.payload), saved)
    }

    @Test
    fun aTimerStoppedByMistakeContinues() {
        val stopped = ev(13, "sleep", t18, t18 + 60 * min, "{}")
        var saved: Saved? = null
        compose.setContent { EditEventDialog(stopped, kyiv, {}, { s, e, p -> saved = Saved(s, e, p) }, {}, now = { t18 + 90 * min }) }
        compose.onNodeWithTag("edit_resume").performClick()
        assertEquals(Saved(t18, null, stopped.payload), saved)
    }

    @Test
    fun aTimerLeftRunningGetsAnEndInThePast() {
        var saved: Saved? = null
        compose.setContent { EditEventDialog(sleep, kyiv, {}, { s, e, p -> saved = Saved(s, e, p) }, {}, now = { t18 + 200 * min }) }
        compose.onNodeWithTag("edit_end_value").assertDoesNotExist()
        compose.onNodeWithTag("edit_set_end").performClick()
        pickTime("edit_end", 20, 40)
        compose.onNodeWithTag("edit_save").performClick()
        assertEquals(Saved(sleep.startedAt, t18 + 160 * min, sleep.payload), saved)
    }

    @Test
    fun aTimerStoppedLongAgoAndAMomentDontContinue() {
        val stopped = ev(14, "sleep", t18, t18 + 60 * min, "{}")
        compose.setContent { EditEventDialog(stopped, kyiv, {}, { _, _, _ -> }, {}, now = { t18 + 20 * 60 * min }) }
        compose.onNodeWithTag("edit_resume").assertDoesNotExist()
    }

    @Test
    fun editBreastfeedingTimesAndSide() {
        var saved: Saved? = null
        compose.setContent { EditEventDialog(breast, kyiv, {}, { s, e, p -> saved = Saved(s, e, p) }, {}) }
        compose.onNodeWithTag("edit_start_value").assertTextEquals("Start: 18:00")
        pickTime("edit_start", 17, 54)
        pickTime("edit_end", 18, 25)
        compose.onNodeWithTag("edit_start_value").assertTextEquals("Start: 17:54")
        compose.onNodeWithTag("edit_end_value").assertTextEquals("End: 18:25")
        compose.onNodeWithTag("edit_side_both").performClick()
        compose.onNodeWithTag("edit_save").performClick()
        assertEquals(
            Saved(t18 - 6 * min, t18 + 25 * min, Json.parseToJsonElement("""{"kind":"breast","side":"both"}""")),
            saved,
        )
    }

    @Test
    fun editDiaperMovesStartAndEndTogether() {
        var saved: Saved? = null
        compose.setContent { EditEventDialog(diaper, kyiv, {}, { s, e, p -> saved = Saved(s, e, p) }, {}) }
        compose.onNodeWithTag("edit_start_value").assertTextEquals("Time: 19:00")
        pickTime("edit_start", 19, 1)
        compose.onNodeWithTag("edit_dirty").performClick()
        compose.onNodeWithTag("edit_save").performClick()
        assertEquals(
            Saved(t18 + 61 * min, t18 + 61 * min, Json.parseToJsonElement("""{"wet":true,"dirty":true}""")),
            saved,
        )
    }

    @Test
    fun dirtyDiaperTakesAColorAndFlagsWhiteForTheDoctor() {
        var saved: Saved? = null
        compose.setContent { EditEventDialog(diaper, kyiv, {}, { s, e, p -> saved = Saved(s, e, p) }, {}) }
        compose.onNodeWithTag("edit_color_green").assertDoesNotExist()
        compose.onNodeWithTag("edit_dirty").performClick()
        compose.onNodeWithTag("edit_color_green").performClick()
        compose.onNodeWithTag("edit_color_hint").assertDoesNotExist()
        compose.onNodeWithTag("edit_color_white").performClick()
        compose.onNodeWithTag("edit_color_hint").assertTextEquals("Worth showing to the pediatrician.")
        compose.onNodeWithTag("edit_color_black").performClick()
        compose.onNodeWithTag("edit_color_hint")
            .assertTextEquals("Black is expected only in the first days after birth; later, show it to the pediatrician.")
        compose.onNodeWithTag("edit_save").performClick()
        assertEquals(
            Saved(diaper.startedAt, diaper.endedAt, Json.parseToJsonElement("""{"wet":true,"dirty":true,"color":"black"}""")),
            saved,
        )
    }

    @Test
    fun aColorGoesWithTheDirtyMarkAndASecondTapClearsIt() {
        val brown = ev(9, "diaper", t18, t18, """{"wet":false,"dirty":true,"color":"brown"}""")
        var saved: Saved? = null
        compose.setContent { EditEventDialog(brown, kyiv, {}, { s, e, p -> saved = Saved(s, e, p) }, {}) }
        compose.onNodeWithTag("edit_color_brown").performClick()
        compose.onNodeWithTag("edit_save").performClick()
        assertEquals("""{"wet":false,"dirty":true}""", saved?.payload.toString())
        compose.onNodeWithTag("edit_color_yellow").performClick()
        compose.onNodeWithTag("edit_wet").performClick()
        compose.onNodeWithTag("edit_dirty").performClick()
        compose.onNodeWithTag("edit_save").performClick()
        assertEquals("""{"wet":true,"dirty":false}""", saved?.payload.toString())
    }

    @Test
    fun aGrowthRecordIsAMoment() {
        val g = ev(10, "growth", t18, t18, """{"weight_g":3450}""")
        var saved: Saved? = null
        compose.setContent { EditEventDialog(g, kyiv, {}, { s, e, p -> saved = Saved(s, e, p) }, {}) }
        compose.onNodeWithTag("edit_end_value").assertDoesNotExist()
        pickTime("edit_start", 18, 5)
        compose.onNodeWithTag("edit_save").performClick()
        assertEquals(Saved(t18 + 5 * min, t18 + 5 * min, g.payload), saved)
    }

    @Test
    fun editBottleAmount() {
        var saved: Saved? = null
        compose.setContent { EditEventDialog(bottle, kyiv, {}, { s, e, p -> saved = Saved(s, e, p) }, {}) }
        compose.onNodeWithTag("edit_ml").performTextReplacement("90")
        compose.onNodeWithTag("edit_save").performClick()
        assertEquals(
            Saved(bottle.startedAt, bottle.endedAt, Json.parseToJsonElement("""{"kind":"formula","amount_ml":90}""")),
            saved,
        )
    }

    @Test
    fun editBottleAmountByAChip() {
        var saved: Saved? = null
        compose.setContent { EditEventDialog(bottle, kyiv, {}, { s, e, p -> saved = Saved(s, e, p) }, {}) }
        compose.onNodeWithTag("edit_ml_30").performClick()
        compose.onNodeWithTag("edit_save").performClick()
        assertEquals(
            Saved(bottle.startedAt, bottle.endedAt, Json.parseToJsonElement("""{"kind":"formula","amount_ml":30}""")),
            saved,
        )
    }

    @Test
    fun runningTimerHasNoEnd() {
        var saved: Saved? = null
        compose.setContent { EditEventDialog(sleep, kyiv, {}, { s, e, p -> saved = Saved(s, e, p) }, {}) }
        compose.onNodeWithTag("edit_end_value").assertDoesNotExist()
        compose.onNodeWithTag("edit_save").performClick()
        assertEquals(Saved(sleep.startedAt, null, Json.parseToJsonElement("{}")), saved)
    }

    @Test
    fun deleteTakesTwoTaps() {
        var deleted = 0
        compose.setContent { EditEventDialog(diaper, kyiv, {}, { _, _, _ -> }, { deleted++ }) }
        compose.onNodeWithTag("edit_delete").performClick()
        assertEquals(0, deleted)
        compose.onNodeWithText("Delete for good").assertExists()
        compose.onNodeWithTag("edit_delete").performClick()
        assertEquals(1, deleted)
    }
}

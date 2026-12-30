package org.vetalguru.babylog.ui

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.FieldError

/** Every field of a pumping, a medicine, a vaccination and a growth measurement can be fixed; errors read plainly. */
@RunWith(AndroidJUnit4::class)
class EditFieldsTest {
    @get:Rule val compose = createComposeRule()

    private val kyiv = ZoneId.of("Europe/Kyiv")
    private val at = 1_797_955_200_000L

    private fun ev(type: String, payload: String) = Event(
        id = "00000000-0000-4000-8000-000000000001",
        childId = "c",
        type = type,
        startedAt = at,
        endedAt = at,
        payload = Json.parseToJsonElement(payload),
        deviceId = "d",
        updatedAt = at,
    )

    private fun edit(e: Event, change: () -> Unit): JsonElement? {
        var saved: JsonElement? = null
        compose.setContent { EditEventDialog(e, kyiv, {}, { _, _, p -> saved = p }, {}, now = { at + 3_600_000 }) }
        change()
        compose.onNodeWithTag("edit_save").performClick()
        return saved
    }

    @Test
    fun aPumpingsAmountAndSide() {
        val saved = edit(ev("pumping", """{"amount_ml":80,"side":"left"}""")) {
            compose.onNodeWithTag("edit_ml").performTextClearance()
            compose.onNodeWithTag("edit_save").assertIsNotEnabled()
            compose.onNodeWithTag("edit_ml").performTextInput("95")
            compose.onNodeWithTag("edit_side_both").performClick()
        }
        assertEquals(Json.parseToJsonElement("""{"amount_ml":95,"side":"both"}"""), saved)
    }

    @Test
    fun aMedicinesNameDoseAndNote() {
        val saved = edit(ev("medicine", """{"name":"Vitamin D","amount":"1 drop"}""")) {
            compose.onNodeWithTag("edit_name").assertTextContains("Vitamin D")
            compose.onNodeWithTag("edit_amount").performTextClearance()
            compose.onNodeWithTag("edit_amount").performTextInput("2 drops")
            compose.onNodeWithTag("edit_note").performTextInput("with milk")
        }
        assertEquals(Json.parseToJsonElement("""{"name":"Vitamin D","amount":"2 drops","note":"with milk"}"""), saved)
    }

    @Test
    fun aVaccinationFromThePlanTakesItsDoseAndTheDayItWasGiven() {
        val draft = vaccineDraft("c", "BCG", 1, at)
        var saved: Pair<Long, JsonElement>? = null
        compose.setContent { EditEventDialog(draft, kyiv, {}, { s, _, p -> saved = s to p }, {}, now = { at }, isNew = true) }
        compose.onNodeWithTag("edit_name").assertTextContains("BCG")
        // The chip may be past the right edge of its row: press it through its click action, not a touch.
        compose.onNodeWithTag("add_ago_60").performSemanticsAction(SemanticsActions.OnClick)
        compose.onNodeWithTag("edit_note").performTextInput("in the maternity hospital")
        compose.onNodeWithTag("edit_save").performClick()
        assertEquals(at - 3_600_000, saved?.first)
        assertEquals(Json.parseToJsonElement("""{"name":"BCG","dose":1,"note":"in the maternity hospital"}"""), saved?.second)
    }

    @Test
    fun aGrowthMeasurementInGramsAndCentimetres() {
        val saved = edit(ev("growth", """{"weight_g":3450,"length_mm":525}""")) {
            compose.onNodeWithTag("edit_length").assertTextContains("52.5")
            compose.onNodeWithTag("edit_weight").performTextClearance()
            compose.onNodeWithTag("edit_weight").performTextInput("3540")
            compose.onNodeWithTag("edit_head").performTextInput("35,5")
            compose.onNodeWithTag("edit_save").assertIsEnabled()
        }
        assertEquals(Json.parseToJsonElement("""{"weight_g":3540,"length_mm":525,"head_mm":355}"""), saved)
    }

    @Test
    fun aRefusedRecordSaysWhatItTakes() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("the amount is 1 to 500 ml", problemText(res, FieldError("payload.amount_ml", "must be 1 to 500")))
        assertEquals("pick the birth date in the calendar", problemText(res, FieldError("birth_date", "must be a date as YYYY-MM-DD")))
        assertEquals(
            "enter the weight in grams, or the length or head in cm",
            problemText(res, FieldError("payload", "at least one of weight_g, length_mm and head_mm is required")),
        )
        assertEquals("check what you entered and try again", problemText(res, FieldError("device_id", "must be 1 to 64 characters")))
        // A timer over a day says so, not that the end is before the start or in the future.
        assertEquals(
            "a record is at most a day long: set when it ended",
            problemText(res, FieldError("ended_at", "must be at most 24 hours after started_at")),
        )
        assertEquals(
            "check the times: the end can’t be before the start or in the future",
            problemText(res, FieldError("ended_at", "must not be before started_at")),
        )
    }

    @Test
    @Config(qualifiers = "uk")
    fun inUkrainianToo() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("обʼєм від 1 до 500 мл", problemText(res, FieldError("payload.amount_ml", "must be 1 to 500")))
        assertEquals(
            "запис не довший за добу: вкажіть, коли він закінчився",
            problemText(res, FieldError("ended_at", "must be at most 24 hours after started_at")),
        )
    }
}

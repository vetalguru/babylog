package org.vetalguru.babylog.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.model.Event

/** The list of vaccinations on the main screen (Robolectric, English). */
@RunWith(AndroidJUnit4::class)
class VaccinesCardTest {
    @get:Rule val compose = createComposeRule()

    private fun ev(n: Int, at: Long, payload: String) = Event(
        id = "00000000-0000-4000-8000-%012d".format(n),
        childId = "c",
        type = "vaccine",
        startedAt = at,
        endedAt = at,
        payload = Json.parseToJsonElement(payload),
        deviceId = "d",
        updatedAt = at,
    )

    @Test
    fun listsEachVaccinationAndOpensIt() {
        val t = 1_797_955_200_000L // 2026-12-22 18:00 Kyiv
        val bcg = ev(1, t - 50L * 86_400_000, """{"name":"BCG"}""")
        val hexa = ev(2, t, """{"name":"Hexaxim","dose":1,"note":"left thigh"}""")
        var opened: Event? = null
        compose.setContent { VaccinesCard(Modifier, listOf(hexa, bcg), ZoneId.of("Europe/Kyiv")) { opened = it } }
        compose.onNodeWithText("Vaccinations").assertIsDisplayed()
        compose.onNodeWithText("Hexaxim, dose 1, left thigh").assertIsDisplayed()
        compose.onNodeWithText("BCG").assertIsDisplayed()
        compose.onNodeWithTag("vaccine_${bcg.id}").performClick()
        assertEquals(bcg, opened)
    }
}

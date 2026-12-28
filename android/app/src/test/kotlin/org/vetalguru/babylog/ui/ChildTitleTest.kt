package org.vetalguru.babylog.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.vetalguru.babylog.model.Child

/** The title bar: the child's name and age, which turns at midnight while the screen is open (Robolectric). */
@RunWith(AndroidJUnit4::class)
class ChildTitleTest {
    @get:Rule val compose = createComposeRule()

    private val kyiv = ZoneId.of("Europe/Kyiv")
    private val anna = Child(id = "c", name = "Anna", birthDate = "2026-12-25", deviceId = "d", updatedAt = 0)
    private val evening = LocalDate.parse("2026-12-27").atTime(23, 59).atZone(kyiv).toInstant().toEpochMilli()

    @Test
    fun theNameWithTheAgeTurningAtMidnight() {
        var tick by mutableLongStateOf(evening)
        compose.setContent { ChildTitle(anna, tick, kyiv) }
        compose.onNodeWithTag("child_title").assertTextEquals("Anna (2 days)")
        tick = evening + 2 * 60_000
        compose.onNodeWithTag("child_title").assertTextEquals("Anna (3 days)")
    }

    @Test
    fun withoutABirthDateTheNameAloneAndWithoutAChildTheAppsName() {
        compose.setContent {
            ChildTitle(anna.copy(birthDate = null), evening, kyiv)
            ChildTitle(null, evening, kyiv)
        }
        compose.onNodeWithTag("child_title").assertTextEquals("Anna")
        compose.onNodeWithText("babylog").assertExists()
    }

    @Test
    @Config(qualifiers = "ru")
    fun inRussian() {
        compose.setContent { ChildTitle(anna.copy(birthDate = "2026-10-01"), evening, kyiv) }
        compose.onNodeWithTag("child_title").assertTextEquals("Anna (2 месяца 3 недели 5 дней)")
    }
}

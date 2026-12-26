package org.vetalguru.babylog.ui

import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Formula from the feeding menu: a usual amount in one tap, any other typed (Robolectric). */
@RunWith(AndroidJUnit4::class)
class FormulaDialogTest {
    @get:Rule val compose = createComposeRule()

    private var saved: Int? = null

    private fun show() = compose.setContent { FormulaDialog(onDismiss = {}) { saved = it } }

    @Test
    fun aUsualAmountIsOneTap() {
        show()
        for (n in listOf(15, 20, 30, 50, 100, 200)) compose.onNodeWithText("$n ml").assertExists()
        compose.onNodeWithTag("formula_save").assertIsNotEnabled()
        compose.onNodeWithTag("formula_ml_20").performClick()
        compose.onNodeWithTag("formula_ml_20").assertIsSelected()
        compose.onNodeWithTag("formula_ml").assertTextContains("20")
        compose.onNodeWithTag("formula_save").performClick()
        assertEquals(20, saved)
    }

    @Test
    fun anyOtherAmountIsTypedAndTheLimitHolds() {
        show()
        compose.onNodeWithTag("formula_ml").performTextReplacement("45")
        compose.onNodeWithTag("formula_save").performClick()
        assertEquals(45, saved)
        saved = null
        compose.onNodeWithTag("formula_ml").performTextReplacement("501")
        compose.onNodeWithTag("formula_save").assertIsNotEnabled()
        compose.onNodeWithTag("formula_ml").performTextReplacement("0")
        compose.onNodeWithTag("formula_save").assertIsNotEnabled()
        assertNull(saved)
    }

    @Test
    @Config(qualifiers = "ru")
    fun inRussianItIsMl() {
        show()
        compose.onNodeWithText("Смесь").assertExists()
        compose.onNodeWithText("15 мл").assertExists()
    }
}

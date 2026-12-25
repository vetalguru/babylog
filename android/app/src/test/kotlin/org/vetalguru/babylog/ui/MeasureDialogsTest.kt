package org.vetalguru.babylog.ui

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The growth and vaccine dialogs turn what is typed into what is stored (Robolectric). */
@RunWith(AndroidJUnit4::class)
class MeasureDialogsTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun growthTakesGramsAndCentimetres() {
        var saved: Triple<Int?, Int?, Int?>? = null
        compose.setContent { GrowthDialog(onDismiss = {}) { w, l, h -> saved = Triple(w, l, h) } }
        compose.onNodeWithTag("growth_weight").performTextInput("3450")
        compose.onNodeWithTag("growth_length").performTextInput("52,5")
        compose.onNodeWithTag("growth_save").performClick()
        assertEquals(Triple(3450, 525, null), saved)
    }

    @Test
    fun growthCanBeSavedOnlyWithAMeasurement() {
        compose.setContent { GrowthDialog(onDismiss = {}) { _, _, _ -> } }
        compose.onNodeWithTag("growth_save").assertIsNotEnabled()
        compose.onNodeWithTag("growth_head").performTextInput("35")
        compose.onNodeWithTag("growth_save").assertIsEnabled()
    }

    @Test
    fun growthDropsWhatIsNotANumber() {
        var saved: Triple<Int?, Int?, Int?>? = null
        compose.setContent { GrowthDialog(onDismiss = {}) { w, l, h -> saved = Triple(w, l, h) } }
        compose.onNodeWithTag("growth_weight").performTextInput("3.4kg")
        compose.onNodeWithTag("growth_head").performTextInput("35cm")
        compose.onNodeWithTag("growth_save").performClick()
        // Only digits stay in the weight; the head keeps 35.
        assertEquals(Triple(34, null, 350), saved)
    }

    @Test
    fun vaccineNeedsANameAndTakesOneDose() {
        var saved: Triple<String, Int?, String?>? = null
        compose.setContent { VaccineDialog(onDismiss = {}) { n, d, note -> saved = Triple(n, d, note) } }
        compose.onNodeWithTag("vaccine_save").assertIsNotEnabled()
        compose.onNodeWithTag("vaccine_name").performTextInput("Hexaxim")
        compose.onNodeWithTag("vaccine_save").assertIsEnabled()
        compose.onNodeWithTag("vaccine_dose_2").performClick()
        compose.onNodeWithTag("vaccine_dose_2").assertIsSelected()
        compose.onNodeWithTag("vaccine_dose_3").performClick()
        compose.onNodeWithTag("vaccine_dose_2").assertIsNotSelected()
        compose.onNodeWithTag("vaccine_note").performTextInput("left thigh")
        compose.onNodeWithTag("vaccine_save").performClick()
        assertEquals(Triple("Hexaxim", 3, "left thigh"), saved)
    }

    @Test
    fun aSecondTapTakesTheDoseOff() {
        var saved: Triple<String, Int?, String?>? = null
        compose.setContent { VaccineDialog(onDismiss = {}) { n, d, note -> saved = Triple(n, d, note) } }
        compose.onNodeWithTag("vaccine_name").performTextInput("BCG")
        compose.onNodeWithTag("vaccine_dose_1").performClick()
        compose.onNodeWithTag("vaccine_dose_1").performClick()
        compose.onNodeWithTag("vaccine_save").performClick()
        assertEquals(Triple("BCG", null, ""), saved)
    }

    @Test
    fun medicineStartsWithTheLastName() {
        var saved: Triple<String, String?, String?>? = null
        compose.setContent { MedicineDialog("Vitamin D", onDismiss = {}) { n, a, note -> saved = Triple(n, a, note) } }
        compose.onNodeWithTag("medicine_amount").performTextInput("1 drop")
        compose.onNodeWithTag("medicine_save").performClick()
        assertEquals(Triple("Vitamin D", "1 drop", ""), saved)
    }

    @Test
    fun solidStartsWithTheLastFood() {
        var saved: String? = null
        compose.setContent { SolidDialog("Кабачок", onDismiss = {}) { saved = it } }
        compose.onNodeWithTag("solid_save").performClick()
        assertEquals("Кабачок", saved)
    }

    @Test
    fun pumpingNeedsAnAmountAndTakesASide() {
        var saved: Pair<Int, org.vetalguru.babylog.record.Recorder.Side?>? = null
        compose.setContent { PumpingDialog(onDismiss = {}) { ml, side -> saved = ml to side } }
        compose.onNodeWithTag("pumping_save").assertIsNotEnabled()
        compose.onNodeWithTag("pumping_ml").performTextInput("0")
        compose.onNodeWithTag("pumping_save").assertIsNotEnabled()
        compose.onNodeWithTag("pumping_left").performClick()
        compose.onNodeWithTag("pumping_left").assertIsSelected()
        compose.onNodeWithTag("pumping_both").performClick()
        compose.onNodeWithTag("pumping_left").assertIsNotSelected()
        compose.onNodeWithTag("pumping_ml").performTextInput("9")
        compose.onNodeWithTag("pumping_save").assertIsEnabled()
        compose.onNodeWithTag("pumping_save").performClick()
        assertEquals(9 to org.vetalguru.babylog.record.Recorder.Side.BOTH, saved)
    }

    @Test
    fun medicineNeedsAName() {
        compose.setContent { MedicineDialog(null, onDismiss = {}) { _, _, _ -> } }
        compose.onNodeWithTag("medicine_save").assertIsNotEnabled()
        compose.onNodeWithTag("medicine_name").performTextInput("Paracetamol")
        compose.onNodeWithTag("medicine_save").assertIsEnabled()
    }
}

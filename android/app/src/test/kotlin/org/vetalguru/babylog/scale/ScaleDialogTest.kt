package org.vetalguru.babylog.scale

import android.Manifest
import android.app.Application
import android.bluetooth.BluetoothManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.vetalguru.babylog.ui.GrowthDialog

/** Weighing with a fake scale (Robolectric, English). */
@RunWith(AndroidJUnit4::class)
class ScaleDialogTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private fun r(grams: Int, stable: Boolean = true, removed: Boolean = false) = MiScale.Reading(grams, stable, removed, null)

    @Test
    fun twoStepsThenSave() {
        val scale = MutableSharedFlow<MiScale.Reading>(extraBufferCapacity = 16)
        var saved: Int? = null
        compose.setContent { ScaleDialog(scale, onDismiss = {}) { saved = it } }
        compose.onNodeWithTag("scale_step").assertTextEquals("1. Step on the scale alone and stand still.")
        compose.onNodeWithTag("scale_save").assertIsNotEnabled()
        fun send(x: MiScale.Reading) {
            compose.waitForIdle()
            runBlocking { scale.emit(x) }
            compose.waitForIdle()
        }
        send(r(72_000, stable = false))
        compose.onNodeWithTag("scale_live").assertTextEquals("72.00 kg")
        send(r(72_350))
        compose.onNodeWithTag("scale_step").assertTextEquals("2. Now step on again holding the baby.")
        compose.onNodeWithTag("scale_adult").assertTextEquals("Alone: 72.35 kg")
        send(r(72_350, removed = true))
        send(r(77_450))
        compose.onNodeWithTag("scale_together").assertTextEquals("With the baby: 77.45 kg")
        compose.onNodeWithTag("scale_baby").assertTextEquals("Baby: 5100 g")
        compose.onNodeWithTag("scale_save").assertIsEnabled().performClick()
        assertEquals(5_100, saved)
    }

    @Test
    fun startOverAndAFailedScan() {
        val scale = MutableSharedFlow<MiScale.Reading>(extraBufferCapacity = 16)
        compose.setContent { ScaleDialog(scale, onDismiss = {}) {} }
        compose.waitForIdle()
        runBlocking { scale.emit(r(72_350)) }
        compose.waitForIdle()
        compose.onNodeWithTag("scale_again").performClick()
        compose.onNodeWithTag("scale_step").assertTextEquals("1. Step on the scale alone and stand still.")
        compose.onNodeWithTag("scale_adult").assertDoesNotExist()
    }

    @Test
    fun aScanThatFailsSaysSo() {
        compose.setContent { ScaleDialog(flow { throw IllegalStateException("scan failed: 2") }, onDismiss = {}) {} }
        compose.waitForIdle()
        compose.onNodeWithTag("scale_step").assertExists()
        compose.onNode(androidx.compose.ui.test.hasText("The scan stopped. Close and try again, or type the weight.")).assertExists()
    }

    @Test
    fun theGrowthDialogTakesTheWeightFromTheScale() {
        var saved: Triple<Int?, Int?, Int?>? = null
        compose.setContent {
            GrowthDialog(onDismiss = {}, scale = { _, onWeight -> onWeight(5_100) }) { w, l, h -> saved = Triple(w, l, h) }
        }
        compose.onNodeWithTag("growth_from_scale").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("growth_save").performClick()
        assertEquals(Triple(5_100, null, null), saved)
    }

    @Test
    fun whatStopsAScan() {
        assertEquals(listOf(Manifest.permission.BLUETOOTH_SCAN), ScaleScanner.PERMISSIONS.toList())
        assertEquals(ScaleScanner.Problem.NOT_ALLOWED, ScaleScanner.problem(context))
        shadowOf(context as Application).grantPermissions(Manifest.permission.BLUETOOTH_SCAN)
        val adapter = context.getSystemService(BluetoothManager::class.java).adapter
        shadowOf(adapter).setEnabled(false)
        assertEquals(ScaleScanner.Problem.OFF, ScaleScanner.problem(context))
        shadowOf(adapter).setEnabled(true)
        assertEquals(null, ScaleScanner.problem(context))
    }

    @Test
    fun weighingAsksWhatIsMissing() {
        compose.setContent { ScaleWeighing(onDismiss = {}) {} }
        compose.waitForIdle()
        compose.onNodeWithTag("scale_problem").assertTextEquals("Allow the app to find nearby devices to read the scale.")
    }
}

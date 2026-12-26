package org.vetalguru.babylog.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.time.ZoneOffset
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowTrace
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.Recorder

/**
 * Pictures of the screens and dialogs a person sees, drawn by Robolectric's
 * real graphics on a phone-sized screen, saved to build/screenshots for the
 * CI to keep. It checks only that each one draws.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w392dp-h850dp-port-xhdpi")
class ScreenshotsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val now = 1_797_969_600_000L
    private val anna = Child(id = "11111111-1111-4111-8111-111111111111", name = "Anna", birthDate = "2026-10-01", sex = "female", deviceId = "s26", updatedAt = now)
    private lateinit var db: BabyDatabase
    private lateinit var store: LocalStore
    private val out = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }

    @Before
    fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), BabyDatabase::class.java).allowMainThreadQueries().build()
        store = LocalStore(db) { now }
        runBlocking {
            store.saveChild(anna)
            var n = 0
            fun ev(type: String, at: Long, end: Long?, payload: String) = Event(
                id = "00000000-0000-4000-8000-%012d".format(++n),
                childId = anna.id,
                type = type,
                startedAt = at,
                endedAt = end,
                payload = Json.parseToJsonElement(payload),
                deviceId = "s26",
                updatedAt = now,
            )
            store.saveEvent(ev("feeding", now - 150 * 60_000L, now - 130 * 60_000L, """{"kind":"breast","side":"left"}"""))
            store.saveEvent(ev("sleep", now - 125 * 60_000L, now - 40 * 60_000L, "{}"))
            store.saveEvent(ev("diaper", now - 35 * 60_000L, now - 35 * 60_000L, """{"wet":true,"dirty":false}"""))
        }
    }

    @After
    fun close() {
        db.close()
        ShadowTrace.reset()
    }

    private fun save(node: SemanticsNodeInteraction, name: String) {
        val bitmap = node.captureToImage().asAndroidBitmap()
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun frames(until: () -> Boolean) {
        repeat(600) {
            compose.mainClock.advanceTimeByFrame()
            ShadowTrace.reset()
            if (until()) return
            Thread.sleep(20)
        }
    }

    @Test
    fun theNowTabAndTheAddRecordDialogs() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            BabylogTheme {
                NowScreen(store = store, recorder = Recorder(store, "s26", now = { now }), now = { now }, signedInAs = "", version = "", onSignOut = {}, zone = ZoneOffset.UTC, localOnly = true)
            }
        }
        frames { compose.onAllNodes(hasTestTag("since_feeding")).fetchSemanticsNodes().isNotEmpty() }
        save(compose.onRoot(), "01-now")
    }

    @Test
    fun theAddRecordDialog() {
        compose.setContent { BabylogTheme { AddRecordDialog(now - 20 * 60_000L, ZoneOffset.UTC, now, {}) { _, _ -> } } }
        save(compose.onNode(isDialog()), "02-add-record")
    }

    @Test
    fun aForgottenSleep() {
        val d = draftOf("sleep", anna.id, now - 30 * 60_000L, now)!!
        compose.setContent { BabylogTheme { EditEventDialog(d, ZoneOffset.UTC, {}, { _, _, _ -> }, {}, now = { now }, isNew = true) } }
        save(compose.onNode(isDialog()), "03-new-sleep")
    }

    @Test
    fun editingABreastfeeding() {
        val e = Event(
            id = "00000000-0000-4000-8000-000000000099",
            childId = anna.id,
            type = "feeding",
            startedAt = now - 50 * 60_000L,
            endedAt = now - 30 * 60_000L,
            payload = Json.parseToJsonElement("""{"kind":"breast","side":"right"}"""),
            deviceId = "s26",
            updatedAt = now,
        )
        compose.setContent { BabylogTheme { EditEventDialog(e, ZoneOffset.UTC, {}, { _, _, _ -> }, {}, now = { now }) } }
        save(compose.onNode(isDialog()), "04-edit-breast")
    }

    @Test
    @Config(qualifiers = "+ru")
    fun formulaInRussian() {
        // The text field never lets Compose go idle here: draw frames by hand, as for the Now tab.
        compose.mainClock.autoAdvance = false
        compose.setContent { BabylogTheme { FormulaDialog({}, initialMl = 20) {} } }
        frames { compose.onAllNodes(hasTestTag("formula_save")).fetchSemanticsNodes().isNotEmpty() }
        save(compose.onNode(isDialog()), "06-formula-ru")
    }

    @Test
    fun theDiaryDay() {
        val events = runBlocking { store.day(anna.id, now - 86_400_000L, now) }
        compose.setContent { BabylogTheme { TodayCard(Modifier, events, org.vetalguru.babylog.record.DaySummary(feedings = 1, sleepMs = 85 * 60_000L, diapers = 1), ZoneOffset.UTC) {} } }
        save(compose.onRoot(), "05-diary-day")
    }
}

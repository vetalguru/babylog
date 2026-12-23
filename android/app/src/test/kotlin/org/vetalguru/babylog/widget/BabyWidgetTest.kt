package org.vetalguru.babylog.widget

import android.content.Context
import android.provider.Settings
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.TimeZone
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.R
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Event

/** The widget's model, its views (24-hour clock, UTC) and its two buttons. */
@RunWith(AndroidJUnit4::class)
class BabyWidgetTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val now = 1_797_969_600_000L // 2026-12-22T20:00:00Z
    private val kid = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"
    private lateinit var db: BabyDatabase
    private lateinit var store: LocalStore
    private var savedZone: TimeZone = TimeZone.getDefault()

    private fun id(n: Int) = "00000000-0000-4000-8000-%012d".format(n)

    private fun event(n: Int, type: String, start: Long, end: Long?, payload: String = "{}") = Event(
        id = id(n),
        childId = kid,
        type = type,
        startedAt = start,
        endedAt = end,
        payload = Json.parseToJsonElement(payload),
        deviceId = "s26",
        updatedAt = now,
    )

    @Before
    fun open() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
        db = Room.inMemoryDatabaseBuilder(context, BabyDatabase::class.java).allowMainThreadQueries().build()
        store = LocalStore(db) { now }
    }

    @After
    fun close() {
        db.close()
        TimeZone.setDefault(savedZone)
    }

    private fun shown(model: WidgetModel): Map<String, String?> {
        val v = BabyWidget.views(context, model, now, 5_000_000L).apply(context, FrameLayout(context))
        fun text(id: Int) = v.findViewById<TextView>(id).let { if (it.visibility == View.VISIBLE) it.text.toString() else null }
        return mapOf(
            "title" to text(R.id.widget_title),
            "feeding" to text(R.id.widget_feeding),
            "sleep" to text(R.id.widget_sleep),
            "sleeping" to if (v.findViewById<View>(R.id.widget_sleeping).visibility == View.VISIBLE) "running" else null,
            "diaper" to text(R.id.widget_diaper),
            "button" to if (v.findViewById<View>(R.id.widget_buttons).visibility == View.VISIBLE) text(R.id.widget_sleep_button) else null,
        )
    }

    @Test
    fun beforeAChildTheWidgetSaysWhatToDo() = runTest {
        val model = WidgetModel.load(store)
        assertEquals(WidgetModel(null, null, mapOf("feeding" to null, "sleep" to null, "diaper" to null), null), model)
        assertEquals(
            mapOf(
                "title" to "Open babylog to add the child",
                "feeding" to null,
                "sleep" to null,
                "sleeping" to null,
                "diaper" to null,
                "button" to null,
            ),
            shown(model),
        )
    }

    @Test
    fun showsTheLastTimesAndAFinishedSleepByItsEnd() = runTest {
        store.saveChild(Child(id = kid, name = "Малыш", deviceId = "s26", updatedAt = now))
        store.saveEvent(event(1, "feeding", now - 3 * 3_600_000, now - 3 * 3_600_000 + 1_200_000, """{"kind":"breast","side":"left"}"""))
        store.saveEvent(event(2, "sleep", now - 2 * 3_600_000, now - 1_800_000))
        val model = WidgetModel.load(store)
        assertEquals(
            WidgetModel(kid, "Малыш", mapOf("feeding" to now - 3 * 3_600_000, "sleep" to now - 1_800_000, "diaper" to null), null, "right"),
            model,
        )
        assertEquals(
            mapOf(
                "title" to "Малыш",
                "feeding" to "Feeding: 17:00 · next: right",
                "sleep" to "Woke up: 19:30",
                "sleeping" to null,
                "diaper" to "Diaper: —",
                "button" to "Start sleep",
            ),
            shown(model),
        )
    }

    @Test
    fun aRunningSleepCountsUpAndTheButtonEndsIt() = runTest {
        store.saveChild(Child(id = kid, name = "Малыш", deviceId = "s26", updatedAt = now))
        store.saveEvent(event(3, "sleep", now - 600_000, null))
        val model = WidgetModel.load(store)
        assertEquals(now - 600_000, model.sleepingSince)
        assertEquals("running", shown(model)["sleeping"])
        assertEquals(null, shown(model)["sleep"])
        assertEquals("End sleep", shown(model)["button"])
    }

    @Test
    fun theButtonsRecordLikeTheApp() = runTest {
        store.saveChild(Child(id = kid, name = "Малыш", deviceId = "s26", updatedAt = now))
        var clock = now
        BabyWidget.act(context, BabyWidget.ACTION_WET, store) { clock }
        val diaper = store.latest(kid, "diaper")!!
        assertEquals(listOf(now, now, """{"wet":true,"dirty":false}"""), listOf(diaper.startedAt, diaper.endedAt, diaper.payload.toString()))

        BabyWidget.act(context, BabyWidget.ACTION_SLEEP, store) { clock }
        assertEquals(listOf(now), store.running(kid).filter { it.type == "sleep" }.map { it.startedAt })
        clock += 45 * 60_000
        BabyWidget.act(context, BabyWidget.ACTION_SLEEP, store) { clock }
        assertEquals(emptyList(), store.running(kid))
        assertEquals(clock, store.latest(kid, "sleep")?.endedAt)
        // The diaper, and the one sleep (started, then ended).
        assertEquals(2, store.pendingEvents().size)
    }

    @Test
    fun theButtonsDoNothingBeforeAChild() = runTest {
        BabyWidget.act(context, BabyWidget.ACTION_WET, store) { now }
        assertEquals(emptyList(), store.pendingEvents())
    }
}

package org.vetalguru.babylog.widget

import android.content.Context
import android.provider.Settings
import android.view.View
import android.widget.Chronometer
import android.widget.FrameLayout
import android.widget.TextView
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.TimeZone
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.R
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.data.asPhone
import org.vetalguru.babylog.data.everyEvent
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Event

/** The widget's model, its views (24-hour clock, UTC) and its buttons. */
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
        db = Room.inMemoryDatabaseBuilder(context, BabyDatabase::class.java).allowMainThreadQueries().build().asPhone("s26")
        store = LocalStore(db) { now }
    }

    @After
    fun close() {
        db.close()
        TimeZone.setDefault(savedZone)
    }

    private fun shown(model: WidgetModel): Map<String, String?> {
        val v = BabyWidget.views(context, model, now, 5_000_000L).apply(context, FrameLayout(context))

        // Shown: the view and every parent up to the widget's own root are visible.
        fun seen(view: View): Boolean = generateSequence(view) { it.parent as? View }.all { it.visibility == View.VISIBLE }
        fun text(id: Int) = v.findViewById<TextView>(id).let { if (seen(it)) it.text.toString() else null }
        fun counter(id: Int) = v.findViewById<Chronometer>(id).let { if (seen(it)) "running" else null }
        return mapOf(
            "title" to text(R.id.widget_title),
            "feeding" to text(R.id.widget_feeding),
            "feeding_time" to counter(R.id.widget_feeding_ago),
            "sleep" to text(R.id.widget_sleep),
            "sleep_time" to counter(R.id.widget_sleep_ago),
            "left" to text(R.id.widget_left_button),
            "right" to text(R.id.widget_right_button),
            "wet" to text(R.id.widget_wet_button),
            "dirty" to text(R.id.widget_dirty_button),
            "button" to text(R.id.widget_sleep_button),
            "formula" to text(R.id.widget_formula_button),
        )
    }

    @Test
    fun beforeAChildTheWidgetSaysWhatToDo() = runTest {
        val model = WidgetModel.load(store, nowMs = now)
        assertEquals(WidgetModel(null, null, mapOf("feeding" to null, "sleep" to null, "diaper" to null), null), model)
        assertEquals(
            mapOf(
                "title" to "Open babylog to add the child",
                "feeding" to null,
                "feeding_time" to null,
                "sleep" to null,
                "sleep_time" to null,
                "left" to null,
                "right" to null,
                "wet" to null,
                "dirty" to null,
                "button" to null,
                "formula" to null,
            ),
            shown(model),
        )
    }

    @Test
    fun nothingRunningShowsOnlyTheButtonsAndKeepsTheLastTimesInItsModel() = runTest {
        store.saveChild(Child(id = kid, name = "Малыш", deviceId = "s26", updatedAt = now))
        store.saveEvent(event(1, "feeding", now - 3 * 3_600_000, now - 3 * 3_600_000 + 1_200_000, """{"kind":"breast","side":"left"}"""))
        store.saveEvent(event(2, "sleep", now - 2 * 3_600_000, now - 1_800_000))
        val model = WidgetModel.load(store, nowMs = now)
        assertEquals(
            WidgetModel(kid, "Малыш", mapOf("feeding" to now - 3 * 3_600_000, "sleep" to now - 1_800_000, "diaper" to null), null, "right"),
            model,
        )
        assertEquals(
            mapOf(
                "title" to "Малыш",
                "feeding" to null,
                "feeding_time" to null,
                "sleep" to null,
                "sleep_time" to null,
                "left" to "Left",
                "right" to "Right",
                "wet" to "Wet",
                "dirty" to "Dirty",
                "button" to "Sleep",
                "formula" to "Formula",
            ),
            shown(model),
        )
    }

    @Test
    fun aRunningFeedingShowsItsSideAndThatSideStopsIt() = runTest {
        store.saveChild(Child(id = kid, name = "Малыш", deviceId = "s26", updatedAt = now))
        store.saveEvent(event(4, "feeding", now - 600_000, null, """{"kind":"breast","side":"left"}"""))
        val model = WidgetModel.load(store, nowMs = now)
        assertEquals(listOf<Any?>(now - 600_000, "left"), listOf(model.feedingSince, model.feedingSide))
        val shown = shown(model)
        assertEquals("Feeding, left", shown["feeding"])
        assertEquals("running", shown["feeding_time"])
        assertEquals(null, shown["sleep"])
        assertEquals(listOf("Stop", "Right"), listOf(shown["left"], shown["right"]))
    }

    @Test
    fun aRunningSleepCountsUpAndTheButtonEndsIt() = runTest {
        store.saveChild(Child(id = kid, name = "Малыш", deviceId = "s26", updatedAt = now))
        store.saveEvent(event(3, "sleep", now - 600_000, null))
        val model = WidgetModel.load(store, nowMs = now)
        assertEquals(now - 600_000, model.sleepingSince)
        assertEquals("Sleeping", shown(model)["sleep"])
        assertEquals("running", shown(model)["sleep_time"])
        assertEquals(null, shown(model)["feeding"])
        assertEquals("Awake", shown(model)["button"])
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
        assertEquals(2, store.everyEvent().size)

        BabyWidget.act(context, BabyWidget.ACTION_DIRTY, store) { clock }
        assertEquals("""{"wet":false,"dirty":true}""", store.latest(kid, "diaper")?.payload.toString())

        // Left starts; Right switches (the left one ends then); Right again stops.
        clock += 60_000
        BabyWidget.act(context, BabyWidget.ACTION_LEFT, store) { clock }
        assertEquals(listOf("left"), store.running(kid).map { org.vetalguru.babylog.record.BreastSide.sideOf(it) })
        clock += 10 * 60_000
        BabyWidget.act(context, BabyWidget.ACTION_RIGHT, store) { clock }
        assertEquals(listOf("right"), store.running(kid).map { org.vetalguru.babylog.record.BreastSide.sideOf(it) })
        clock += 5 * 60_000
        BabyWidget.act(context, BabyWidget.ACTION_RIGHT, store) { clock }
        assertEquals(emptyList(), store.running(kid))
        val feedings = store.ofType(kid, "feeding").sortedBy { it.startedAt }
        assertEquals(listOf(10L, 5L), feedings.map { (it.endedAt!! - it.startedAt) / 60_000 })
    }

    @Test
    fun theFormulaWindowRecordsABottleOfFormula() = runTest {
        store.saveChild(Child(id = kid, name = "Малыш", deviceId = "s26", updatedAt = now))
        BabyWidget.recordFormula(context, 20, store) { now }
        val f = store.latest(kid, "feeding")!!
        assertEquals(listOf(now, now, """{"kind":"formula","amount_ml":20}"""), listOf(f.startedAt, f.endedAt, f.payload.toString()))
    }

    @Test
    fun theSideToOfferIsInFullColourAndTheOtherPale() = runTest {
        store.saveChild(Child(id = kid, name = "Малыш", deviceId = "s26", updatedAt = now))
        val model = WidgetModel.load(store, nowMs = now).copy(nextBreast = "right")
        val v = BabyWidget.views(context, model, now, 5_000_000L).apply(context, FrameLayout(context))
        val strong = context.getColor(R.color.widget_on_strong)
        val pale = context.getColor(R.color.widget_feed)
        assertEquals(
            listOf(pale, strong),
            listOf(R.id.widget_left_button, R.id.widget_right_button).map { v.findViewById<TextView>(it).currentTextColor },
        )
    }

    @Test
    fun theAgeIsBesideTheNameAndTurnsWithTheDay() {
        val model = WidgetModel("kid", "Anna", emptyMap(), null, birthDate = "2026-12-25")
        val zone = java.time.ZoneId.systemDefault()
        val evening = java.time.LocalDate.parse("2026-12-27").atTime(23, 59).atZone(zone).toInstant().toEpochMilli()
        fun title(at: Long) = BabyWidget.views(context, model, at, 5_000_000L).apply(context, FrameLayout(context))
            .findViewById<TextView>(R.id.widget_title).text.toString()
        assertEquals("Anna (2 days)", title(evening))
        assertEquals("Anna (3 days)", title(evening + 2 * 60_000))
        assertEquals(
            "Anna",
            BabyWidget.views(context, model.copy(birthDate = null), evening, 5_000_000L).apply(context, FrameLayout(context))
                .findViewById<TextView>(R.id.widget_title).text.toString(),
        )
    }

    @Test
    fun aSleepOverADayMakesItsButtonAskWhenItEnded() = runTest {
        store.saveChild(Child(id = kid, name = "Малыш", deviceId = "s26", updatedAt = now))
        store.saveEvent(event(5, "sleep", now - 30 * 3_600_000L, null))
        val model = WidgetModel.load(store, nowMs = now)
        assertEquals(id(5), model.longSleepId)
        assertEquals(null, WidgetModel.load(store, nowMs = now - 7 * 3_600_000L).longSleepId)
        // The button itself would refuse: the widget's receiver catches it and draws the widget again.
        assertFailsWith<org.vetalguru.babylog.record.TooLongException> { BabyWidget.act(context, BabyWidget.ACTION_SLEEP, store) { now } }
        assertEquals(listOf(id(5)), store.running(kid).map { it.id })
    }

    @Test
    fun theButtonsDoNothingBeforeAChild() = runTest {
        BabyWidget.act(context, BabyWidget.ACTION_WET, store) { now }
        assertEquals(emptyList(), store.everyEvent())
    }
}

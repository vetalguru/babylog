package org.vetalguru.babylog.reminder

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Instant
import java.time.ZoneId
import kotlin.test.assertEquals
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.data.asPhone
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.settings.Settings

@RunWith(AndroidJUnit4::class)
class MedicineReminderTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val kyiv = ZoneId.of("Europe/Kyiv")
    private fun at(s: String) = Instant.parse(s).toEpochMilli()
    private val kid = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"
    private lateinit var db: BabyDatabase
    private lateinit var store: LocalStore
    private val settings by lazy { Settings(context) }

    @Before
    fun open() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        db = Room.inMemoryDatabaseBuilder(context, BabyDatabase::class.java).allowMainThreadQueries().build().asPhone("s26")
        store = LocalStore(db) { at("2026-12-23T07:00:00Z") }
        settings.remindedMedicineDay = ""
    }

    @After fun close() = db.close()

    private var n = 0

    private suspend fun medicineAt(t: Long) {
        store.saveEvent(
            Event(
                id = "00000000-0000-4000-8000-%012d".format(++n),
                childId = kid,
                type = "medicine",
                startedAt = t,
                endedAt = t,
                payload = Json.parseToJsonElement("""{"name":"Vitamin D","amount":"1 drop"}"""),
                deviceId = "s26",
                updatedAt = t,
            ),
        )
    }

    private fun shown() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

    @Test
    fun nextHourIsTodayOrTomorrowOnTheWallClock() {
        // 08:30 Kyiv: 09:00 is today; 21:30: tomorrow.
        assertEquals(at("2026-12-23T07:00:00Z"), MedicineReminder.nextHour(at("2026-12-23T06:30:00Z"), kyiv, 9))
        assertEquals(at("2026-12-24T07:00:00Z"), MedicineReminder.nextHour(at("2026-12-23T19:30:00Z"), kyiv, 9))
        assertEquals(at("2026-12-24T07:00:00Z"), MedicineReminder.nextHour(at("2026-12-23T07:00:00Z"), kyiv, 9))
        // Across the end of summer time (Oct 25, 2026): still 09:00 local.
        assertEquals(at("2026-10-25T07:00:00Z"), MedicineReminder.nextHour(at("2026-10-24T18:00:00Z"), kyiv, 9))
    }

    @Test
    fun dueOnlyAfterTheHourWithoutAMedicineToday() {
        val yesterday = at("2026-12-22T07:00:00Z")
        val nine = at("2026-12-23T07:00:00Z") // 09:00 Kyiv
        assertEquals(true, MedicineReminder.due(nine, kyiv, 9, yesterday, ""))
        assertEquals(false, MedicineReminder.due(nine - 1, kyiv, 9, yesterday, ""), "before the hour")
        assertEquals(false, MedicineReminder.due(nine, kyiv, MedicineReminder.OFF, yesterday, ""), "off")
        assertEquals(false, MedicineReminder.due(nine, kyiv, 9, null, ""), "never had a medicine")
        assertEquals(false, MedicineReminder.due(nine, kyiv, 9, at("2026-12-22T22:30:00Z"), ""), "given at 00:30 today")
        assertEquals(true, MedicineReminder.due(nine, kyiv, 9, at("2026-12-22T21:30:00Z"), ""), "given at 23:30 yesterday")
        assertEquals(false, MedicineReminder.due(nine, kyiv, 9, yesterday, "2026-12-23"), "already shown today")
        assertEquals(listOf(MedicineReminder.OFF, 9, 12, 18, 21), MedicineReminder.CHOICES)
    }

    @Test
    fun remindsOnceADay() = runTest {
        store.saveChild(Child(id = kid, name = "A", deviceId = "s26", updatedAt = at("2026-12-22T00:00:00Z")))
        settings.medicineReminderHour = 9
        medicineAt(at("2026-12-22T07:05:00Z"))
        val nine = at("2026-12-23T07:00:00Z")
        assertEquals(false, MedicineReminder.remindIfDue(context, store, nine - 60_000, kyiv))
        assertEquals(true, MedicineReminder.remindIfDue(context, store, nine, kyiv))
        val n = shown().single()
        assertEquals("Medicine today?", n.extras.getString("android.title"))
        assertEquals("Vitamin D is not recorded today.", n.extras.getCharSequence("android.text").toString())
        assertEquals(MedicineReminder.CHANNEL, n.channelId)
        assertEquals(false, MedicineReminder.remindIfDue(context, store, nine + 3_600_000, kyiv), "once a day")
        // Given today: nothing the next morning either until the hour.
        medicineAt(nine + 7_200_000)
        assertEquals(false, MedicineReminder.remindIfDue(context, store, nine + 8_000_000, kyiv))
        assertEquals(true, MedicineReminder.remindIfDue(context, store, at("2026-12-24T07:00:00Z"), kyiv), "the next day")
    }

    @Test
    fun theSettingIsKeptOnThePhone() {
        settings.medicineReminderHour = MedicineReminder.OFF
        var changed = 0
        compose.setContent { MedicineReminderSettings(Modifier) { changed++ } }
        compose.onNodeWithTag("medicine_reminder_21").performClick()
        compose.waitForIdle()
        assertEquals(21, settings.medicineReminderHour)
        compose.onNodeWithTag("medicine_reminder_-1").performClick()
        compose.waitForIdle()
        assertEquals(MedicineReminder.OFF, settings.medicineReminderHour)
        assertEquals(2, changed)
    }
}

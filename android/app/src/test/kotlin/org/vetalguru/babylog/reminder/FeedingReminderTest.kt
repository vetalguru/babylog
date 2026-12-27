package org.vetalguru.babylog.reminder

import android.Manifest
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.TimeZone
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
import org.vetalguru.babylog.settings.Settings as AppSettings

@RunWith(AndroidJUnit4::class)
class FeedingReminderTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private val now = 1_797_969_600_000L // 2026-12-22T20:00:00Z
    private val kid = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"
    private lateinit var db: BabyDatabase
    private lateinit var store: LocalStore
    private val settings by lazy { AppSettings(context) }
    private val savedZone: TimeZone = TimeZone.getDefault()

    @Before
    fun open() {
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        db = Room.inMemoryDatabaseBuilder(context, BabyDatabase::class.java).allowMainThreadQueries().build().asPhone("s26")
        store = LocalStore(db) { now }
    }

    @After
    fun close() {
        db.close()
        TimeZone.setDefault(savedZone)
    }

    private suspend fun feedingAt(start: Long, n: Int = 1) {
        store.saveEvent(
            Event(
                id = "00000000-0000-4000-8000-%012d".format(n),
                childId = kid,
                type = "feeding",
                startedAt = start,
                endedAt = start,
                payload = Json.parseToJsonElement("""{"kind":"formula","amount_ml":120}"""),
                deviceId = "s26",
                updatedAt = now,
            ),
        )
    }

    private fun shown() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

    @Test
    fun dueTimes() {
        assertEquals(null, FeedingReminder.due(1_000L, 0, 0L), "off")
        assertEquals(null, FeedingReminder.due(null, 180, 0L), "no feeding yet")
        assertEquals(1_000L + 180 * 60_000L, FeedingReminder.due(1_000L, 180, 0L))
        assertEquals(null, FeedingReminder.due(1_000L, 180, 1_000L), "already reminded of this feeding")
        assertEquals(1_000L + 150 * 60_000L, FeedingReminder.due(1_000L, 150, 500L), "a new feeding since")
        assertEquals(listOf(0, 90, 120, 150, 180, 210, 240), FeedingReminder.CHOICES)
    }

    @Test
    fun remindsOnceWhenDue() = runTest {
        store.saveChild(Child(id = kid, name = "A", deviceId = "s26", updatedAt = now))
        settings.feedingReminderMinutes = 180
        settings.remindedForFeeding = 0L
        feedingAt(now - 3 * 3_600_000 + 60_000) // 17:01: due at 20:01
        assertEquals(false, FeedingReminder.remindIfDue(context, store, now))
        assertEquals(0, shown().size)

        assertEquals(true, FeedingReminder.remindIfDue(context, store, now + 120_000))
        val n = shown().single()
        assertEquals("Time to feed?", n.extras.getString("android.title"))
        assertEquals("Last feeding at 17:01, 3 h 01 min ago.", n.extras.getCharSequence("android.text").toString())
        assertEquals(FeedingReminder.CHANNEL, n.channelId)

        // Once per feeding.
        assertEquals(false, FeedingReminder.remindIfDue(context, store, now + 600_000))
        // A new feeding starts the count again.
        feedingAt(now + 700_000, n = 2)
        assertEquals(false, FeedingReminder.remindIfDue(context, store, now + 800_000))
        assertEquals(true, FeedingReminder.remindIfDue(context, store, now + 700_000 + 3 * 3_600_000))
    }

    @Test
    fun offOrNoChildRemindsNothing() = runTest {
        settings.feedingReminderMinutes = 0
        settings.remindedForFeeding = 0L
        assertEquals(false, FeedingReminder.remindIfDue(context, store, now))
        store.saveChild(Child(id = kid, name = "A", deviceId = "s26", updatedAt = now))
        feedingAt(now - 10 * 3_600_000)
        assertEquals(false, FeedingReminder.remindIfDue(context, store, now))
        assertEquals(0, shown().size)
    }

    @Test
    fun settingsChips() {
        var chosen = -1
        compose.setContent { ReminderSettings(Modifier, 180) { chosen = it } }
        compose.onNodeWithText("Remind me to feed").assertExists()
        compose.onNodeWithText("2 h 30 min").assertExists()
        compose.onNodeWithTag("reminder_150").performClick()
        assertEquals(150, chosen)
        compose.onNodeWithTag("reminder_0").performClick()
        assertEquals(0, chosen)
    }
}

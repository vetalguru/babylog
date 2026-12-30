package org.vetalguru.babylog.timer

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.service.quicksettings.Tile
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.data.asPhone
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Event

/** The running-timer notifications, their Stop button, and the sleep tile's state. */
@RunWith(AndroidJUnit4::class)
class RunningTimersTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val now = 1_797_969_600_000L // 2026-12-22T20:00:00Z
    private val kid = "5f6e7d8c-9b0a-4c1d-8e2f-3a4b5c6d7e8f"
    private lateinit var db: BabyDatabase
    private lateinit var store: LocalStore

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

    private val manager get() = context.getSystemService(NotificationManager::class.java)
    private fun shown(): Map<String, Notification> = shadowOf(manager).allNotifications.associateBy { it.extras.getString("android.title").orEmpty() }

    @Before
    fun open() {
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        db = Room.inMemoryDatabaseBuilder(context, BabyDatabase::class.java).allowMainThreadQueries().build().asPhone("s26")
        store = LocalStore(db) { now }
    }

    @After
    fun close() = db.close()

    @Test
    fun oneNotificationPerRunningTimer() = runTest {
        store.saveChild(Child(id = kid, name = "Alex", deviceId = "s26", updatedAt = now))
        store.saveEvent(event(1, "sleep", now - 3_600_000, null))
        store.saveEvent(event(2, "feeding", now - 600_000, null, """{"kind":"breast","side":"left"}"""))
        store.saveEvent(event(3, "walk", now - 7_200_000, now - 3_600_000)) // finished: no notification
        store.saveEvent(event(4, "diaper", now, now, """{"wet":true,"dirty":false}"""))

        RunningTimers.update(context, store, now)
        val n = shown()
        assertEquals(setOf("Sleep", "Breast, left"), n.keys)
        val sleep = n.getValue("Sleep")
        assertEquals(RunningTimers.CHANNEL, sleep.channelId)
        assertEquals(now - 3_600_000, sleep.`when`)
        assertTrue(sleep.extras.getBoolean("android.showChronometer"), "counts up")
        assertTrue(sleep.flags and Notification.FLAG_ONGOING_EVENT != 0, "can't be swiped away while running")
        assertEquals("Alex", sleep.extras.getCharSequence("android.text").toString())
        assertEquals("Stop", sleep.actions.single().title.toString())
        assertEquals(NotificationManager.IMPORTANCE_LOW, manager.getNotificationChannel(RunningTimers.CHANNEL).importance)
    }

    @Test
    fun stopEndsTheTimerAndItsNotification() = runTest {
        store.saveChild(Child(id = kid, name = "Alex", deviceId = "s26", updatedAt = now))
        store.saveEvent(event(1, "sleep", now - 3_600_000, null))
        RunningTimers.update(context, store, now)
        assertEquals(1, shown().size)

        assertEquals(true, RunningTimers.stop(context, id(1), store) { now + 1_000 })
        assertEquals(now + 1_000, store.latest(kid, "sleep")?.endedAt)
        assertEquals(emptyList(), store.running(kid))
        RunningTimers.update(context, store, now)
        assertEquals(0, shown().size)

        // Already stopped (on the other phone, say): nothing to do.
        assertEquals(false, RunningTimers.stop(context, id(1), store) { now + 2_000 })
        assertEquals(false, RunningTimers.stop(context, id(99), store) { now + 2_000 })
    }

    @Test
    fun overADayStopAsksWhenItEndedAndNeverCrashes() = runTest {
        store.saveChild(Child(id = kid, name = "Alex", deviceId = "s26", updatedAt = now))
        store.saveEvent(event(1, "sleep", now - 30 * 3_600_000L, null))
        RunningTimers.update(context, store, now)
        // The notification says so, and its Stop opens the window that asks when it ended.
        assertEquals(context.getString(org.vetalguru.babylog.R.string.long_timer_notice), shown().values.single().extras.getString("android.text"))
        val stop = shadowOf(shown().values.single().actions.single().actionIntent)
        assertEquals(LongTimerActivity::class.java.name, stop.savedIntent.component?.className)
        assertEquals(id(1), stop.savedIntent.getStringExtra(LongTimerActivity.EXTRA_EVENT))
        // An older notification's Stop (a broadcast) ends nothing and keeps the record running.
        assertEquals(false, RunningTimers.stop(context, id(1), store) { now })
        assertEquals(listOf(id(1)), store.running(kid).map { it.id })
    }

    @Test
    fun walkAndBothBreastsHaveTheirNames() = runTest {
        store.saveChild(Child(id = kid, name = "Alex", deviceId = "s26", updatedAt = now))
        assertEquals("Walk", RunningTimers.title(context, event(1, "walk", now, null)))
        assertEquals("Breast, both", RunningTimers.title(context, event(2, "feeding", now, null, """{"kind":"breast","side":"both"}""")))
        assertEquals("Feeding", RunningTimers.title(context, event(3, "feeding", now, null, """{"kind":"formula"}""")))
    }

    @Test
    fun noChildOrNoPermissionShowsNothing() = runTest {
        RunningTimers.update(context, store, now)
        assertEquals(0, shown().size)

        store.saveChild(Child(id = kid, name = "Alex", deviceId = "s26", updatedAt = now))
        store.saveEvent(event(1, "sleep", now - 3_600_000, null))
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        RunningTimers.update(context, store, now)
        assertEquals(0, shown().size)
    }

    @Test
    fun stopReceiverIgnoresOtherIntents() {
        // A broadcast without the action or the event id does nothing (and doesn't crash).
        RunningTimers.StopReceiver().onReceive(context, Intent("other"))
        RunningTimers.StopReceiver().onReceive(context, Intent(RunningTimers.ACTION_STOP))
    }

    @Test
    fun sleepTileState() = runTest {
        assertEquals(SleepTile.View(Tile.STATE_UNAVAILABLE, null), SleepTile.view(false, null))
        assertEquals(SleepTile.View(Tile.STATE_INACTIVE, null), SleepTile.view(true, null))
        assertEquals(SleepTile.View(Tile.STATE_ACTIVE, 5L), SleepTile.view(true, 5L))

        assertEquals(Tile.STATE_UNAVAILABLE, SleepTile.load(context, store).state)
        store.saveChild(Child(id = kid, name = "Alex", deviceId = "s26", updatedAt = now))
        assertEquals(Tile.STATE_INACTIVE, SleepTile.load(context, store).state)
        store.saveEvent(event(1, "sleep", now - 60_000, null))
        assertEquals(SleepTile.View(Tile.STATE_ACTIVE, now - 60_000), SleepTile.load(context, store))
    }
}

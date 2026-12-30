package org.vetalguru.babylog.timer

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.vetalguru.babylog.MainActivity
import org.vetalguru.babylog.R
import org.vetalguru.babylog.backup.AutoBackupWorker
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.Recorder
import org.vetalguru.babylog.record.TooLongException
import org.vetalguru.babylog.record.tooLong
import org.vetalguru.babylog.reminder.FeedingReminder
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.sync.SyncWorker
import org.vetalguru.babylog.widget.BabyWidget

/**
 * A quiet notification for each timer running now (feeding, sleep, walk),
 * whichever phone started it: it counts up on its own and has a Stop button.
 * It goes away when the timer stops, on this phone or after a sync.
 */
object RunningTimers {
    const val CHANNEL = "running_timers"
    const val ACTION_STOP = "org.vetalguru.babylog.timer.STOP"
    const val EXTRA_EVENT = "event_id"

    /** One notification per timer type, so a timer keeps its place. */
    val TYPES = listOf("feeding", "sleep", "walk")
    private const val FIRST_ID = 100

    fun notificationId(type: String): Int = FIRST_ID + TYPES.indexOf(type)

    /** The notification's title: the timer's name, with the breast's side for a feeding. */
    fun title(context: Context, e: Event): String = context.getString(
        when (e.type) {
            "sleep" -> R.string.now_sleep

            "walk" -> R.string.now_walk

            else -> when (side(e)) {
                "left" -> R.string.desc_breast_left
                "right" -> R.string.desc_breast_right
                "both" -> R.string.desc_breast_both
                else -> R.string.now_feeding
            }
        },
    )

    private fun side(e: Event): String? = runCatching { e.payload.jsonObject["side"]?.jsonPrimitive?.content }.getOrNull()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** [update] in the background, from code that is not a coroutine. */
    fun refresh(context: Context) {
        val app = context.applicationContext
        scope.launch { update(app) }
    }

    /** Shows a notification for each running timer of the child this phone shows; removes the rest. */
    suspend fun update(context: Context, store: LocalStore = store(context), nowMs: Long = System.currentTimeMillis()) {
        val manager = context.getSystemService(NotificationManager::class.java)
        val child = store.currentChild(Settings(context).currentChildId)
        val running = child?.let { store.running(it.id) }.orEmpty().filter { it.type in TYPES }
        val shown = running.groupBy { it.type }.mapValues { (_, es) -> es.minBy { it.startedAt } }
        for (type in TYPES) {
            val e = shown[type]
            if (e == null || !FeedingReminder.allowed(context)) {
                manager.cancel(notificationId(type))
            } else {
                createChannel(context)
                manager.notify(notificationId(type), build(context, child?.name.orEmpty(), e, nowMs))
            }
        }
    }

    private fun build(context: Context, childName: String, e: Event, nowMs: Long): Notification {
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        // Over a day it can't end now: Stop opens the window that asks when it ended.
        val long = tooLong(e, nowMs)
        val stop = if (long) {
            LongTimerActivity.open(context, e.id, notificationId(e.type))
        } else {
            PendingIntent.getBroadcast(
                context,
                notificationId(e.type),
                Intent(context, StopReceiver::class.java).setAction(ACTION_STOP).putExtra(EXTRA_EVENT, e.id),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        }
        return NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title(context, e))
            .setContentText(if (long) context.getString(R.string.long_timer_notice) else childName)
            .setWhen(e.startedAt)
            .setShowWhen(true)
            .setUsesChronometer(true)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_STOPWATCH)
            .setContentIntent(open)
            .addAction(0, context.getString(R.string.timer_stop), stop)
            .build()
    }

    private fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, context.getString(R.string.timer_channel), NotificationManager.IMPORTANCE_LOW)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun store(context: Context) = LocalStore(BabyDatabase.get(context)) { System.currentTimeMillis() }

    /**
     * Stops the timer [eventId] if it still runs, as the app's Stop button
     * does. False when it was already stopped (on the other phone, say).
     */
    suspend fun stop(
        context: Context,
        eventId: String,
        store: LocalStore = store(context),
        now: () -> Long = { System.currentTimeMillis() },
    ): Boolean {
        val settings = Settings(context)
        val child = store.currentChild(settings.currentChildId) ?: return false
        val e = store.running(child.id).firstOrNull { it.id == eventId } ?: return false
        return try {
            Recorder(store, now).stop(e)
            true
        } catch (_: TooLongException) {
            // Over a day (the notification was made before): show it again, with Stop asking when it ended.
            update(context, store, now())
            false
        }
    }

    /** The Stop button of a timer's notification. */
    class StopReceiver : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != ACTION_STOP) return
            val id = intent.getStringExtra(EXTRA_EVENT) ?: return
            val pending = goAsync()
            scope.launch {
                try {
                    stop(context, id)
                    SyncWorker.syncSoon(context)
                    // Without a server only the automatic copy keeps it safe.
                    AutoBackupWorker.soon(context)
                    BabyWidget.refresh(context)
                } finally {
                    pending.finish()
                }
            }
        }
    }
}

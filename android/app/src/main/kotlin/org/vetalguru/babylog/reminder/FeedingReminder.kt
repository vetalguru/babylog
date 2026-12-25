package org.vetalguru.babylog.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.util.Date
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.vetalguru.babylog.MainActivity
import org.vetalguru.babylog.R
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.record.TimeAgo
import org.vetalguru.babylog.settings.Settings

/**
 * "Time to feed": a notification a set time after the start of the last
 * feeding, on this phone. It follows the records of both phones (it is
 * planned again after every change and every sync) and comes once per
 * feeding.
 */
object FeedingReminder {
    private const val SHORTEST = 90
    private const val LONGEST = 240
    private const val STEP = 30

    /** The choices offered in the app, in minutes: off, then 1 h 30 min to 4 hours by half hours (newborns eat often). */
    val CHOICES = listOf(0) + (SHORTEST..LONGEST step STEP)

    const val CHANNEL = "feeding_reminder"
    private const val WORK = "feeding-reminder"
    private const val NOTIFICATION_ID = 1

    /**
     * When to remind: [intervalMin] after [lastFeeding], unless it is off,
     * there is no feeding yet, or this feeding was already reminded of.
     */
    fun due(lastFeeding: Long?, intervalMin: Int, remindedFor: Long): Long? {
        if (intervalMin <= 0 || lastFeeding == null || lastFeeding == remindedFor) return null
        return lastFeeding + intervalMin * MINUTE
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** [schedule] in the background, from code that is not a coroutine. */
    fun reschedule(context: Context) {
        scope.launch { schedule(context.applicationContext) }
    }

    /** Plans the reminder again from the records and the setting; replaces the old plan. */
    suspend fun schedule(context: Context, store: LocalStore = store(context), now: Long = System.currentTimeMillis()) {
        val settings = Settings(context)
        val at = due(lastFeeding(store, settings.currentChildId), settings.feedingReminderMinutes, settings.remindedForFeeding)
        val work = WorkManager.getInstance(context)
        if (at == null) {
            work.cancelUniqueWork(WORK)
            return
        }
        val req = OneTimeWorkRequestBuilder<Worker>().setInitialDelay((at - now).coerceAtLeast(0), TimeUnit.MILLISECONDS).build()
        work.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, req)
    }

    /**
     * Shows the reminder if it is due at [now] and was not shown for this
     * feeding yet. True when it was shown.
     */
    suspend fun remindIfDue(context: Context, store: LocalStore = store(context), now: Long = System.currentTimeMillis()): Boolean {
        val settings = Settings(context)
        val last = lastFeeding(store, settings.currentChildId) ?: return false
        val at = due(last, settings.feedingReminderMinutes, settings.remindedForFeeding) ?: return false
        if (at > now) return false
        settings.remindedForFeeding = last
        if (!allowed(context)) return false
        val time = DateFormat.getTimeFormat(context).format(Date(last))
        val text = context.getString(R.string.reminder_text, TimeAgo.of(now - last).text(context.resources), time)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        createChannel(context)
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.reminder_title))
            .setContentText(text)
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        context.getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, n)
        return true
    }

    /** Notifications need the user's yes from Android 13 on. */
    fun allowed(context: Context): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL, context.getString(R.string.reminder_channel), NotificationManager.IMPORTANCE_HIGH)
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private suspend fun lastFeeding(store: LocalStore, childId: String?): Long? {
        val child = store.currentChild(childId) ?: return null
        return store.latest(child.id, "feeding")?.startedAt
    }

    private fun store(context: Context) = LocalStore(BabyDatabase.get(context)) { System.currentTimeMillis() }

    private const val MINUTE = 60_000L

    /** Runs when the reminder is due. */
    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            remindIfDue(applicationContext)
            return Result.success()
        }
    }
}

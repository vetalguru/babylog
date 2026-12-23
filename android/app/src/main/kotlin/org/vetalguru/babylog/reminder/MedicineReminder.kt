package org.vetalguru.babylog.reminder

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.vetalguru.babylog.MainActivity
import org.vetalguru.babylog.R
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.ui.nameOf

/**
 * "Medicine not given today": once a day at a set hour, on this phone, when
 * the child has had a medicine before (daily drops) and none is recorded
 * today by either phone.
 */
object MedicineReminder {
    /** Off, then the hours offered in the app: morning, noon, evening, night. */
    @Suppress("MagicNumber")
    val CHOICES = listOf(OFF, 9, 12, 18, 21)

    const val OFF = -1
    const val CHANNEL = "medicine_reminder"
    private const val WORK = "medicine-reminder"
    private const val NOTIFICATION_ID = 2

    /** The next time the reminder hour comes, today or tomorrow, on the wall clock. */
    fun nextHour(now: Long, zone: ZoneId, hour: Int): Long {
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val at = today.atTime(LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()
        return if (at > now) at else today.plusDays(1).atTime(LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()
    }

    /**
     * True when the reminder should show at [now]: it is on, the hour has come
     * today, there was a medicine before today and none today, and today's
     * reminder has not been shown.
     */
    fun due(now: Long, zone: ZoneId, hour: Int, lastMedicine: Long?, remindedDay: String): Boolean {
        if (hour == OFF || lastMedicine == null) return false
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val start = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val at = today.atTime(LocalTime.of(hour, 0)).atZone(zone).toInstant().toEpochMilli()
        return now >= at && lastMedicine < start && remindedDay != today.toString()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun reschedule(context: Context) {
        scope.launch { schedule(context.applicationContext) }
    }

    /** Plans the next check: now if one is due, otherwise at the next reminder hour. */
    suspend fun schedule(
        context: Context,
        store: LocalStore = store(context),
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ) {
        val settings = Settings(context)
        val hour = settings.medicineReminderHour
        val work = WorkManager.getInstance(context)
        if (hour == OFF) {
            work.cancelUniqueWork(WORK)
            return
        }
        val last = lastMedicine(store, settings.currentChildId)?.startedAt
        val at = if (due(now, zone, hour, last, settings.remindedMedicineDay)) now else nextHour(now, zone, hour)
        val req = OneTimeWorkRequestBuilder<Worker>().setInitialDelay(at - now, TimeUnit.MILLISECONDS).build()
        work.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, req)
    }

    /** Shows the reminder when [due]; true when it was shown. */
    suspend fun remindIfDue(
        context: Context,
        store: LocalStore = store(context),
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        val settings = Settings(context)
        val last = lastMedicine(store, settings.currentChildId)
        if (!due(now, zone, settings.medicineReminderHour, last?.startedAt, settings.remindedMedicineDay)) return false
        settings.remindedMedicineDay = Instant.ofEpochMilli(now).atZone(zone).toLocalDate().toString()
        if (!FeedingReminder.allowed(context)) return false
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.medicine_reminder_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.medicine_reminder_title))
            .setContentText(context.getString(R.string.medicine_reminder_text, last?.let { nameOf(it) } ?: ""))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        manager.notify(NOTIFICATION_ID, n)
        return true
    }

    private suspend fun lastMedicine(store: LocalStore, childId: String?) =
        store.currentChild(childId)?.let { store.latest(it.id, "medicine") }

    private fun store(context: Context) = LocalStore(BabyDatabase.get(context)) { System.currentTimeMillis() }

    /** Runs at the reminder hour: reminds if due, then plans the next day. */
    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            remindIfDue(applicationContext)
            schedule(applicationContext)
            return Result.success()
        }
    }
}

/** "Remind about the medicine": off or at a set hour, kept on this phone. */
@Composable
fun MedicineReminderSettings(modifier: Modifier, onChanged: (Context) -> Unit = { MedicineReminder.reschedule(it) }) {
    val context = LocalContext.current
    val settings = remember { Settings(context) }
    var hour by remember { mutableIntStateOf(settings.medicineReminderHour) }
    var denied by remember { mutableStateOf(false) }
    var asked by remember { mutableIntStateOf(MedicineReminder.OFF) }
    fun set(h: Int) {
        settings.medicineReminderHour = h
        hour = h
        onChanged(context)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        denied = !ok
        set(asked)
    }
    Card(modifier) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.medicine_reminder_setting), style = MaterialTheme.typography.titleMedium)
            for (row in MedicineReminder.CHOICES.chunked(MEDICINE_CHIPS_PER_ROW)) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (h in row) {
                        FilterChip(
                            hour == h,
                            {
                                val needsYes = h != MedicineReminder.OFF && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    !FeedingReminder.allowed(context)
                                if (needsYes) {
                                    asked = h
                                    permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    set(h)
                                }
                            },
                            label = { Text(hourLabel(h)) },
                            modifier = Modifier.testTag("medicine_reminder_$h"),
                        )
                    }
                }
            }
            Text(stringResource(R.string.medicine_reminder_hint), style = MaterialTheme.typography.bodySmall)
            if (denied) Text(stringResource(R.string.reminder_denied), color = MaterialTheme.colorScheme.error)
        }
    }
}

private const val MEDICINE_CHIPS_PER_ROW = 3

/** "Off" or "09:00". */
@Composable
private fun hourLabel(h: Int): String =
    if (h == MedicineReminder.OFF) stringResource(R.string.reminder_off) else String.format(Locale.ROOT, "%02d:00", h)

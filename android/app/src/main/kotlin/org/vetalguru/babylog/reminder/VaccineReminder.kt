package org.vetalguru.babylog.reminder

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.vetalguru.babylog.MainActivity
import org.vetalguru.babylog.R
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.record.VaccinePlan
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.ui.seriesRes

/**
 * "A vaccination is due": once for each planned dose of the current child,
 * at 10:00 on the day its age comes (or the first check after), on this
 * phone, unless that dose is already recorded.
 */
object VaccineReminder {
    const val CHANNEL = "vaccine_reminder"
    const val HOUR = 10
    private const val WORK = "vaccine-reminder"
    private const val NOTIFICATION_ID = 3

    /** The doses to remind about now: due, not given, not yet reminded. */
    fun toRemind(plan: List<VaccinePlan.Item>, childId: String, reminded: Set<String>): List<VaccinePlan.Item> =
        plan.filter { it.state == VaccinePlan.State.DUE && key(childId, it.dose) !in reminded }

    fun key(childId: String, dose: VaccinePlan.Dose) = "$childId:${dose.id}"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun reschedule(context: Context) {
        scope.launch { schedule(context.applicationContext) }
    }

    /** Plans the next check at the next 10:00, or none when the reminder is off. */
    fun schedule(context: Context, now: Long = System.currentTimeMillis(), zone: ZoneId = ZoneId.systemDefault()) {
        val work = WorkManager.getInstance(context)
        if (!Settings(context).vaccineReminder) {
            work.cancelUniqueWork(WORK)
            return
        }
        val at = MedicineReminder.nextHour(now, zone, HOUR)
        val req = OneTimeWorkRequestBuilder<Worker>().setInitialDelay(at - now, TimeUnit.MILLISECONDS).build()
        work.enqueueUniqueWork(WORK, ExistingWorkPolicy.REPLACE, req)
    }

    /** Shows one notification for the doses due and not reminded; true when shown. */
    suspend fun remindIfDue(
        context: Context,
        store: LocalStore = LocalStore(BabyDatabase.get(context)) { System.currentTimeMillis() },
        now: Long = System.currentTimeMillis(),
        zone: ZoneId = ZoneId.systemDefault(),
    ): Boolean {
        val settings = Settings(context)
        if (!settings.vaccineReminder) return false
        val child = store.currentChild(settings.currentChildId) ?: return false
        val plan = VaccinePlan.items(child.birthDate, child.sex, store.ofType(child.id, "vaccine"), now, zone)
        val due = toRemind(plan, child.id, settings.remindedVaccines)
        if (due.isEmpty()) return false
        settings.remindedVaccines = settings.remindedVaccines + due.map { key(child.id, it.dose) }
        if (!FeedingReminder.allowed(context)) return false
        val names = due.joinToString(", ") {
            context.getString(R.string.plan_dose, context.getString(seriesRes(it.dose.series)), it.dose.number)
        }
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.plan_channel), NotificationManager.IMPORTANCE_DEFAULT),
        )
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(context.getString(R.string.plan_reminder_title, child.name))
            .setContentText(names)
            .setStyle(NotificationCompat.BigTextStyle().bigText(names))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        manager.notify(NOTIFICATION_ID, n)
        return true
    }

    /** Runs at 10:00: reminds if due, then plans the next day. */
    class Worker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            remindIfDue(applicationContext)
            schedule(applicationContext)
            return Result.success()
        }
    }
}

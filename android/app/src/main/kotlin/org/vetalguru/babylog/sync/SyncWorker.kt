package org.vetalguru.babylog.sync

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.IOException
import java.net.HttpURLConnection
import java.util.concurrent.TimeUnit
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.net.ApiClient
import org.vetalguru.babylog.net.ApiException
import org.vetalguru.babylog.net.SyncEngine
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.babylog.reminder.FeedingReminder
import org.vetalguru.babylog.reminder.MedicineReminder
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.widget.BabyWidget

/**
 * Syncs in the background, also when the app is closed or the phone was
 * offline when a record was made. No network: WorkManager waits for one.
 * The server unreachable: retry with backoff. The server refusing: stop,
 * because retrying the same request would get the same answer.
 */
class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val settings = Settings(applicationContext)
        val session = settings.session ?: return Result.success()
        val store = LocalStore(BabyDatabase.get(applicationContext)) { System.currentTimeMillis() }
        val api = ApiClient(session.serverUrl, token = { settings.session?.token })
        return try {
            SyncEngine(store, api, PhotoFiles.of(applicationContext)).run()
            // Records from the other phone may have come in.
            BabyWidget.refresh(applicationContext)
            FeedingReminder.schedule(applicationContext, store)
            MedicineReminder.schedule(applicationContext, store)
            Result.success()
        } catch (e: ApiException) {
            Log.w(TAG, "sync refused: ${e.message}")
            if (e.status >= HttpURLConnection.HTTP_INTERNAL_ERROR) Result.retry() else Result.failure()
        } catch (e: IOException) {
            Log.i(TAG, "sync later: ${e.message}")
            Result.retry()
        }
    }

    companion object {
        private const val TAG = "babylog.sync"
        private const val PERIOD_MINUTES = 15L
        private const val BACKOFF_SECONDS = 30L
        const val PERIODIC = "sync-periodic"
        const val SOON = "sync-soon"

        private val online = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

        /** Every 15 minutes (Android's minimum), while online. */
        fun schedulePeriodic(context: Context) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(PERIOD_MINUTES, TimeUnit.MINUTES)
                .setConstraints(online)
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        /** As soon as there is a network: after a record, at start, after sign-in. */
        fun syncSoon(context: Context) {
            val req = OneTimeWorkRequestBuilder<SyncWorker>()
                .setConstraints(online)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(SOON, ExistingWorkPolicy.REPLACE, req)
        }

        fun cancelAll(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(PERIODIC)
            WorkManager.getInstance(context).cancelUniqueWork(SOON)
        }
    }
}

package org.vetalguru.babylog.backup

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import java.io.IOException
import java.time.ZoneId
import java.util.concurrent.TimeUnit
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.babylog.settings.Settings

/**
 * Writes the automatic copy in the background: a minute after a change
 * (several changes in a row make one copy), at start, and every 6 hours.
 * No network needed. A failure is kept for the app to show; the next run
 * tries again.
 */
class AutoBackupWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        runNow(applicationContext)
        return Result.success()
    }

    companion object {
        private const val TAG = "babylog.backup"
        private const val PERIOD_HOURS = 6L
        private const val SOON_SECONDS = 60L
        const val PERIODIC = "backup-periodic"
        const val SOON = "backup-soon"

        /** The copy for the phone's folder, or null when none was picked. */
        fun of(context: Context, prefs: BackupPrefs = BackupPrefs(context)): AutoBackup? {
            val tree = prefs.folder ?: return null
            val store = LocalStore(BabyDatabase.get(context)) { System.currentTimeMillis() }
            val folder = SafFolder(context.contentResolver, Uri.parse(tree))
            val device = Settings(context).deviceId
            return AutoBackup(store.backups(), PhotoFiles.of(context), folder, device, {
                System.currentTimeMillis()
            }, ZoneId.systemDefault())
        }

        /** One run now; true when the copy is current. */
        suspend fun runNow(context: Context): Boolean {
            val prefs = BackupPrefs(context)
            val backup = of(context, prefs) ?: return false
            return try {
                val saved = backup.run(prefs.hash)
                prefs.succeeded(System.currentTimeMillis(), saved.hash)
                true
            } catch (e: IOException) {
                Log.w(TAG, "copy failed: ${e.message}")
                prefs.failed(e.message ?: "the folder can't be reached")
                false
            }
        }

        /** Every 6 hours, also when the app is closed. */
        fun schedule(context: Context) {
            val req = PeriodicWorkRequestBuilder<AutoBackupWorker>(PERIOD_HOURS, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(PERIODIC, ExistingPeriodicWorkPolicy.KEEP, req)
        }

        /** A minute after a change; a newer change moves it on. */
        fun soon(context: Context) {
            if (BackupPrefs(context).folder == null) return
            schedule(context)
            val req = OneTimeWorkRequestBuilder<AutoBackupWorker>().setInitialDelay(SOON_SECONDS, TimeUnit.SECONDS).build()
            WorkManager.getInstance(context).enqueueUniqueWork(SOON, ExistingWorkPolicy.REPLACE, req)
        }
    }
}

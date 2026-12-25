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
 * (several changes in a row make one copy; 10 minutes for a big copy), at
 * start, and every 6 hours.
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
        private const val BIG_DELAY_MINUTES = 10L

        /** A copy over this size before compression (about two years of records) is written less often. */
        const val BIG_BYTES = 8_000_000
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
                prefs.succeeded(System.currentTimeMillis(), saved.hash, saved.size)
                saved.drop?.let { (before, now) -> prefs.dropped(before, now) }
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

        /**
         * A minute after a change, a newer change moving it on. A big copy
         * (years of records) waits [BIG_DELAY_MINUTES] from the first change
         * instead and takes in the changes made meanwhile.
         */
        fun soon(context: Context) {
            val prefs = BackupPrefs(context)
            if (prefs.folder == null) return
            schedule(context)
            val big = prefs.size > BIG_BYTES
            val req = OneTimeWorkRequestBuilder<AutoBackupWorker>()
                .setInitialDelay(if (big) TimeUnit.MINUTES.toSeconds(BIG_DELAY_MINUTES) else SOON_SECONDS, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(SOON, if (big) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE, req)
        }
    }
}

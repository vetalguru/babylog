package org.vetalguru.babylog.timer

import android.annotation.SuppressLint
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.text.format.DateFormat
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.vetalguru.babylog.R
import org.vetalguru.babylog.backup.AutoBackupWorker
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.record.TooLongException
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.sync.SyncWorker
import org.vetalguru.babylog.widget.BabyWidget

/**
 * A Quick Settings tile that starts or ends sleep for the child this phone
 * shows, the same as the widget's button: on while the child sleeps, with
 * the time the sleep began.
 */
class SleepTile : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onStartListening() {
        scope.launch { show(load(applicationContext)) }
    }

    override fun onClick() {
        scope.launch {
            try {
                BabyWidget.act(applicationContext, BabyWidget.ACTION_SLEEP)
            } catch (e: TooLongException) {
                // Over a day: open the window that asks when the sleep ended.
                withContext(Dispatchers.Main) { askWhenItEnded(e.event.id) }
                return@launch
            }
            SyncWorker.syncSoon(applicationContext)
            // Without a server only the automatic copy keeps it safe.
            AutoBackupWorker.soon(applicationContext)
            BabyWidget.refresh(applicationContext)
            show(load(applicationContext))
        }
    }

    // startActivityAndCollapse(Intent) only below Android 14, where the PendingIntent form is missing.
    @Suppress("DEPRECATION")
    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun askWhenItEnded(eventId: String) {
        val pending = LongTimerActivity.open(this, eventId, LONG_SLEEP_TILE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startActivityAndCollapse(pending)
        } else {
            startActivityAndCollapse(
                Intent(this, LongTimerActivity::class.java)
                    .putExtra(LongTimerActivity.EXTRA_EVENT, eventId)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    private suspend fun show(view: View) = withContext(Dispatchers.Main) {
        val tile = qsTile ?: return@withContext
        tile.state = view.state
        tile.label = getString(R.string.tile_sleep)
        tile.contentDescription = getString(R.string.tile_sleep_desc)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = view.since?.let { DateFormat.getTimeFormat(this@SleepTile).format(Date(it)) }
        }
        tile.updateTile()
    }

    /** What the tile shows: off, on since a time, or unavailable before a child is added. */
    data class View(val state: Int, val since: Long?)

    companion object {
        private const val LONG_SLEEP_TILE = 104

        fun view(hasChild: Boolean, sleepingSince: Long?): View = when {
            !hasChild -> View(Tile.STATE_UNAVAILABLE, null)
            sleepingSince != null -> View(Tile.STATE_ACTIVE, sleepingSince)
            else -> View(Tile.STATE_INACTIVE, null)
        }

        suspend fun load(context: Context, store: LocalStore = LocalStore(BabyDatabase.get(context)) { System.currentTimeMillis() }): View {
            val child = store.currentChild(Settings(context).currentChildId) ?: return view(false, null)
            return view(true, store.running(child.id).firstOrNull { it.type == "sleep" }?.startedAt)
        }

        /** Asks the system to redraw the tile after a change made elsewhere. */
        fun requestUpdate(context: Context) {
            runCatching { requestListeningState(context, ComponentName(context, SleepTile::class.java)) }
        }
    }
}

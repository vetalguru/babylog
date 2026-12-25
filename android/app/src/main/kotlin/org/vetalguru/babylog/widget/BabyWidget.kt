package org.vetalguru.babylog.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews
import java.util.Date
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.vetalguru.babylog.MainActivity
import org.vetalguru.babylog.R
import org.vetalguru.babylog.backup.AutoBackupWorker
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.record.Recorder
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.sync.SyncWorker
import org.vetalguru.babylog.timer.RunningTimers
import org.vetalguru.babylog.timer.SleepTile

/**
 * The home screen widget: last feeding, sleep and diaper, the sleep running
 * now, and two buttons that record without opening the app (a wet diaper;
 * sleep starts or ends). Updated after every change in the app, after each
 * sync, and by the system every 30 minutes.
 */
class BabyWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        background { render(context, manager, ids, WidgetModel.load(store(context), Settings(context).currentChildId)) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == ACTION_WET || action == ACTION_SLEEP) {
            background {
                act(context, action)
                SyncWorker.syncSoon(context)
                // Without a server only the automatic copy keeps it safe.
                AutoBackupWorker.soon(context)
                refresh(context)
            }
        } else {
            super.onReceive(context, intent)
        }
    }

    private fun background(block: suspend () -> Unit) {
        val pending = goAsync()
        scope.launch {
            try {
                block()
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_WET = "org.vetalguru.babylog.widget.WET"
        const val ACTION_SLEEP = "org.vetalguru.babylog.widget.SLEEP"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        private fun store(context: Context) = LocalStore(BabyDatabase.get(context)) { System.currentTimeMillis() }

        /** Redraws every widget on the home screens and the running-timer notifications; call after a change. */
        fun refresh(context: Context) {
            RunningTimers.refresh(context)
            SleepTile.requestUpdate(context)
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, BabyWidget::class.java))
            if (ids.isEmpty()) return
            scope.launch { render(context, manager, ids, WidgetModel.load(store(context), Settings(context).currentChildId)) }
        }

        fun render(context: Context, manager: AppWidgetManager, ids: IntArray, model: WidgetModel) {
            val views = views(context, model, System.currentTimeMillis(), SystemClock.elapsedRealtime())
            ids.forEach { manager.updateAppWidget(it, views) }
        }

        /** The widget's views for [model]; [nowMs] and [elapsedMs] place the running sleep's counter. */
        fun views(context: Context, model: WidgetModel, nowMs: Long, elapsedMs: Long): RemoteViews {
            val v = RemoteViews(context.packageName, R.layout.widget_baby)
            v.setOnClickPendingIntent(R.id.widget_root, openApp(context))
            if (model.childId == null) {
                v.setTextViewText(R.id.widget_title, context.getString(R.string.widget_no_child))
                listOf(R.id.widget_feeding, R.id.widget_sleep, R.id.widget_diaper, R.id.widget_buttons, R.id.widget_sleeping)
                    .forEach { v.setViewVisibility(it, View.GONE) }
                return v
            }
            v.setTextViewText(R.id.widget_title, model.childName)
            val feeding = line(context, R.string.widget_feeding, model.last["feeding"], nowMs)
            val next = model.nextBreast?.let {
                context.getString(
                    R.string.widget_next_breast,
                    context.getString(
                        if (it ==
                            "left"
                        ) {
                            R.string.next_side_left
                        } else {
                            R.string.next_side_right
                        },
                    ),
                )
            }
            v.setTextViewText(R.id.widget_feeding, listOfNotNull(feeding, next).joinToString(" · "))
            v.setTextViewText(R.id.widget_diaper, line(context, R.string.widget_diaper, model.last["diaper"], nowMs))
            val since = model.sleepingSince
            if (since != null) {
                v.setViewVisibility(R.id.widget_sleep, View.GONE)
                v.setViewVisibility(R.id.widget_sleeping, View.VISIBLE)
                // The counter runs on its own: base = when the sleep began, on the elapsed-time clock.
                v.setChronometer(R.id.widget_sleeping, elapsedMs - (nowMs - since), context.getString(R.string.widget_sleeping), true)
                v.setTextViewText(R.id.widget_sleep_button, context.getString(R.string.widget_wake))
            } else {
                v.setViewVisibility(R.id.widget_sleep, View.VISIBLE)
                v.setViewVisibility(R.id.widget_sleeping, View.GONE)
                v.setChronometer(R.id.widget_sleeping, elapsedMs, null, false)
                v.setTextViewText(R.id.widget_sleep, line(context, R.string.widget_sleep, model.last["sleep"], nowMs))
                v.setTextViewText(R.id.widget_sleep_button, context.getString(R.string.widget_sleep_start))
            }
            v.setOnClickPendingIntent(R.id.widget_wet_button, action(context, ACTION_WET))
            v.setOnClickPendingIntent(R.id.widget_sleep_button, action(context, ACTION_SLEEP))
            return v
        }

        /** The time of [at], with the day when it isn't today, so yesterday's record doesn't read as today's. */
        private fun line(context: Context, label: Int, at: Long?, nowMs: Long): String = context.getString(
            label,
            at?.let {
                if (sameDay(it, nowMs)) {
                    DateFormat.getTimeFormat(context).format(Date(it))
                } else {
                    DateUtils.formatDateTime(
                        context,
                        it,
                        DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_ABBREV_MONTH or DateUtils.FORMAT_SHOW_TIME,
                    )
                }
            } ?: "—",
        )

        private fun sameDay(a: Long, b: Long): Boolean {
            val zone = java.time.ZoneId.systemDefault()
            return java.time.Instant.ofEpochMilli(a).atZone(zone).toLocalDate() ==
                java.time.Instant.ofEpochMilli(b).atZone(zone).toLocalDate()
        }

        private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )

        private fun action(context: Context, name: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            name.hashCode(),
            Intent(context, BabyWidget::class.java).setAction(name),
            PendingIntent.FLAG_IMMUTABLE,
        )

        /** What a widget button does: the same as the app's buttons. */
        suspend fun act(
            context: Context,
            action: String,
            store: LocalStore = store(context),
            now: () -> Long = { System.currentTimeMillis() },
        ) {
            val settings = Settings(context)
            val child = store.currentChild(settings.currentChildId) ?: return
            val recorder = Recorder(store, settings.deviceId, now)
            when (action) {
                ACTION_WET -> recorder.diaper(child.id, wet = true, dirty = false)

                ACTION_SLEEP -> {
                    val sleep = store.running(child.id).firstOrNull { it.type == "sleep" }
                    if (sleep != null) recorder.stop(sleep) else recorder.startSleep(child.id)
                }
            }
        }
    }
}

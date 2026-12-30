package org.vetalguru.babylog.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.vetalguru.babylog.MainActivity
import org.vetalguru.babylog.R
import org.vetalguru.babylog.backup.AutoBackupWorker
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.record.Age
import org.vetalguru.babylog.record.BreastSide
import org.vetalguru.babylog.record.Recorder
import org.vetalguru.babylog.record.TooLongException
import org.vetalguru.babylog.reminder.FeedingReminder
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.sync.SyncWorker
import org.vetalguru.babylog.timer.LongTimerActivity
import org.vetalguru.babylog.timer.RunningTimers
import org.vetalguru.babylog.timer.SleepTile

/**
 * The home screen widget: big buttons, each in its record's colour with an
 * icon, that record without opening the app, for a night with one free hand:
 * a breast (starts, switches or stops the feeding; the side to offer next
 * stands out), formula (asks how many millilitres in a small window), sleep
 * (starts or ends), a wet or a dirty diaper. Beside the child's name, only while one runs, the
 * feeding or the sleep with its time counting on its own. The summary lives in the app.
 * Updated after every change in the app, after each sync, and by the system
 * every 30 minutes.
 */
class BabyWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        background { render(context, manager, ids, WidgetModel.load(store(context), Settings(context).currentChildId)) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action in ACTIONS) {
            background {
                try {
                    act(context, action!!)
                } catch (_: TooLongException) {
                    // Over a day, and the widget was drawn before: draw it again, its button now asks when it ended.
                }
                changed(context)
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
        const val ACTION_DIRTY = "org.vetalguru.babylog.widget.DIRTY"
        const val ACTION_SLEEP = "org.vetalguru.babylog.widget.SLEEP"
        const val ACTION_LEFT = "org.vetalguru.babylog.widget.LEFT"
        const val ACTION_RIGHT = "org.vetalguru.babylog.widget.RIGHT"

        // Request codes of the buttons that open the window for a timer over a day.
        private const val LONG_SLEEP = 101
        private const val LONG_LEFT = 102
        private const val LONG_RIGHT = 103
        private val ACTIONS = setOf(ACTION_WET, ACTION_DIRTY, ACTION_SLEEP, ACTION_LEFT, ACTION_RIGHT)
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** After a change made away from the app: sync, the automatic copy, the reminder, the widget and the notifications. */
        fun afterChange(context: Context) = changed(context)

        /** After a record from the widget: sync, the automatic copy, the reminder and the widget itself. */
        private fun changed(context: Context) {
            SyncWorker.syncSoon(context)
            // Without a server only the automatic copy keeps it safe.
            AutoBackupWorker.soon(context)
            FeedingReminder.reschedule(context)
            refresh(context)
        }

        /** Records a bottle of [ml] millilitres of formula, picked in [FormulaActivity]. */
        fun formula(context: Context, ml: Int) {
            val app = context.applicationContext
            scope.launch {
                recordFormula(app, ml)
                changed(app)
            }
        }

        /** The bottle of formula itself, for the child chosen in the app. */
        suspend fun recordFormula(
            context: Context,
            ml: Int,
            store: LocalStore = store(context),
            now: () -> Long = { System.currentTimeMillis() },
        ) {
            val settings = Settings(context)
            val child = store.currentChild(settings.currentChildId) ?: return
            Recorder(store, now).bottle(child.id, Recorder.Bottle.FORMULA, ml)
        }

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

        /** The widget's views for [model]; [nowMs] and [elapsedMs] place the running counters. */
        fun views(context: Context, model: WidgetModel, nowMs: Long, elapsedMs: Long): RemoteViews {
            val v = RemoteViews(context.packageName, R.layout.widget_baby)
            v.setOnClickPendingIntent(R.id.widget_root, openApp(context))
            if (model.childId == null) {
                v.setTextViewText(R.id.widget_title, context.getString(R.string.widget_no_child))
                listOf(R.id.widget_lines, R.id.widget_buttons).forEach { v.setViewVisibility(it, View.GONE) }
                return v
            }
            v.setTextViewText(
                R.id.widget_title,
                Age.withName(context.resources, model.childName.orEmpty(), model.birthDate, nowMs, ZoneId.systemDefault()),
            )
            val feeding = model.feedingSince
            running(v, R.id.widget_feeding_row, R.id.widget_feeding_ago, feeding, nowMs, elapsedMs)
            if (feeding != null) {
                v.setTextViewText(R.id.widget_feeding, context.getString(R.string.widget_feeding_now, sideName(context, model.feedingSide)))
            }
            // One line beside the name: a feeding running wins over a sleep.
            running(v, R.id.widget_sleep_row, R.id.widget_sleep_ago, model.sleepingSince.takeIf { feeding == null }, nowMs, elapsedMs)
            v.setTextViewText(R.id.widget_sleep, context.getString(R.string.widget_sleeping))
            val sleepLabel = if (model.sleepingSince != null) R.string.widget_wake else R.string.widget_sleep_start
            v.setTextViewText(R.id.widget_sleep_button, context.getString(sleepLabel))
            breastButtons(context, v, model)
            v.setOnClickPendingIntent(R.id.widget_wet_button, action(context, ACTION_WET))
            v.setOnClickPendingIntent(R.id.widget_dirty_button, action(context, ACTION_DIRTY))
            v.setOnClickPendingIntent(
                R.id.widget_sleep_button,
                model.longSleepId?.let { LongTimerActivity.open(context, it, LONG_SLEEP) } ?: action(context, ACTION_SLEEP),
            )
            v.setOnClickPendingIntent(R.id.widget_formula_button, askFormula(context))
            return v
        }

        /** The running side reads Stop; without a feeding running, the side to offer next stands out. */
        private fun breastButtons(context: Context, v: RemoteViews, model: WidgetModel) {
            for ((side, button) in listOf("left" to R.id.widget_left_button, "right" to R.id.widget_right_button)) {
                val running = model.feedingSide == side
                val label = when {
                    running && side == "left" -> R.string.widget_left_stop
                    running -> R.string.widget_right_stop
                    side == "left" -> R.string.widget_left
                    else -> R.string.widget_right
                }
                v.setTextViewText(button, context.getString(label))
                // The side to press stands out in full colour; the other is a pale tint.
                val marked = running || (model.feedingSide == null && model.nextBreast == side)
                v.setInt(button, "setBackgroundResource", if (marked) R.drawable.widget_btn_feed else R.drawable.widget_btn_feed_soft)
                v.setTextColor(button, context.getColor(if (marked) R.color.widget_on_strong else R.color.widget_feed))
                v.setTextViewCompoundDrawables(button, if (marked) R.drawable.widget_ic_heart else R.drawable.widget_ic_heart_soft, 0, 0, 0)
                v.setOnClickPendingIntent(
                    button,
                    model.longFeedingId?.let { LongTimerActivity.open(context, it, if (side == "left") LONG_LEFT else LONG_RIGHT) }
                        ?: action(context, if (side == "left") ACTION_LEFT else ACTION_RIGHT),
                )
            }
        }

        /** A row shown only while something runs since [since], its counter running on its own. */
        private fun running(v: RemoteViews, row: Int, counter: Int, since: Long?, nowMs: Long, elapsedMs: Long) {
            if (since == null) {
                v.setViewVisibility(row, View.GONE)
                v.setChronometer(counter, elapsedMs, null, false)
                return
            }
            v.setViewVisibility(row, View.VISIBLE)
            // The base is the start, on the elapsed-time clock the counter runs on.
            v.setChronometer(counter, elapsedMs - (nowMs - since).coerceAtLeast(0), null, true)
        }

        private fun sideName(context: Context, side: String?): String =
            context.getString(if (side == "right") R.string.next_side_right else R.string.next_side_left)

        private fun openApp(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )

        private fun askFormula(context: Context): PendingIntent = PendingIntent.getActivity(
            context,
            1,
            Intent(context, FormulaActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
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
            val recorder = Recorder(store, now)
            when (action) {
                ACTION_WET -> recorder.diaper(child.id, wet = true, dirty = false)

                ACTION_DIRTY -> recorder.diaper(child.id, wet = false, dirty = true)

                ACTION_LEFT, ACTION_RIGHT -> {
                    val side = if (action == ACTION_LEFT) Recorder.Side.LEFT else Recorder.Side.RIGHT
                    val running = store.running(child.id).firstOrNull { BreastSide.sideOf(it) != null }
                    // The same side stops it; the other side switches (starting it stops the running one).
                    if (running != null &&
                        BreastSide.sideOf(running) == side.wire
                    ) {
                        recorder.stop(running)
                    } else {
                        recorder.startBreast(child.id, side)
                    }
                }

                ACTION_SLEEP -> {
                    val sleep = store.running(child.id).firstOrNull { it.type == "sleep" }
                    if (sleep != null) recorder.stop(sleep) else recorder.startSleep(child.id)
                }
            }
        }
    }
}

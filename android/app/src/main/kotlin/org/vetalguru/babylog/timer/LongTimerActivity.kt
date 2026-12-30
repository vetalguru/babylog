package org.vetalguru.babylog.timer

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import java.time.ZoneId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.Recorder
import org.vetalguru.babylog.record.latestEnd
import org.vetalguru.babylog.settings.Language
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.ui.BabylogTheme
import org.vetalguru.babylog.ui.LongTimerDialog
import org.vetalguru.babylog.widget.BabyWidget

/**
 * Stop for a timer that has run for more than a day, from its notification, the widget or the
 * Quick Settings tile: only the window that asks when it ended, over whatever is on the screen.
 */
class LongTimerActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Language.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = Settings(this)
        val id = intent.getStringExtra(EXTRA_EVENT)
        val store = LocalStore(BabyDatabase.get(this)) { System.currentTimeMillis() }
        val recorder = Recorder(store, { System.currentTimeMillis() })
        setContent {
            BabylogTheme(settings.themeMode, settings.redNight) {
                var event by remember { mutableStateOf<Event?>(null) }
                LaunchedEffect(id) {
                    val child = store.currentChild(settings.currentChildId)
                    // Already stopped (on the other phone, say): nothing to ask.
                    event = child?.let { c -> store.running(c.id).firstOrNull { it.id == id } } ?: return@LaunchedEffect finish()
                }
                event?.let { e ->
                    LongTimerDialog(e, ZoneId.systemDefault(), latestEnd(e, System.currentTimeMillis()), onDismiss = ::finish) { end ->
                        val app = applicationContext
                        scope.launch {
                            runCatching { recorder.stop(e, end) }
                            BabyWidget.afterChange(app)
                        }
                        finish()
                    }
                }
            }
        }
    }

    companion object {
        const val EXTRA_EVENT = "org.vetalguru.babylog.timer.LONG_EVENT"
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        /** Opens the window for the timer [eventId]; [code] keeps one PendingIntent per button. */
        fun open(context: Context, eventId: String, code: Int): PendingIntent = PendingIntent.getActivity(
            context,
            code,
            Intent(context, LongTimerActivity::class.java)
                .putExtra(EXTRA_EVENT, eventId)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
    }
}

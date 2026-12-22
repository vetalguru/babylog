package org.vetalguru.babylog

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Rules
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.babylog.record.Recorder
import org.vetalguru.babylog.reminder.FeedingReminder
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.settings.SignIn
import org.vetalguru.babylog.sync.SyncWorker
import org.vetalguru.babylog.ui.BabylogTheme
import org.vetalguru.babylog.ui.NowScreen
import org.vetalguru.babylog.ui.SignInScreen
import org.vetalguru.babylog.widget.BabyWidget

class MainActivity : ComponentActivity() {
    private val db by lazy { BabyDatabase.get(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val version = AppInfo.current().display(BuildConfig.DEBUG)
        val settings = Settings(applicationContext)
        val clock = { System.currentTimeMillis() }
        val store = LocalStore(db, clock)
        val photoFiles = PhotoFiles.of(applicationContext)
        val recorder = Recorder(store, settings.deviceId, clock, photoFiles = photoFiles)
        // Plain HTTP only in debug builds (the emulator's test server).
        val signIn = SignIn(
            settings,
            allowHttp = BuildConfig.DEBUG,
            deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".take(Rules.MAX_TEXT),
        )

        // Sync in the background: soon after each change, at start and after
        // sign-in, and every 15 minutes; WorkManager waits for a network.
        fun syncNow() {
            BabyWidget.refresh(applicationContext)
            FeedingReminder.reschedule(applicationContext)
            if (settings.session == null) return
            SyncWorker.schedulePeriodic(applicationContext)
            SyncWorker.syncSoon(applicationContext)
        }
        syncNow()

        setContent {
            var themeMode by remember { mutableStateOf(settings.themeMode) }
            var redNight by remember { mutableStateOf(settings.redNight) }
            var reminder by remember { mutableStateOf(settings.feedingReminderMinutes) }
            BabylogTheme(themeMode, redNight) {
                var session by remember { mutableStateOf(settings.session) }
                val s = session
                if (s == null) {
                    SignInScreen(signIn, settings.lastServerUrl ?: "") {
                        session = settings.session
                        syncNow()
                    }
                } else {
                    NowScreen(
                        store = store, recorder = recorder, now = clock, photoFiles = photoFiles,
                        signedInAs = s.user.displayName, version = version,
                        onSignOut = {
                            SyncWorker.cancelAll(applicationContext)
                            settings.signOut()
                            session = null
                        },
                        onChanged = { syncNow() },
                        themeMode = themeMode,
                        redNight = redNight,
                        feedingReminder = reminder,
                        onFeedingReminder = { minutes ->
                            settings.feedingReminderMinutes = minutes
                            reminder = minutes
                            FeedingReminder.reschedule(applicationContext)
                        },
                        onTheme = { m, r ->
                            settings.themeMode = m
                            settings.redNight = r
                            themeMode = m
                            redNight = r
                        },
                    )
                }
            }
        }
    }
}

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
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.net.ApiClient
import org.vetalguru.babylog.net.SyncEngine
import org.vetalguru.babylog.record.Recorder
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.settings.SignIn
import org.vetalguru.babylog.ui.BabylogTheme
import org.vetalguru.babylog.ui.NowScreen
import org.vetalguru.babylog.ui.SignInScreen

class MainActivity : ComponentActivity() {
    private val db by lazy { BabyDatabase.open(applicationContext) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val version = AppInfo.current().display(BuildConfig.DEBUG)
        val settings = Settings(applicationContext)
        val clock = { System.currentTimeMillis() }
        val store = LocalStore(db, clock)
        val recorder = Recorder(store, settings.deviceId, clock)
        // Plain HTTP only in debug builds (the emulator's test server).
        val signIn = SignIn(settings, allowHttp = BuildConfig.DEBUG, deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".take(64))

        // Sync right away after each change and at start; offline it simply
        // waits for the next try (background sync comes with WorkManager).
        fun syncNow() {
            val s = settings.session ?: return
            scope.launch {
                try {
                    SyncEngine(store, ApiClient(s.serverUrl, token = { settings.session?.token })).run()
                } catch (_: IOException) {
                }
            }
        }
        syncNow()

        setContent {
            var themeMode by remember { mutableStateOf(settings.themeMode) }
            var redNight by remember { mutableStateOf(settings.redNight) }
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
                        store = store, recorder = recorder, now = clock,
                        signedInAs = s.user.displayName, version = version,
                        onSignOut = {
                            settings.signOut()
                            session = null
                        },
                        onChanged = { syncNow() },
                        themeMode = themeMode,
                        redNight = redNight,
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

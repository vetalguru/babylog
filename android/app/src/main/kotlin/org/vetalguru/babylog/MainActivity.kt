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
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.settings.SignIn
import org.vetalguru.babylog.ui.BabylogTheme
import org.vetalguru.babylog.ui.HomeScreen
import org.vetalguru.babylog.ui.SignInScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val version = AppInfo.current().display(BuildConfig.DEBUG)
        val settings = Settings(applicationContext)
        // Plain HTTP only in debug builds (the emulator's test server).
        val signIn = SignIn(settings, allowHttp = BuildConfig.DEBUG, deviceName = "${Build.MANUFACTURER} ${Build.MODEL}".take(64))
        setContent {
            BabylogTheme {
                var session by remember { mutableStateOf(settings.session) }
                val s = session
                if (s == null) {
                    SignInScreen(signIn, settings.lastServerUrl ?: "") { session = settings.session }
                } else {
                    HomeScreen(version, signedInAs = s.user.displayName) {
                        settings.signOut()
                        session = null
                    }
                }
            }
        }
    }
}

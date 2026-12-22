package org.vetalguru.babylog

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import org.vetalguru.babylog.ui.BabylogTheme
import org.vetalguru.babylog.ui.HomeScreen

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val version = AppInfo.current().display(BuildConfig.DEBUG)
        setContent {
            BabylogTheme { HomeScreen(version) }
        }
    }
}

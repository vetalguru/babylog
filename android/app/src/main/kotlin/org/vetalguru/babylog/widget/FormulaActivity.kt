package org.vetalguru.babylog.widget

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import org.vetalguru.babylog.settings.Language
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.ui.BabylogTheme
import org.vetalguru.babylog.ui.FormulaDialog

/**
 * The widget's Formula button: only the window that asks how many millilitres,
 * over the home screen, without opening the app. Saving records the bottle
 * and closes it.
 */
class FormulaActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(Language.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val settings = Settings(this)
        setContent {
            BabylogTheme(settings.themeMode, settings.redNight) {
                FormulaDialog(onDismiss = ::finish) { ml ->
                    BabyWidget.formula(this, ml)
                    finish()
                }
            }
        }
    }
}

package org.vetalguru.babylog

import android.app.Application
import android.content.Context
import org.vetalguru.babylog.settings.Language

/** The app: in the language picked in More, for the widget, notifications and workers too (before Android 13). */
class BabylogApp : Application() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(Language.wrap(base))
    }
}

package org.vetalguru.babylog.settings

import android.app.Activity
import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * The app's own language, picked in More: as on the phone (""), Russian,
 * Ukrainian or English. Android 13 and later keep it themselves (the same
 * choice as in the phone's settings); older ones get it from [wrap] on the
 * app and every screen, so the widget, the notifications and the reminders
 * speak it too.
 */
object Language {
    const val KEY = "language"

    /** The choices, as on the phone first. */
    val tags = listOf("", "ru", "uk", "en")

    /** Each language's name in itself, so it can be found in any language. */
    val names = mapOf("ru" to "Русский", "uk" to "Українська", "en" to "English")

    fun saved(context: Context): String = context.getSharedPreferences("babylog", Context.MODE_PRIVATE).getString(KEY, "") ?: ""

    /** The language now: on Android 13 and later the system's per-app choice, else the saved one. */
    fun current(context: Context): String = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        context.getSystemService(
            LocaleManager::class.java,
        )?.applicationLocales?.toLanguageTags()?.substringBefore(',')?.substringBefore('-')
            ?: ""
    } else {
        saved(context)
    }

    /** [base] in the saved language, for Application and Activity attachBaseContext (before Android 13). */
    fun wrap(base: Context): Context {
        val tag = saved(base)
        if (tag.isEmpty() || Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val locale = Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val config = Configuration(base.resources.configuration).apply { setLocale(locale) }
        return base.createConfigurationContext(config)
    }

    /**
     * Switches to [tag] at once: Android 13 and later through the system,
     * which redraws the screens; older ones keep it, change the running
     * app's resources and redraw [activity].
     */
    fun apply(context: Context, tag: String, activity: Activity? = null) {
        context.getSharedPreferences("babylog", Context.MODE_PRIVATE).edit().putString(KEY, tag).commit()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.getSystemService(LocaleManager::class.java)?.applicationLocales =
                if (tag.isEmpty()) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
            return
        }
        val locale = if (tag.isEmpty()) Resources.getSystem().configuration.locales[0] else Locale.forLanguageTag(tag)
        Locale.setDefault(locale)
        val app = context.applicationContext
        @Suppress("DEPRECATION")
        app.resources.updateConfiguration(
            Configuration(app.resources.configuration).apply {
                setLocale(locale)
            },
            app.resources.displayMetrics,
        )
        activity?.recreate()
    }
}

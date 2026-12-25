package org.vetalguru.babylog.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertSame
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.vetalguru.babylog.R

/** The language picked in More: kept by Android 13+, carried by the app itself before. */
@RunWith(AndroidJUnit4::class)
class LanguageTest {
    private val app: Context = ApplicationProvider.getApplicationContext()

    @Test
    @Config(sdk = [28])
    fun beforeAndroid13TheAppAndItsScreensSpeakTheSavedLanguage() {
        assertSame(app, Language.wrap(app), "nothing picked: as on the phone")
        Language.apply(app, "uk")
        assertEquals("uk", Language.saved(app))
        assertEquals("uk", Language.current(app))
        assertEquals("Мова", Language.wrap(app).getString(R.string.language_title))
        assertEquals("Мова", app.getString(R.string.language_title), "the running app switches at once, for the widget and notifications")
        Language.apply(app, "ru")
        assertEquals("Язык", Language.wrap(app).getString(R.string.language_title))
        Language.apply(app, "en")
        assertEquals("Language", app.getString(R.string.language_title))
    }

    @Test
    fun android13AndLaterKeepTheChoiceThemselves() {
        Language.apply(app, "uk")
        assertEquals("uk", Language.current(app))
        assertSame(app, Language.wrap(app), "the system does it")
        Language.apply(app, "")
        assertEquals("", Language.current(app))
    }

    @Test
    fun theChoicesAreNamedInTheirOwnLanguage() {
        assertEquals(listOf("", "ru", "uk", "en"), Language.tags)
        assertEquals(listOf("Русский", "Українська", "English"), Language.tags.drop(1).map { Language.names.getValue(it) })
    }
}

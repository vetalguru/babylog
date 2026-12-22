package org.vetalguru.babylog

import android.content.Context
import android.content.res.Configuration
import java.util.Locale
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.vetalguru.babylog.settings.SignIn
import org.vetalguru.babylog.ui.message

/** English, Ukrainian and Russian strings are all present. */
@RunWith(AndroidJUnit4::class)
class LocalizationTest {
    private fun context(): Context = ApplicationProvider.getApplicationContext()

    @Test
    fun english() {
        assertEquals("Version 1.0.0", context().getString(R.string.app_version, "1.0.0"))
    }

    @Test
    @Config(qualifiers = "uk")
    fun ukrainian() {
        assertEquals("Версія 1.0.0", context().getString(R.string.app_version, "1.0.0"))
    }

    @Test
    @Config(qualifiers = "ru")
    fun russian() {
        assertEquals("Версия 1.0.0", context().getString(R.string.app_version, "1.0.0"))
    }

    private fun inLocale(tag: String): Context {
        val conf = Configuration(context().resources.configuration)
        conf.setLocale(Locale.forLanguageTag(tag))
        return context().createConfigurationContext(conf)
    }

    /** Every user-facing string is translated: none falls back to English. */
    @Test
    fun everyStringIsTranslated() {
        val ids = R.string::class.java.fields.filter { it.name != "app_name" }.map { it.name to it.getInt(null) }
        val en = inLocale("en")
        for (tag in listOf("uk", "ru")) {
            val loc = inLocale(tag)
            val untranslated = ids.filter { (_, id) -> loc.getString(id) == en.getString(id) }.map { it.first }
            assertEquals(emptyList(), untranslated, "untranslated in $tag")
        }
    }

    @Test
    @Config(qualifiers = "uk")
    fun signInProblemInUkrainian() {
        assertEquals(
            "Неправильний логін або пароль.",
            context().getString(SignIn.Problem.WRONG_LOGIN_OR_PASSWORD.message()),
        )
    }
}

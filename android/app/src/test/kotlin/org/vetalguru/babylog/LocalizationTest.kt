package org.vetalguru.babylog

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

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
}

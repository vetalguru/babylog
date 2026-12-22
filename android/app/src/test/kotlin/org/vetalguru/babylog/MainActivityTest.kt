package org.vetalguru.babylog

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/** The app starts and shows its first screen (Robolectric, on the JVM). */
@RunWith(AndroidJUnit4::class)
class MainActivityTest {
    @Test
    fun startsAndResumes() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
        }
    }
}

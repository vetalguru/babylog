package org.vetalguru.babylog

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.net.HttpURLConnection
import java.net.URL
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Runs on every emulator of the E2E job, each against the same server
 * container. Sprint 1 adds the sync tests between the two phones here.
 */
@RunWith(AndroidJUnit4::class)
class ServerSmokeTest {
    private val serverUrl: String =
        InstrumentationRegistry.getArguments().getString("serverUrl") ?: "http://10.0.2.2:8080"

    @Test
    fun appStarts() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            assertEquals(Lifecycle.State.RESUMED, scenario.state)
            scenario.onActivity { activity ->
                assertEquals("org.vetalguru.babylog", activity.packageName)
            }
        }
    }

    @Test
    fun serverAnswersVersion() {
        val conn = URL("$serverUrl/api/version").openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        try {
            assertEquals(200, conn.responseCode)
            assertEquals("application/json", conn.contentType)
            val json = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
            // The server and the app are built from the same VERSION file.
            assertEquals(BuildConfig.VERSION_NAME, json.getString("version"))
            assertEquals("v1", json.getString("api"))
            assertTrue(Regex("[0-9a-f]{7}").matches(json.getString("commit")), "commit: ${json.getString("commit")}")
            assertEquals(setOf("version", "commit", "api"), json.keys().asSequence().toSet())
        } finally {
            conn.disconnect()
        }
    }
}

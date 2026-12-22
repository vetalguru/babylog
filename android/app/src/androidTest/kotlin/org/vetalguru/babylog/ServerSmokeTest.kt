package org.vetalguru.babylog

import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.net.HttpURLConnection
import java.net.URL
import kotlin.test.assertEquals
import kotlin.test.assertTrue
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
        }
    }

    @Test
    fun serverAnswersVersion() {
        val conn = URL("$serverUrl/api/version").openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 10_000
        try {
            assertEquals(200, conn.responseCode)
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            assertTrue(body.contains("\"api\":\"v1\""), "unexpected body: $body")
        } finally {
            conn.disconnect()
        }
    }
}

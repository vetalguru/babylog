package org.vetalguru.babylog.settings

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.net.FakeServer
import org.vetalguru.babylog.net.User
import org.vetalguru.babylog.settings.SignIn.Outcome
import org.vetalguru.babylog.settings.SignIn.Problem

@RunWith(AndroidJUnit4::class)
class SignInTest {
    private val server = FakeServer()
    private lateinit var settings: Settings
    private lateinit var signIn: SignIn

    private val version = """{"version":"0.2.0","commit":"abc1234","api":"v1"}"""
    private val loginOk = """{"token":"tok-1","user":{"id":1,"login":"vetal","display_name":"Віталій","household_id":1}}"""

    @Before
    fun setUp() {
        settings = Settings(ApplicationProvider.getApplicationContext())
        signIn = SignIn(settings, allowHttp = true, deviceName = "samsung SM-S908B")
    }

    @After fun stop() = server.close()

    @Test
    fun signsInAndKeepsTheSession() = runTest {
        server.answer(200, version)
        server.answer(200, loginOk)
        val user = User(1, "vetal", "Віталій", 1)
        assertEquals(Outcome.SignedIn(user), signIn.run(" ${server.url}/ ", "vetal", "correct-horse"))
        assertEquals(Session(server.url, "tok-1", user), settings.session)
        assertEquals(
            listOf("GET /api/version", "POST /api/v1/auth/login"),
            server.requests.map { "${it.method} ${it.path}" },
        )
        assertEquals("""{"login":"vetal","password":"correct-horse","device_name":"samsung SM-S908B"}""", server.requests[1].body)

        settings.signOut()
        assertNull(settings.session)
        assertEquals(server.url, settings.lastServerUrl)
    }

    @Test
    fun problemsLeaveTheSettingsAlone() = runTest {
        suspend fun expect(problem: Problem, url: String = server.url) {
            assertEquals(Outcome.Failed(problem), signIn.run(url, "vetal", "pw"))
            assertNull(settings.session)
        }
        expect(Problem.URL_EMPTY, " ")
        expect(Problem.URL_SCHEME, "ftp://nas")
        expect(Problem.URL_INVALID, "https://nas/?x")
        assertEquals(
            Outcome.Failed(Problem.URL_HTTPS_ONLY),
            SignIn(settings, allowHttp = false, deviceName = "x").run("http://example.org", "vetal", "pw"),
        )
        expect(Problem.UNREACHABLE, "http://127.0.0.1:1")

        server.answer(200, """{"version":"9.0.0","commit":"abc1234","api":"v2"}""")
        expect(Problem.NOT_BABYLOG)
        server.answer(404, "404 page not found")
        expect(Problem.NOT_BABYLOG)
        server.answer(200, "<html>router</html>")
        expect(Problem.NOT_BABYLOG)

        server.answer(200, version)
        server.answer(401, """{"error":"unauthorized","message":"wrong login or password"}""")
        expect(Problem.WRONG_LOGIN_OR_PASSWORD)
        server.answer(200, version)
        server.answer(422, """{"error":"invalid_field","field":"login","message":"x"}""")
        expect(Problem.LOGIN_FORMAT)
        server.answer(200, version)
        server.answer(500, """{"error":"internal"}""")
        expect(Problem.SERVER_ERROR)
        server.answer(200, version)
        server.answer(429, """{"error":"too_many_attempts","message":"too many wrong passwords: try again later"}""")
        expect(Problem.TOO_MANY_ATTEMPTS)
    }

    @Test
    fun deviceIdIsMadeOnceAndKept() {
        val first = settings.deviceId
        assertEquals(36, first.length)
        assertEquals(first, settings.deviceId)
        assertEquals(first, Settings(ApplicationProvider.getApplicationContext()).deviceId)
        assertNotEquals("", first)
    }

    @Test
    fun themeSettingsDefaultAndPersist() {
        assertEquals(ThemeMode.SYSTEM, settings.themeMode)
        assertEquals(false, settings.redNight)
        settings.themeMode = ThemeMode.DARK
        settings.redNight = true
        val again = Settings(ApplicationProvider.getApplicationContext())
        assertEquals(ThemeMode.DARK, again.themeMode)
        assertEquals(true, again.redNight)
    }
}

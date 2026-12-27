package org.vetalguru.babylog.ui

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.settings.Settings
import org.vetalguru.babylog.settings.SignIn

/** The first screen: this phone only, or a server; and connecting one later (Robolectric, English). */
@RunWith(AndroidJUnit4::class)
class SignInScreenTest {
    @get:Rule val compose = createComposeRule()

    private val settings = Settings(ApplicationProvider.getApplicationContext())
    private val signIn = SignIn(settings, allowHttp = true, deviceName = "test")

    @Test
    fun theFirstScreenOffersThisPhoneOnly() {
        var local = 0
        var folder = 0
        compose.setContent { SignInScreen(signIn, "", onLocal = { local++ }, onFolder = { folder++ }) { } }
        compose.onNodeWithText("Only on this phone").assertIsDisplayed()
        compose.onNodeWithTag("signin_cancel").assertDoesNotExist()
        compose.onNodeWithTag("signin_local").performClick()
        assertEquals(1, local)
        compose.onNodeWithTag("signin_folder").performScrollTo().performClick()
        assertEquals(1, folder)
        compose.onNodeWithTag("signin_button").assertExists()
    }

    @Test
    fun connectingLaterKeepsTheRecordsAndCanBeCancelled() {
        var cancelled = false
        compose.setContent { SignInScreen(signIn, "", onCancel = { cancelled = true }) { } }
        compose.onNodeWithText("Connect a server").assertIsDisplayed()
        compose.onNodeWithTag("signin_local_card").assertDoesNotExist()
        compose.onNodeWithText("The records on this phone stay and go to the server after you sign in.").assertExists()
        compose.onNodeWithTag("signin_cancel").performClick()
        assertTrue(cancelled)
    }

    @Test
    fun thePhoneRemembersItWorksWithoutAServer() {
        assertFalse(settings.localOnly)
        settings.localOnly = true
        assertTrue(Settings(ApplicationProvider.getApplicationContext()).localOnly)
        settings.localOnly = false
        assertFalse(settings.localOnly)
    }
}

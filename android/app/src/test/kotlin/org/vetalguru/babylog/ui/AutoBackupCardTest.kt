package org.vetalguru.babylog.ui

import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.backup.BackupPrefs

/** The automatic copy in More → Data, and the step after "Start without a server" (Robolectric, English). */
@RunWith(AndroidJUnit4::class)
class AutoBackupCardTest {
    @get:Rule val compose = createComposeRule()

    private val prefs = BackupPrefs(ApplicationProvider.getApplicationContext())
    private val tree = "content://com.android.externalstorage.documents/tree/primary%3ADocuments%2Fbabylog"

    @Test
    fun withoutAFolderItOffersToChooseOne() {
        compose.setContent { AutoBackupCard(Modifier, ZoneOffset.UTC) {} }
        compose.onNodeWithTag("auto_pick").assertExists()
        compose.onNodeWithTag("auto_save").assertDoesNotExist()
        compose.onNodeWithTag("auto_restore").assertDoesNotExist()
    }

    @Test
    fun itShowsTheFolderAndTheLastCopy() {
        prefs.folder = tree
        prefs.succeeded(1_797_969_600_000L, "abc")
        compose.setContent { AutoBackupCard(Modifier, ZoneOffset.UTC) {} }
        compose.onNodeWithText("Folder: Documents/babylog").assertExists()
        compose.onNodeWithTag("auto_last").assertExists()
        compose.onNodeWithTag("auto_save").assertExists()
        compose.onNodeWithTag("auto_restore").assertExists()
        compose.onNodeWithTag("auto_change").assertExists()
        compose.onNodeWithTag("auto_problem").assertDoesNotExist()
    }

    @Test
    fun aFailedCopyIsShownWithItsReason() {
        prefs.folder = tree
        prefs.failed("no permission for the folder")
        compose.setContent { AutoBackupCard(Modifier, ZoneOffset.UTC) {} }
        compose.onNodeWithText("The last copy failed (no permission for the folder). If the folder was moved or deleted, choose it again.")
            .assertExists()
    }

    @Test
    fun theStartStepCanBeLeftForLater() {
        var done = 0
        compose.setContent { BackupSetupScreen(ZoneOffset.UTC) { done++ } }
        compose.onNodeWithText("Where to keep the copies?").assertExists()
        compose.onNodeWithTag("setup_pick").assertExists()
        compose.onNodeWithTag("setup_later").performClick()
        assertEquals(1, done)
        assertTrue(BackupPrefs(ApplicationProvider.getApplicationContext()).asked)
    }

    @Test
    fun timesAreShownAsThePhoneShowsThem() {
        val t = shortTime(1_797_969_600_000L, ZoneOffset.UTC)
        assertTrue("8:00" in t || "20:00" in t, t)
    }
}

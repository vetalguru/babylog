package org.vetalguru.babylog.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.time.ZoneOffset
import kotlin.test.assertEquals
import org.junit.After
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vetalguru.babylog.data.BabyDatabase
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.babylog.sync.FolderLink
import org.vetalguru.babylog.sync.FolderPrefs
import org.vetalguru.babylog.sync.FolderProblem
import org.vetalguru.offlinesync.LocalFolder

/** The folder on a NAS in More: connecting, the code for the other phone, disconnecting (Robolectric, English). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w392dp-h850dp-port-xhdpi")
class FolderCardTest {
    @get:Rule val compose = createComposeRule()

    @get:Rule val tmp = TemporaryFolder()
    private val context: android.content.Context = ApplicationProvider.getApplicationContext()
    private val db = Room.inMemoryDatabaseBuilder(context, BabyDatabase::class.java).allowMainThreadQueries().build()
    private val prefs = FolderPrefs(context)
    private val link by lazy {
        FolderLink(context, LocalStore(db) { System.currentTimeMillis() }, PhotoFiles(tmp.newFolder("photos"))) { _, _, _ ->
            LocalFolder(tmp.root.resolve("nas").toPath())
        }
    }

    @After
    fun close() {
        db.close()
        prefs.disconnect()
        prefs.code = null
    }

    private fun waitFor(tag: String) = compose.waitUntil(20_000) { compose.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }

    private fun save(name: String) {
        val bitmap = compose.onNodeWithTag("folder").captureToImage().asAndroidBitmap()
        val out = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun aFolderIsConnectedShowsItsCodeAndIsLeft() {
        tmp.newFolder("nas")
        var changes = 0
        compose.setContent {
            BabylogTheme { Column(Modifier.verticalScroll(rememberScrollState())) { FolderCard(Modifier, link, ZoneOffset.UTC) { changes++ } } }
        }
        compose.onNodeWithTag("folder_connect").assertIsNotEnabled()
        save("06-folder")
        compose.onNodeWithTag("folder_address").performTextInput("nas")
        compose.onNodeWithTag("folder_connect").assertIsEnabled().performScrollTo().performClick()
        waitFor("folder_problem")
        compose.onNodeWithText("This does not look like a folder in the home network or an https address.").assertExists()

        compose.onNodeWithTag("folder_address").performTextReplacement("//nas/share")
        compose.onNodeWithTag("folder_connect").performScrollTo().performClick()
        waitFor("folder_code_value")
        compose.onNodeWithText("//nas/share").assertExists()
        compose.onNodeWithTag("folder_last").assertExists()
        save("07-folder-code")
        compose.onNodeWithTag("folder_code_done").performScrollTo().performClick()
        compose.onNodeWithTag("folder_code_value").assertDoesNotExist()
        compose.onNodeWithTag("folder_code_show").performScrollTo().performClick()
        compose.onNodeWithTag("folder_code_value").assertExists()

        compose.onNodeWithTag("folder_disconnect").performScrollTo().performClick()
        waitFor("folder_connect")
        assertEquals(2, changes)
        assertEquals(null, prefs.address)
    }

    @Test
    fun everyProblemHasWords() {
        val texts = FolderProblem.entries.map { context.getString(it.message()) }
        assertEquals(texts.size, texts.toSet().size)
    }
}

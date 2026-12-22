package org.vetalguru.babylog.photos

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.model.Photo

/** The photo strip and the photo dialog (Robolectric, English). */
@RunWith(AndroidJUnit4::class)
class PhotoUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val rash = Photo(
        id = "5d1f6c2a-8b3e-4a7f-9c0d-2e4f6a8b0c1d", eventId = "0b8a4c52-3e1f-4f7a-9d2e-1c5b6a7d8e9f",
        takenAt = 1L, problem = true, note = "rash", sha256 = "a".repeat(64), size = 3, deviceId = "s26", updatedAt = 1L,
    )
    private val plain = rash.copy(id = "6d1f6c2a-8b3e-4a7f-9c0d-2e4f6a8b0c1d", problem = false, note = null)

    @Test
    fun stripShowsEachPhotoAndTheTwoWaysToAdd() {
        val events = mutableListOf<String>()
        compose.setContent {
            PhotoStrip(
                listOf(rash, plain),
                thumbnail = { File("/nonexistent/${it.sha256}.jpg") },
                onCamera = { events += "camera" },
                onGallery = { events += "gallery" },
                onOpen = { events += "open ${it.id.take(1)}" },
            )
        }
        // No file yet: a placeholder; a problem photo carries its mark.
        compose.onNodeWithText("!").assertExists()
        compose.onNodeWithTag("photo_${plain.id}").performClick()
        compose.onNodeWithTag("photo_camera").performClick()
        compose.onNodeWithTag("photo_gallery").performClick()
        assertEquals(listOf("open 6", "camera", "gallery"), events)
    }

    @Test
    fun dialogMarksAProblemWithANote() {
        var saved: Pair<Boolean, String>? = null
        compose.setContent { PhotoDialog(plain, null, {}, { p, n -> saved = p to n }, { _, _ -> }, {}) }
        compose.onNodeWithText("The photo comes with the next sync.").assertExists()
        compose.onNodeWithTag("photo_share").assertIsNotEnabled()
        compose.onNodeWithTag("photo_problem").performClick()
        compose.onNodeWithTag("photo_note").performTextInput("rash on the cheek")
        compose.onNodeWithTag("photo_save").performClick()
        assertEquals(true to "rash on the cheek", saved)
    }

    @Test
    fun dialogUnmarksAndShares() {
        var shared: Pair<Boolean, String>? = null
        var saved: Pair<Boolean, String>? = null
        val file = File.createTempFile("photo", ".jpg").apply { deleteOnExit() }
        compose.setContent { PhotoDialog(rash, file, {}, { p, n -> saved = p to n }, { p, n -> shared = p to n }, {}) }
        compose.onNodeWithTag("photo_share").performScrollTo().performClick()
        assertEquals(true to "rash", shared)
        compose.onNodeWithTag("photo_problem").performScrollTo().performClick()
        compose.onNodeWithTag("photo_note").performTextClearance()
        compose.onNodeWithTag("photo_save").performClick()
        assertEquals(false to "", saved)
    }

    @Test
    fun deleteTakesTwoTaps() {
        var deleted = 0
        compose.setContent { PhotoDialog(rash, null, {}, { _, _ -> }, { _, _ -> }, { deleted++ }) }
        compose.onNodeWithTag("photo_delete").performScrollTo().performClick()
        assertEquals(0, deleted)
        compose.onNodeWithText("Delete for good").assertExists()
        compose.onNodeWithTag("photo_delete").performScrollTo().performClick()
        assertEquals(1, deleted)
    }
}

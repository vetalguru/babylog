package org.vetalguru.babylog.contacts

import android.content.Intent
import androidx.activity.ComponentActivity
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.vetalguru.babylog.model.Contact

/** The contacts card and dialog (Robolectric, English). */
@RunWith(AndroidJUnit4::class)
class ContactsUiTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val olena = Contact(
        id = "7c3e9a51-2b4d-4f6a-9e8c-1d2f3a4b5c6d",
        name = "Dr. Olena",
        role = "pediatrician",
        phone = "+380441234567",
        telegram = "dr_olena",
        note = "Mon to Fri",
        deviceId = "s26",
        updatedAt = 1L,
    )
    private val nurse = Contact(id = "8c3e9a51-2b4d-4f6a-9e8c-1d2f3a4b5c6d", name = "Nurse", role = "nurse", deviceId = "s26", updatedAt = 1L)

    private fun nextIntent(): Intent? = shadowOf(compose.activity).nextStartedActivity

    @Test
    fun cardShowsContactsAndOpensDialerSmsAndTelegram() {
        var edited: Contact? = null
        compose.setContent { ContactsCard(Modifier, listOf(olena, nurse), onAdd = {}, onEdit = { edited = it }) }
        compose.onNodeWithText("Pediatrician · +380441234567 · @dr_olena").assertExists()
        compose.onNodeWithText("Mon to Fri").assertExists()
        // No phone, no Telegram: no buttons for the nurse.
        compose.onNodeWithTag("contact_call_${nurse.id}").assertDoesNotExist()
        compose.onNodeWithTag("contact_tg_${nurse.id}").assertDoesNotExist()

        compose.onNodeWithTag("contact_call_${olena.id}").performClick()
        nextIntent()!!.let { assertEquals(Intent.ACTION_DIAL to "tel:+380441234567", it.action to it.dataString) }
        compose.onNodeWithTag("contact_sms_${olena.id}").performClick()
        nextIntent()!!.let { assertEquals(Intent.ACTION_SENDTO to "smsto:+380441234567", it.action to it.dataString) }
        compose.onNodeWithTag("contact_tg_${olena.id}").performClick()
        nextIntent()!!.let { assertEquals(Intent.ACTION_VIEW to "https://t.me/dr_olena", it.action to it.dataString) }

        compose.onNodeWithTag("contact_edit_${nurse.id}").performClick()
        assertEquals(nurse, edited)
    }

    @Test
    fun noContactsYet() {
        compose.setContent { ContactsCard(Modifier, emptyList(), onAdd = {}, onEdit = {}) }
        compose.onNodeWithText("No contacts yet.").assertExists()
    }

    private data class Saved(val name: String, val role: String, val phone: String, val telegram: String, val note: String)

    @Test
    fun newContactDialog() {
        var saved: Saved? = null
        compose.setContent { ContactDialog(null, {}, { n, r, p, t, no -> saved = Saved(n, r, p, t, no) }, {}) }
        compose.onNodeWithText("New contact").assertExists()
        compose.onNodeWithTag("contact_delete").assertDoesNotExist()
        compose.onNodeWithTag("contact_name").performTextInput("Dr. Olena")
        compose.onNodeWithTag("contact_role_doctor").performClick()
        compose.onNodeWithTag("contact_phone").performTextInput("+38 044 123 45 67")
        compose.onNodeWithTag("contact_telegram").performTextInput("@dr_olena")
        compose.onNodeWithTag("contact_save").performClick()
        assertEquals(Saved("Dr. Olena", "doctor", "+38 044 123 45 67", "@dr_olena", ""), saved)
    }

    @Test
    fun deleteAContactTakesTwoTaps() {
        var deleted = 0
        compose.setContent { ContactDialog(olena, {}, { _, _, _, _, _ -> }, { deleted++ }) }
        compose.onNodeWithText("Edit contact").assertExists()
        compose.onNodeWithTag("contact_delete").performScrollTo().performClick()
        assertEquals(0, deleted)
        compose.onNodeWithText("Delete for good").assertExists()
        compose.onNodeWithTag("contact_delete").performScrollTo().performClick()
        assertEquals(1, deleted)
    }
}

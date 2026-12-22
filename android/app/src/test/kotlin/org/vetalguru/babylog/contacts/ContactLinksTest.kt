package org.vetalguru.babylog.contacts

import kotlin.test.assertEquals
import org.junit.Test

class ContactLinksTest {
    @Test
    fun phones() {
        assertEquals("+380441234567", ContactLinks.normalizePhone(" +38 (044) 123-45-67 "))
        assertEquals("0441234567", ContactLinks.normalizePhone("044 123 45 67"))
        assertEquals("+380501112233", ContactLinks.normalizePhone("+380.50.111.22.33"))
        assertEquals(null, ContactLinks.normalizePhone("   "))
        // Arabic-Indic digits are not dialable digits here.
        assertEquals("12345", ContactLinks.normalizePhone("12345٦"))
    }

    @Test
    fun telegram() {
        assertEquals("dr_olena", ContactLinks.normalizeTelegram("@dr_olena"))
        assertEquals("dr_olena", ContactLinks.normalizeTelegram("https://t.me/dr_olena/"))
        assertEquals("dr_olena", ContactLinks.normalizeTelegram("T.me/dr_olena"))
        assertEquals("dr_olena", ContactLinks.normalizeTelegram(" telegram.me/dr_olena "))
        assertEquals(null, ContactLinks.normalizeTelegram("@"))
    }

    @Test
    fun links() {
        assertEquals("tel:+380441234567", ContactLinks.dial("+380441234567"))
        assertEquals("smsto:+380441234567", ContactLinks.sms("+380441234567"))
        assertEquals("https://t.me/dr_olena", ContactLinks.telegram("dr_olena"))
    }
}

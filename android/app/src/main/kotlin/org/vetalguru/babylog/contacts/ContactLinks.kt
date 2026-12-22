package org.vetalguru.babylog.contacts

/**
 * Turning what a parent types into what the server keeps, and contacts into
 * the links Android opens: the dialer, SMS, Telegram.
 */
object ContactLinks {
    /** "+38 (044) 123-45-67" → "+380441234567": digits and a leading + only. */
    fun normalizePhone(input: String): String? {
        val t = input.trim()
        if (t.isEmpty()) return null
        val digits = t.filter { it.isDigit() && it in '0'..'9' }
        return if (t.startsWith("+")) "+$digits" else digits
    }

    /** "@dr_olena", "t.me/dr_olena", "https://t.me/dr_olena" → "dr_olena". */
    fun normalizeTelegram(input: String): String? {
        var t = input.trim()
        for (prefix in listOf("https://", "http://")) if (t.startsWith(prefix, ignoreCase = true)) t = t.substring(prefix.length)
        for (prefix in listOf("www.t.me/", "t.me/", "telegram.me/")) {
            if (t.startsWith(prefix, ignoreCase = true)) {
                t =
                    t.substring(prefix.length)
            }
        }
        t = t.removePrefix("@").trimEnd('/')
        return t.ifEmpty { null }
    }

    /** Opens the dialer with the number filled in; the parent presses Call. */
    fun dial(phone: String) = "tel:$phone"

    /** Opens the SMS app to this number. */
    fun sms(phone: String) = "smsto:$phone"

    /** Opens the chat in Telegram (or in the browser without the app). */
    fun telegram(username: String) = "https://t.me/$username"
}

package org.vetalguru.babylog.ui

import java.util.Locale

/** Turning what is typed in the growth dialog into the stored units, and back. */
object GrowthText {
    private const val MM_PER_CM = 10

    /** Centimetres as typed ("52", "52.5", "52,5") to millimetres; null if empty or not a number. */
    fun cmToMm(text: String): Int? {
        val t = text.trim().replace(',', '.')
        if (t.isEmpty() || t.count { it == '.' } > 1 || t.any { !it.isDigit() && it != '.' }) return null
        val parts = t.split('.')
        val whole = parts[0].ifEmpty { "0" }.toIntOrNull() ?: return null
        val tenths = parts.getOrNull(1)?.let { f -> if (f.isEmpty()) 0 else f.first().digitToInt() } ?: 0
        return whole * MM_PER_CM + tenths
    }

    /** Millimetres as centimetres with one decimal, such as 52.5. */
    fun mmToCm(mm: Int): String = String.format(Locale.ROOT, "%d.%d", mm / MM_PER_CM, mm % MM_PER_CM)

    /** Grams as typed to grams; null if empty or not a whole number. */
    fun grams(text: String): Int? = text.trim().takeIf { it.isNotEmpty() && it.all(Char::isDigit) }?.toIntOrNull()
}

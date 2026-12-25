package org.vetalguru.babylog.backup

import java.time.LocalDate

/**
 * Which automatic copies of one phone stay: the newest [LATEST]; the newest
 * of each day of the last [DAYS] days; the newest of each month, for good;
 * and the copy with the most records, so a sudden loss of records on the
 * phone never pushes the last full copy out.
 */
object Retention {
    const val LATEST = 10
    const val DAYS = 30L

    /** A copy's name read back: its day, the time on that day and the records in it (null for names before 0.6.0). */
    data class Copy(val name: String, val day: LocalDate, val stamp: String, val records: Int?)

    private val pattern = Regex("""^babylog-auto-[A-Za-z0-9]*-(\d{4}-\d{2}-\d{2})-(\d{6})(?:-n(\d+))?\.json(?:\.gz)?$""")

    fun parse(name: String): Copy? {
        val m = pattern.matchEntire(name) ?: return null
        val day = runCatching { LocalDate.parse(m.groupValues[1]) }.getOrNull() ?: return null
        return Copy(name, day, m.groupValues[1] + "-" + m.groupValues[2], m.groupValues[3].toIntOrNull())
    }

    /** The names among [copies] to keep on [today]. */
    fun keep(copies: List<Copy>, today: LocalDate): Set<String> {
        val newestFirst = copies.sortedByDescending { it.stamp }
        val keep = newestFirst.take(LATEST).map { it.name }.toMutableSet()
        val since = today.minusDays(DAYS)
        newestFirst.filter { it.day >= since }.groupBy { it.day }.values.forEach { keep += it.first().name }
        newestFirst.groupBy { it.day.withDayOfMonth(1) }.values.forEach { keep += it.first().name }
        newestFirst.filter { it.records != null }.maxByOrNull { it.records ?: 0 }?.let { keep += it.name }
        return keep
    }
}

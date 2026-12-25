package org.vetalguru.babylog.backup

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/** Which automatic copies stay: the newest, one a day for a month, one a month for good, and the fullest. */
class RetentionTest {
    private val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")
    private val today = LocalDate.of(2029, 12, 25)

    private fun name(at: LocalDateTime, records: Int) = "babylog-auto-1a2b3c4d-${fmt.format(at)}-n$records.json.gz"

    /** A copy every 6 hours for three years, the records growing by 30 a day. */
    private val copies = (0 until 3 * 365 * 4).map { i ->
        val at = today.atTime(18, 0).minusHours(6L * i)
        assertNotNull(Retention.parse(name(at, 100_000 - i * 7)))
    }

    @Test
    fun copiesReachBackForYearsWithoutFillingTheFolder() {
        val keep = Retention.keep(copies, today)
        val newestFirst = copies.sortedByDescending { it.stamp }
        assertTrue(newestFirst.take(Retention.LATEST).all { it.name in keep }, "the newest 10")
        for (d in 0..Retention.DAYS) {
            val day = today.minusDays(d)
            assertTrue(keep.contains(newestFirst.first { it.day == day }.name), "the newest of $day")
        }
        val months = newestFirst.groupBy { it.day.withDayOfMonth(1) }
        for ((month, list) in months) assertTrue(list.first().name in keep, "the newest of $month")
        // An old copy that is none of these goes: mid-month, two years ago, morning.
        assertTrue(name(LocalDateTime.of(2027, 12, 15, 6, 0), 0).substringBefore("-n") !in keep.map { it.substringBefore("-n") })
        assertTrue(keep.size <= Retention.LATEST + Retention.DAYS + 1 + months.size + 1, "${keep.size} files")
    }

    @Test
    fun theFullestCopyStaysWhateverItsAge() {
        val fullest = Retention.parse(name(LocalDateTime.of(2027, 6, 15, 12, 0), 999_999))!!
        assertTrue(fullest.name in Retention.keep(copies + fullest, today))
    }

    @Test
    fun namesFromBeforeTheCountAreReadToo() {
        val old = assertNotNull(Retention.parse("babylog-auto-1a2b3c4d-2026-12-22-200000.json"))
        assertEquals(LocalDate.of(2026, 12, 22), old.day)
        assertNull(old.records)
        assertNull(Retention.parse("babylog-2026-12-22.json"), "a copy saved by hand is not an automatic one")
        assertNull(Retention.parse("babylog-auto-1a2b3c4d-2026-13-40-200000.json"))
    }

    @Test
    fun aNameTheFolderLengthenedReadsTheSame() {
        val long = assertNotNull(Retention.parse("babylog-auto-1a2b3c4d-2026-12-25-101500-n12.json.gz.json"))
        assertEquals(LocalDate.of(2026, 12, 25), long.day)
        assertEquals("2026-12-25-101500", long.stamp)
        assertEquals(12, long.records)
        assertNull(Retention.parse("babylog-auto-1a2b3c4d-2026-12-25-101500-n12.json.json"))
        assertNull(Retention.parse("babylog-auto-1a2b3c4d-2026-12-25-101500-n12.json.gz.json.json"))
    }

    @Test
    fun aNewFileGetsTheTypeOfItsOwnExtension() {
        val types = mapOf("gz" to "application/gzip", "json" to "application/json", "jpg" to "image/jpeg")
        assertEquals("application/gzip", SafFolder.mimeOf("babylog-auto-1a2b3c4d-2026-12-25-101500-n12.json.gz", types::get))
        assertEquals("application/json", SafFolder.mimeOf("babylog-2026-12-25.json", types::get))
        assertEquals("image/jpeg", SafFolder.mimeOf("ab12.jpg", types::get))
        assertEquals("application/octet-stream", SafFolder.mimeOf("babylog.gz", { null }), "unknown: the name is kept as it is")
        assertEquals("application/octet-stream", SafFolder.mimeOf("noext", types::get))
    }

    @Test
    fun aDropIsLessThanHalfAndAtLeastTwentyFewer() {
        assertTrue(AutoBackup.dropped(51, 11))
        assertTrue(!AutoBackup.dropped(30, 12), "18 fewer is not enough")
        assertTrue(!AutoBackup.dropped(1000, 600), "less than half is needed")
    }
}

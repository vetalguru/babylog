package org.vetalguru.babylog.record

import android.content.res.Resources
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The child's age beside the name: the parts, their word forms, and when the day turns. */
@RunWith(AndroidJUnit4::class)
class AgeTest {
    private val res: Resources get() = ApplicationProvider.getApplicationContext<android.content.Context>().resources
    private fun of(born: String, today: String) = Age.of(born, LocalDate.parse(today))
    private fun p(y: Int, m: Int, w: Int, d: Int) = Age.Parts(y, m, w, d)

    @Test
    fun partsFromTheBirthDate() {
        assertEquals(p(0, 0, 0, 0), of("2026-12-28", "2026-12-28"))
        assertEquals(p(0, 0, 0, 3), of("2026-12-25", "2026-12-28"))
        assertEquals(p(0, 0, 2, 1), of("2026-12-13", "2026-12-28"))
        assertEquals(p(0, 2, 0, 0), of("2026-10-28", "2026-12-28"))
        assertEquals(p(1, 2, 1, 3), of("2025-10-18", "2026-12-28"))
    }

    @Test
    fun noBirthDateOrOneStillToCome() {
        assertNull(Age.of(null, LocalDate.parse("2026-12-28")))
        assertNull(of("not a date", "2026-12-28"))
        assertNull(of("2026-12-29", "2026-12-28"))
    }

    @Test
    fun theEndOfAMonthCountsOnItsLastDay() {
        assertEquals(p(0, 0, 3, 6), of("2025-01-31", "2025-02-27"))
        assertEquals(p(0, 1, 0, 0), of("2025-01-31", "2025-02-28"))
        assertEquals(p(0, 1, 0, 0), of("2024-01-31", "2024-02-29"))
        assertEquals(p(0, 1, 0, 1), of("2025-01-31", "2025-03-01"))
        assertEquals(p(0, 2, 0, 0), of("2025-01-31", "2025-03-31"))
        assertEquals(p(0, 2, 4, 2), of("2025-01-31", "2025-04-30"))
    }

    @Test
    fun aLeapDay() {
        assertEquals(p(0, 11, 4, 2), of("2024-02-29", "2025-02-27"))
        assertEquals(p(1, 0, 0, 0), of("2024-02-29", "2025-02-28"))
        assertEquals(p(1, 0, 0, 1), of("2024-02-29", "2025-03-01"))
        assertEquals(p(4, 0, 0, 0), of("2024-02-29", "2028-02-29"))
    }

    @Test
    fun theDayTurnsAtMidnightInTheZone() {
        val kyiv = ZoneId.of("Europe/Kyiv")
        val before = ZonedDateTime.of(2026, 12, 27, 23, 59, 0, 0, kyiv).toInstant().toEpochMilli()
        val after = before + 2 * 60_000
        assertEquals("Anna (2 days)", Age.withName(res, "Anna", "2026-12-25", before, kyiv))
        assertEquals("Anna (3 days)", Age.withName(res, "Anna", "2026-12-25", after, kyiv))
        // The same moment is already the next day farther east.
        assertEquals("(3 days)", Age.label(res, "2026-12-25", before, ZoneId.of("Asia/Tokyo")))
    }

    @Test
    fun inEnglish() {
        assertEquals("(0 days)", Age.label(res, "2026-12-28", noon("2026-12-28"), utc))
        assertEquals("Anna", Age.withName(res, "Anna", null, noon("2026-12-28"), utc))
        assertEquals("1 year 1 month 1 week 1 day", Age.text(res, p(1, 1, 1, 1)))
        assertEquals("2 years 3 months 2 weeks 5 days", Age.text(res, p(2, 3, 2, 5)))
    }

    @Test
    @Config(qualifiers = "ru")
    fun inRussianWithItsForms() {
        assertEquals("0 дней", Age.text(res, p(0, 0, 0, 0)))
        assertEquals("1 год 1 месяц 1 неделя 1 день", Age.text(res, p(1, 1, 1, 1)))
        assertEquals("2 года 3 месяца 2 недели 4 дня", Age.text(res, p(2, 3, 2, 4)))
        assertEquals("5 лет 11 месяцев 5 дней", Age.text(res, p(5, 11, 0, 5)))
        assertEquals("21 год", Age.text(res, p(21, 0, 0, 0)))
    }

    @Test
    @Config(qualifiers = "uk")
    fun inUkrainianWithItsForms() {
        assertEquals("0 днів", Age.text(res, p(0, 0, 0, 0)))
        assertEquals("1 рік 1 місяць 1 тиждень 1 день", Age.text(res, p(1, 1, 1, 1)))
        assertEquals("2 роки 3 місяці 2 тижні 4 дні", Age.text(res, p(2, 3, 2, 4)))
        assertEquals("5 років 11 місяців 5 днів", Age.text(res, p(5, 11, 0, 5)))
        assertEquals("(3 дні)", Age.label(res, "2026-12-25", noon("2026-12-28"), utc))
    }

    private val utc = ZoneId.of("UTC")

    private fun noon(day: String) = LocalDate.parse(day).atTime(12, 0).atZone(utc).toInstant().toEpochMilli()
}

package org.vetalguru.babylog.record

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlin.test.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class TimeAgoTest {
    private val res get() = ApplicationProvider.getApplicationContext<android.content.Context>().resources
    private val min = 60_000L

    @Test
    fun parts() {
        assertEquals(TimeAgo.JustNow, TimeAgo.of(-5 * min))
        assertEquals(TimeAgo.JustNow, TimeAgo.of(59_999))
        assertEquals(TimeAgo.Minutes(1), TimeAgo.of(min))
        assertEquals(TimeAgo.Minutes(59), TimeAgo.of(60 * min - 1))
        assertEquals(TimeAgo.HoursMinutes(1, 0), TimeAgo.of(60 * min))
        assertEquals(TimeAgo.HoursMinutes(2, 5), TimeAgo.of(125 * min + 59_000))
        assertEquals(TimeAgo.HoursMinutes(26, 0), TimeAgo.of(26 * 60 * min))
    }

    @Test
    fun english() {
        assertEquals("just now", TimeAgo.JustNow.text(res))
        assertEquals("7 min ago", TimeAgo.Minutes(7).text(res))
        assertEquals("2 h 05 min ago", TimeAgo.HoursMinutes(2, 5).text(res))
    }

    @Test
    @Config(qualifiers = "uk")
    fun ukrainian() {
        assertEquals("щойно", TimeAgo.JustNow.text(res))
        assertEquals("7 хв тому", TimeAgo.Minutes(7).text(res))
        assertEquals("2 год 05 хв тому", TimeAgo.HoursMinutes(2, 5).text(res))
    }

    @Test
    @Config(qualifiers = "ru")
    fun russian() {
        assertEquals("только что", TimeAgo.JustNow.text(res))
        assertEquals("7 мин назад", TimeAgo.Minutes(7).text(res))
        assertEquals("2 ч 05 мин назад", TimeAgo.HoursMinutes(2, 5).text(res))
    }
}

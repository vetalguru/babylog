package org.vetalguru.babylog.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.serialization.json.Json
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.ChartPeriod
import org.vetalguru.babylog.record.Charts
import org.vetalguru.babylog.record.Temperature
import org.vetalguru.babylog.settings.ThemeMode

/**
 * The Charts tab on a narrow phone with 2 days, 2 weeks and 6 months of a
 * newborn's records, light and dark, saved to build/screenshots for a look.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(qualifiers = "w360dp-h2400dp-port-xhdpi")
class ChartsScreenshotsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    private val utc = ZoneOffset.UTC
    private val today = LocalDate.of(2026, 12, 25)
    private val now = today.atTime(15, 30).toInstant(utc).toEpochMilli()
    private val out = File(System.getProperty("user.dir"), "build/screenshots").apply { mkdirs() }
    private var n = 0

    private fun ev(type: String, at: Long, end: Long?, payload: String) = Event(
        id = "00000000-0000-4000-8000-%012d".format(++n),
        childId = "c",
        type = type,
        startedAt = at,
        endedAt = end,
        payload = Json.parseToJsonElement(payload),
        deviceId = "d",
        updatedAt = at,
    )

    /** A newborn's days from [born]: 8 feedings, sleep between them, 7 diapers, a weight a week and a few temperatures. */
    private fun life(born: LocalDate): Triple<List<Event>, List<Event>, List<Event>> {
        val events = mutableListOf<Event>()
        val growth = mutableListOf<Event>()
        val health = mutableListOf<Event>()
        var d = born
        var i = 0
        while (!d.isAfter(today)) {
            val start = d.atStartOfDay(utc).toInstant().toEpochMilli()
            val age = (d.toEpochDay() - born.toEpochDay()).toInt()
            for (k in 0 until 8) {
                val at = start + (k * 3 * 60 + (i * 7 + k * 11) % 40) * 60_000L
                if (at > now) break
                val feed = if (k % 3 == 2) {
                    ev("feeding", at, at, """{"kind":"formula","amount_ml":${60 + minOf(age, 90)}}""")
                } else {
                    ev("feeding", at, at + (15 + k % 3 * 5) * 60_000L, """{"kind":"breast","side":"${if (k % 2 == 0) "left" else "right"}"}""")
                }
                events += feed
                val sleepFrom = at + 30 * 60_000L
                val sleepTo = sleepFrom + (110 + (i + k) % 5 * 10 - minOf(age, 60) / 2) * 60_000L
                if (sleepTo < now) events += ev("sleep", sleepFrom, sleepTo, "{}")
                if (k < 7 && at + 25 * 60_000L < now) {
                    events += ev("diaper", at + 25 * 60_000L, at + 25 * 60_000L, """{"wet":true,"dirty":${(k + i) % 3 == 0}}""")
                }
            }
            if (age % 7 == 0) growth += ev("growth", start + 10 * 3_600_000L, null, """{"weight_g":${3400 + age * 28}}""")
            if (age % 9 == 4) health += ev("health", start + 9 * 3_600_000L, null, """{"kind":"temperature","temperature_c":${if (age == 40) 38.3 else 36.6 + (age % 5) / 10.0}}""")
            d = d.plusDays(1)
            i++
        }
        return Triple(events.filter { it.startedAt <= now }, growth.filter { it.startedAt <= now }, health.filter { it.startedAt <= now })
    }

    private fun data(born: LocalDate, period: ChartPeriod): Charts.Data {
        val (events, growth, health) = life(born)
        val first = Charts.firstDay(born.toString(), events.minOf { it.startedAt }, utc)
        return Charts.data(period, events, growth, Temperature.readings(health), first, now, utc)
    }

    private fun shoot(name: String, data: Charts.Data, mode: ThemeMode = ThemeMode.LIGHT) {
        compose.setContent {
            BabylogTheme(mode) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ChartsTab(Modifier.fillMaxWidth(), data, utc, now) {}
                    }
                }
            }
        }
        compose.onNodeWithTag("chart_rhythm").assertExists()
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(out, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun twoDays() {
        val d = data(today.minusDays(1), ChartPeriod.WEEK)
        assertEquals(2, d.bars.size, "two days, not a week of zeros")
        shoot("charts-1-two-days", d)
    }

    @Test
    fun twoWeeks() {
        val d = data(today.minusDays(13), ChartPeriod.MONTH)
        assertEquals(14, d.bars.size)
        shoot("charts-2-two-weeks", d)
    }

    @Test
    fun sixMonths() {
        // Six months of a year: the bars start at birth, about 184 days, a week each.
        val d = data(today.minusMonths(6), ChartPeriod.YEAR)
        assertEquals(7, d.barDays)
        assertTrue(d.weights.size > 20)
        shoot("charts-3-six-months-year", d)
    }

    @Test
    fun twoMonthsWithTheWhoLines() {
        // The WHO tables ship as assets; a girl born two months ago, a weight a week.
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        val tables = org.vetalguru.babylog.record.WhoGrowth.load { runCatching { context.assets.open(it) }.getOrNull() }
        val born = today.minusMonths(2)
        val d = data(born, ChartPeriod.MONTHS_3)
        val curves = org.vetalguru.babylog.record.WhoCurves.of(
            tables,
            org.vetalguru.babylog.record.WhoGrowth.Indicator.WEIGHT,
            "female",
            born.toString(),
            d.from,
            d.to,
            utc,
        )
        assertEquals(listOf(3, 15, 50, 85, 97), curves.map { it.percentile })
        shoot("charts-5-two-months-who", d.copy(weightCurves = curves))
        compose.onNodeWithTag("chart_who_curves").assertExists()
    }

    @Test
    fun sixMonthsDarkThreeMonths() {
        val d = data(today.minusMonths(6), ChartPeriod.MONTHS_3)
        assertEquals(7, d.barDays)
        shoot("charts-4-six-months-3m-dark", d, ThemeMode.DARK)
    }
}

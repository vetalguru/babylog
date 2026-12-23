package org.vetalguru.babylog.record

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.vetalguru.babylog.record.WhoGrowth.Indicator

/** The WHO's own tables, as bundled into the app from third_party/who-growth. */
@RunWith(AndroidJUnit4::class)
class WhoTablesTest {
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val tables = WhoGrowth.load { runCatching { context.assets.open(it) }.getOrNull() }

    @Test
    fun allSixTablesFromBirthToFiveYears() {
        assertFalse(tables.isEmpty)
        for (i in Indicator.entries) {
            for (sex in WhoGrowth.SEXES) {
                assertEquals("$i $sex day 0", 0, tables.at(i, sex, 0)!!.day)
                assertEquals("$i $sex day 1856", 1856, tables.at(i, sex, 1856)!!.day)
            }
        }
    }

    @Test
    fun theWhoMediansAtBirth() {
        // The WHO's median birth weight: boys 3.3464 kg, girls 3.2322 kg.
        assertEquals(3.3464, tables.at(Indicator.WEIGHT, "male", 0)!!.m, 1e-9)
        assertEquals(3.2322, tables.at(Indicator.WEIGHT, "female", 0)!!.m, 1e-9)
        assertEquals(50.0, tables.percentile(Indicator.WEIGHT, "male", 0, 3346)!!, 0.5)
        // 49.1 cm is just under the girls' median of 49.1477 cm: z = -0.0256, the 49th percentile.
        assertEquals(48.98, tables.percentile(Indicator.LENGTH, "female", 0, 491)!!, 0.01)
    }

    @Test
    fun aSmallNewbornIsAroundTheThirdPercentile() {
        // 2.5 kg at birth is about two standard deviations below the boys' median.
        val p = tables.percentile(Indicator.WEIGHT, "male", 0, 2500)!!
        assertTrue("P$p", p in 1.5..4.0)
        val heavy = tables.percentile(Indicator.WEIGHT, "male", 0, 4500)!!
        assertTrue("P$heavy", heavy > 97.0)
    }
}

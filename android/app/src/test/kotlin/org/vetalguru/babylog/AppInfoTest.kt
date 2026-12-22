package org.vetalguru.babylog

import kotlin.test.Test
import kotlin.test.assertEquals

class AppInfoTest {
    @Test
    fun releaseDisplay() {
        assertEquals("0.1.0 (100)", AppInfo("0.1.0", 100).display(debug = false))
    }

    @Test
    fun debugDisplay() {
        assertEquals("1.2.3 (10203, debug)", AppInfo("1.2.3", 10203).display(debug = true))
    }

    @Test
    fun buildConfigMatchesVersionFile() {
        val current = AppInfo.current()
        val (major, minor, patch) = current.versionName.split(".").map { it.toInt() }
        assertEquals(major * 10000 + minor * 100 + patch, current.versionCode)
    }
}

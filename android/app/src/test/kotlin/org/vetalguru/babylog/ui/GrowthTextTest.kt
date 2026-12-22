package org.vetalguru.babylog.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class GrowthTextTest {
    @Test
    fun centimetresAsTyped() {
        assertEquals(520, GrowthText.cmToMm("52"))
        assertEquals(525, GrowthText.cmToMm("52.5"))
        assertEquals(525, GrowthText.cmToMm("52,5"))
        assertEquals(525, GrowthText.cmToMm(" 52.57 "))
        assertEquals(520, GrowthText.cmToMm("52."))
        assertEquals(5, GrowthText.cmToMm(".5"))
        assertEquals(0, GrowthText.cmToMm("0"))
    }

    @Test
    fun notCentimetres() {
        assertNull(GrowthText.cmToMm(""))
        assertNull(GrowthText.cmToMm("   "))
        assertNull(GrowthText.cmToMm("5.2.1"))
        assertNull(GrowthText.cmToMm("52 cm"))
        assertNull(GrowthText.cmToMm("-5"))
    }

    @Test
    fun millimetresShownAsCentimetres() {
        assertEquals("52.5", GrowthText.mmToCm(525))
        assertEquals("35.0", GrowthText.mmToCm(350))
        assertEquals("130.0", GrowthText.mmToCm(1300))
    }

    @Test
    fun grams() {
        assertEquals(3450, GrowthText.grams("3450"))
        assertEquals(300, GrowthText.grams(" 300 "))
        assertNull(GrowthText.grams(""))
        assertNull(GrowthText.grams("3.45"))
        assertNull(GrowthText.grams("3 450"))
    }
}

package org.vetalguru.babylog.scale

import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import org.junit.Test

/** Packets built by hand from the published layout; no captured data needed. */
class MiScaleTest {
    companion object {
        /** A 13-byte announcement: control bytes, a date, impedance and raw weight, little-endian. */
        fun packet(c0: Int, c1: Int, raw: Int, impedance: Int = 0): ByteArray = byteArrayOf(
            c0.toByte(), c1.toByte(),
            0xEA.toByte(), 0x07, 12, 23, 9, 30, 0, // 2026-12-23 09:30:00
            (impedance and 0xff).toByte(), (impedance shr 8).toByte(),
            (raw and 0xff).toByte(), (raw shr 8).toByte(),
        )

        /** Kilograms ×200, as the scale sends them in kg mode. */
        fun kg(grams: Int) = grams / 5

        const val STABLE = 0x24
        const val MEASURING = 0x04
        const val REMOVED = 0xA4
    }

    @Test
    fun kilogramsAndFlags() {
        val r = MiScale.parse(packet(0x02, 0x26, kg(72_350), impedance = 480))!!
        assertEquals(72_350, r.grams)
        assertTrue(r.stable)
        assertFalse(r.removed)
        assertTrue(r.final)
        assertEquals(480, r.impedance)
    }

    @Test
    fun measuringAndRemovedAreNotFinal() {
        assertFalse(MiScale.parse(packet(0x02, MEASURING, kg(70_000)))!!.final)
        val gone = MiScale.parse(packet(0x02, REMOVED, kg(70_000)))!!
        assertTrue(gone.removed)
        assertFalse(gone.final)
    }

    @Test
    fun poundsAreConverted() {
        // 160.00 lb = 72 574.8 g.
        assertEquals(72_575, MiScale.parse(packet(0x03, STABLE, 16_000))!!.grams)
    }

    @Test
    fun impedanceOnlyWhenFlaggedAndSane() {
        assertNull(MiScale.parse(packet(0x02, STABLE, kg(70_000), impedance = 480))!!.impedance, "not flagged")
        assertNull(MiScale.parse(packet(0x02, 0x26, kg(70_000), impedance = 0xFFFF))!!.impedance, "not measured")
        assertNull(MiScale.parse(packet(0x02, 0x26, kg(70_000), impedance = 0))!!.impedance)
    }

    @Test
    fun notAReading() {
        assertNull(MiScale.parse(null))
        assertNull(MiScale.parse(ByteArray(12)))
        assertNull(MiScale.parse(ByteArray(14)))
        assertNull(MiScale.parse(packet(0x02, STABLE, 0)), "nothing on the scale")
        assertEquals("0000181b-0000-1000-8000-00805f9b34fb", MiScale.SERVICE.toString())
    }

    @Test
    fun theLargestWeight() {
        // 0xFFFF ×1/200 kg = 327.675 kg: no overflow from signed bytes.
        assertEquals(327_675, MiScale.parse(packet(0x02, STABLE, 0xFFFF))!!.grams)
    }
}

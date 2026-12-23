package org.vetalguru.babylog.scale

import java.util.UUID

/**
 * The weight a Xiaomi Mi Body Composition Scale 2 (XMTZC05HM) announces in
 * its Bluetooth advertisements, read without pairing. Written from the
 * published description of the 13 bytes of service data under the Body
 * Composition service (0x181B):
 *
 * - byte 0: control; bit 0 set means pounds
 * - byte 1: control; bit 1 impedance present, bit 5 weight stable, bit 7 weight removed
 * - bytes 2 to 8: the scale's date and time
 * - bytes 9 and 10: impedance, little-endian
 * - bytes 11 and 12: weight, little-endian; kilograms ×200, pounds ×100
 */
object MiScale {
    val SERVICE: UUID = UUID.fromString("0000181b-0000-1000-8000-00805f9b34fb")
    const val SIZE = 13

    /** One announcement: the weight in grams, whether it's final, whether the scale is empty again. */
    data class Reading(val grams: Int, val stable: Boolean, val removed: Boolean, val impedance: Int?) {
        /** A weight to use: stable and still on the scale. */
        val final: Boolean get() = stable && !removed
    }

    /** The reading in [data], or null when it isn't one (wrong size, nothing on the scale). */
    fun parse(data: ByteArray?): Reading? {
        if (data == null || data.size != SIZE) return null
        val c0 = data[0].toInt()
        val c1 = data[1].toInt()
        val raw = u16(data, WEIGHT_AT)
        if (raw == 0) return null
        val pounds = c0 and BIT0 != 0
        val grams = if (pounds) Math.round(raw / LB_SCALE * GRAMS_PER_LB).toInt() else Math.round(raw * GRAMS_PER_KG / KG_SCALE).toInt()
        val impedance = u16(data, IMPEDANCE_AT).takeIf { c1 and BIT1 != 0 && it in 1 until NO_IMPEDANCE }
        return Reading(grams, c1 and BIT5 != 0, c1 and BIT7 != 0, impedance)
    }

    private fun u16(d: ByteArray, at: Int) = (d[at].toInt() and BYTE) or ((d[at + 1].toInt() and BYTE) shl BYTE_BITS)

    private const val WEIGHT_AT = 11
    private const val IMPEDANCE_AT = 9
    private const val BIT0 = 0x01
    private const val BIT1 = 0x02
    private const val BIT5 = 0x20
    private const val BIT7 = 0x80
    private const val BYTE = 0xff
    private const val BYTE_BITS = 8
    private const val KG_SCALE = 200.0
    private const val LB_SCALE = 100.0
    private const val GRAMS_PER_KG = 1000.0
    private const val GRAMS_PER_LB = 453.59237

    /** The scale sends 0xFFFF and the like while it hasn't measured impedance. */
    private const val NO_IMPEDANCE = 3000
}

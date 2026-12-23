package org.vetalguru.babylog.record

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.vetalguru.babylog.model.Event

/** A measured value and when it was measured. */
data class Measured(val at: Long, val value: Int)

/** The latest weight (g), length and head (mm) of a child, each from its own record. */
data class LatestGrowth(val weightG: Measured? = null, val lengthMm: Measured? = null, val headMm: Measured? = null) {
    val isEmpty: Boolean get() = weightG == null && lengthMm == null && headMm == null
}

object Growth {
    /** The latest of each value among growth records, by start time (then id). */
    fun latest(events: List<Event>): LatestGrowth {
        val growth = events.filter { it.type == "growth" && !it.deleted }.sortedWith(compareBy({ it.startedAt }, { it.id }))
        fun last(key: String): Measured? = growth.lastOrNull { value(it, key) != null }?.let { Measured(it.startedAt, value(it, key)!!) }
        return LatestGrowth(last("weight_g"), last("length_mm"), last("head_mm"))
    }

    private fun value(e: Event, key: String): Int? = (e.payload as? JsonObject)?.get(key)?.jsonPrimitive?.intOrNull
}

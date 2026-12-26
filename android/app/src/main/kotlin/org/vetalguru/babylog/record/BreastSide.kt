package org.vetalguru.babylog.record

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonPrimitive
import org.vetalguru.babylog.model.Event

/** Which breast to offer next: the other one than at the last breast feeding. */
object BreastSide {
    /** How many of the newest feedings are read for the next side and the last food: about two months. */
    const val RECENT = 500

    /**
     * "right" after a left feeding, "left" after a right one; null when there
     * is no breast feeding yet or the last one was on both sides.
     */
    fun next(feedings: List<Event>): String? {
        val last = feedings
            .filter { it.type == "feeding" && !it.deleted && field(it, "kind") == "breast" }
            .maxWithOrNull(compareBy({ it.startedAt }, { it.id })) ?: return null
        return when (field(last, "side")) {
            "left" -> "right"
            "right" -> "left"
            else -> null
        }
    }

    /** "left" or "right" for a breast feeding on one side; null for anything else. */
    fun sideOf(e: Event): String? = if (e.type == "feeding" && field(e, "kind") == "breast") {
        field(e, "side")?.takeIf { it == "left" || it == "right" }
    } else {
        null
    }

    private fun field(e: Event, key: String): String? = (e.payload as? JsonObject)?.get(key)?.jsonPrimitive?.contentOrNull
}

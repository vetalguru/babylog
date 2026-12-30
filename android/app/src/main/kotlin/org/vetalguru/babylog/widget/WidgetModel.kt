package org.vetalguru.babylog.widget

import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.BreastSide
import org.vetalguru.babylog.record.tooLong

/**
 * What the home screen widget shows: when the child last ate, slept and
 * had a diaper changed, and the feeding and the sleep running now, if any.
 * Times are absolute ("at 14:35"); the time since each one counts up on its
 * own (a Chronometer), so the widget is never out of date between updates.
 */
data class WidgetModel(
    val childId: String?,
    val childName: String?,
    /** feeding, sleep, diaper: the start of the latest one, or null. */
    val last: Map<String, Long?>,
    /** The running sleep's start, or null when the child is awake. */
    val sleepingSince: Long?,
    /** "left" or "right": the breast to offer next (see BreastSide), or null. */
    val nextBreast: String? = null,
    /** The running breast feeding's start, or null. */
    val feedingSince: Long? = null,
    /** "left" or "right": the side of the running breast feeding, or null. */
    val feedingSide: String? = null,
    /** The child's birth date (yyyy-mm-dd) for the age beside the name, or null. */
    val birthDate: String? = null,
    /** The running sleep's id when it has run for more than a day (its button asks when it ended), or null. */
    val longSleepId: String? = null,
    /** The running breast feeding's id when it has run for more than a day, or null. */
    val longFeedingId: String? = null,
) {
    companion object {
        val TYPES = listOf("feeding", "sleep", "diaper")

        /** For the child this phone shows; an empty model before a child is added. */
        suspend fun load(store: LocalStore, childId: String? = null, nowMs: Long = System.currentTimeMillis()): WidgetModel {
            val child = store.currentChild(childId) ?: return WidgetModel(null, null, TYPES.associateWith { null }, null)
            val last = TYPES.associateWith { type -> store.latest(child.id, type)?.let { lastMoment(it) } }
            val running = store.running(child.id)
            val sleep = running.firstOrNull { it.type == "sleep" }
            val feeding = running.firstOrNull { it.type == "feeding" && BreastSide.sideOf(it) != null }
            return WidgetModel(
                child.id,
                child.name,
                last,
                sleep?.startedAt,
                BreastSide.next(store.history.recent(child.id, "feeding", BreastSide.RECENT)),
                feeding?.startedAt,
                feeding?.let { BreastSide.sideOf(it) },
                child.birthDate,
                sleep?.takeIf { tooLong(it, nowMs) }?.id,
                feeding?.takeIf { tooLong(it, nowMs) }?.id,
            )
        }

        /** A finished sleep counts from its end, as "slept until"; the rest from their start. */
        private fun lastMoment(e: Event): Long = if (e.type == "sleep") e.endedAt ?: e.startedAt else e.startedAt
    }
}

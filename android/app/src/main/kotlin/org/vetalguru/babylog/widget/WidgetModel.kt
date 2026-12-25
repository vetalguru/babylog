package org.vetalguru.babylog.widget

import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.record.BreastSide

/**
 * What the home screen widget shows: when the child last ate, slept and
 * had a diaper changed, and the sleep running now, if one is. Times are
 * absolute ("at 14:35"), so the widget is never out of date between its
 * updates; a running sleep counts up on its own (a Chronometer).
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
) {
    companion object {
        val TYPES = listOf("feeding", "sleep", "diaper")

        /** For the child this phone shows; an empty model before a child is added. */
        suspend fun load(store: LocalStore, childId: String? = null): WidgetModel {
            val child = store.currentChild(childId) ?: return WidgetModel(null, null, TYPES.associateWith { null }, null)
            val last = TYPES.associateWith { type -> store.latest(child.id, type)?.let { lastMoment(it) } }
            val sleep = store.running(child.id).firstOrNull { it.type == "sleep" }
            return WidgetModel(
                child.id,
                child.name,
                last,
                sleep?.startedAt,
                BreastSide.next(store.history.recent(child.id, "feeding", BreastSide.RECENT)),
            )
        }

        /** A finished sleep counts from its end, as "slept until"; the rest from their start. */
        private fun lastMoment(e: Event): Long = if (e.type == "sleep") e.endedAt ?: e.startedAt else e.startedAt
    }
}

package org.vetalguru.babylog.record

import org.vetalguru.babylog.model.Event

/**
 * The day as a 24-hour strip: what each stretch of time was, as shares of
 * the day from 0 to 1. Sleep, walks and breast feedings are stretches;
 * bottles, solids, diapers and the rest are marks at their time.
 */
object DayBar {
    enum class Kind { SLEEP, WALK, FEED, DIAPER, HEALTH, GROWTH }

    data class Part(val kind: Kind, val from: Float, val to: Float)

    /** A mark is this wide, so a moment still shows on a phone. */
    const val MARK = 0.006f

    fun parts(events: List<Event>, from: Long, to: Long, now: Long): List<Part> {
        val span = (to - from).toFloat()
        if (span <= 0f) return emptyList()
        fun share(t: Long) = ((t - from) / span).coerceIn(0f, 1f)
        return events.filter { !it.deleted }.mapNotNull { e ->
            val kind = kindOf(e.type) ?: return@mapNotNull null
            val end = e.endedAt ?: if (kind in STRETCHES) maxOf(e.startedAt, now) else e.startedAt
            if (end < from || e.startedAt >= to) return@mapNotNull null
            val a = share(e.startedAt)
            val b = share(end)
            if (b - a < MARK) Part(kind, minOf(a, 1f - MARK), minOf(a, 1f - MARK) + MARK) else Part(kind, a, b)
        }.sortedWith(compareBy({ it.kind != Kind.SLEEP }, { it.from }))
    }

    /** Where now falls in the day, or null outside it. */
    fun nowAt(from: Long, to: Long, now: Long): Float? = if (now in from until to) (now - from).toFloat() / (to - from) else null

    private val STRETCHES = setOf(Kind.SLEEP, Kind.WALK, Kind.FEED)

    private fun kindOf(type: String): Kind? = when (type) {
        "sleep" -> Kind.SLEEP
        "walk" -> Kind.WALK
        "feeding", "pumping" -> Kind.FEED
        "diaper" -> Kind.DIAPER
        "health", "medicine", "vaccine" -> Kind.HEALTH
        "growth" -> Kind.GROWTH
        else -> null
    }
}

package org.vetalguru.babylog.data

import org.vetalguru.babylog.model.Event

/**
 * Reads for the screens that refresh often, kept to a bounded amount of
 * work: a phone without a server keeps every record pending, for years.
 */
class HistoryStore(db: BabyDatabase) {
    private val dao = db.history()

    /** The newest [limit] records of a type, oldest first. */
    suspend fun recent(childId: String, type: String, limit: Int): List<Event> =
        dao.recent(childId, type, limit).asReversed().map { it.toModel() }

    suspend fun pendingCount(): Int = dao.pendingCount()

    /** When the child's first record started, or null with none. */
    suspend fun firstStart(childId: String): Long? = dao.firstStart(childId)
}

package org.vetalguru.babylog.data

import androidx.room.Dao
import androidx.room.Query

/** Queries that stay quick however many years of records the phone holds. */
@Dao
interface HistoryDao {
    /** The newest [limit] records of a type, newest first. */
    @Query("SELECT * FROM events WHERE childId = :childId AND type = :type AND deleted = 0 ORDER BY startedAt DESC, id DESC LIMIT :limit")
    suspend fun recent(childId: String, type: String, limit: Int): List<EventEntity>

    /** When the child's first record (not deleted) started, or null with none. */
    @Query("SELECT MIN(startedAt) FROM events WHERE childId = :childId AND deleted = 0")
    suspend fun firstStart(childId: String): Long?

    /** How many records of every kind wait to go to the server, counted in the database. */
    @Query(
        "SELECT (SELECT COUNT(*) FROM events WHERE pending = 1) + (SELECT COUNT(*) FROM children WHERE pending = 1) + " +
            "(SELECT COUNT(*) FROM contacts WHERE pending = 1) + (SELECT COUNT(*) FROM photos WHERE pending = 1)",
    )
    suspend fun pendingCount(): Int
}

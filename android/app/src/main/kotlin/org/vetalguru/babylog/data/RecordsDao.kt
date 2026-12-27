package org.vetalguru.babylog.data

import androidx.room.Dao
import androidx.room.Query

@Dao
interface RecordsDao {
    /** Contacts not deleted, by name. */
    @Query("SELECT * FROM contacts WHERE deleted = 0 ORDER BY name, id")
    suspend fun contacts(): List<ContactEntity>

    @Query("SELECT * FROM children WHERE deleted = 0 ORDER BY name")
    suspend fun children(): List<ChildEntity>

    /** The latest event of a type for a child, deleted ones left out. */
    @Query(
        "SELECT * FROM events WHERE childId = :childId AND type = :type AND deleted = 0 " +
            "ORDER BY startedAt DESC, id DESC LIMIT 1",
    )
    suspend fun latest(childId: String, type: String): EventEntity?

    /** All events of a type for a child, oldest first, deleted ones left out. */
    @Query("SELECT * FROM events WHERE childId = :childId AND type = :type AND deleted = 0 ORDER BY startedAt, id")
    suspend fun ofType(childId: String, type: String): List<EventEntity>

    /** Timers still running (no end), newest first. */
    @Query("SELECT * FROM events WHERE childId = :childId AND endedAt IS NULL AND deleted = 0 ORDER BY startedAt DESC, id DESC")
    suspend fun running(childId: String): List<EventEntity>

    /**
     * The events that touch [from, to): started before `to`, and running,
     * ending after `from`, or a moment at or after `from`. Newest first.
     */
    @Query(
        "SELECT * FROM events WHERE childId = :childId AND deleted = 0 AND startedAt < :to " +
            "AND (endedAt IS NULL OR endedAt > :from OR (endedAt = startedAt AND startedAt >= :from)) " +
            "ORDER BY startedAt DESC, id DESC",
    )
    suspend fun day(childId: String, from: Long, to: Long): List<EventEntity>
}

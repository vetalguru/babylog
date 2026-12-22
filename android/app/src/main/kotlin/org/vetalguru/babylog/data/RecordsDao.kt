package org.vetalguru.babylog.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface RecordsDao {
    @Upsert suspend fun upsertChild(c: ChildEntity)

    @Upsert suspend fun upsertEvent(e: EventEntity)

    @Upsert suspend fun upsertContact(c: ContactEntity)

    @Query("SELECT * FROM children WHERE id = :id")
    suspend fun child(id: String): ChildEntity?

    @Query("SELECT * FROM events WHERE id = :id")
    suspend fun event(id: String): EventEntity?

    @Query("SELECT * FROM contacts WHERE id = :id")
    suspend fun contact(id: String): ContactEntity?

    /** Contacts not deleted, by name. */
    @Query("SELECT * FROM contacts WHERE deleted = 0 ORDER BY name, id")
    suspend fun contacts(): List<ContactEntity>

    @Query("SELECT * FROM contacts WHERE pending = 1 ORDER BY updatedAt, id LIMIT :limit")
    suspend fun pendingContacts(limit: Int): List<ContactEntity>

    @Query("SELECT * FROM children WHERE deleted = 0 ORDER BY name")
    suspend fun children(): List<ChildEntity>

    /** Changes waiting for the server, oldest change first. */
    @Query("SELECT * FROM children WHERE pending = 1 ORDER BY updatedAt, id LIMIT :limit")
    suspend fun pendingChildren(limit: Int): List<ChildEntity>

    @Query("SELECT * FROM events WHERE pending = 1 ORDER BY updatedAt, id LIMIT :limit")
    suspend fun pendingEvents(limit: Int): List<EventEntity>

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

    @Query("SELECT cursor FROM sync_state WHERE id = 1")
    suspend fun cursor(): Long?

    @Upsert suspend fun setSyncState(s: SyncState)
}

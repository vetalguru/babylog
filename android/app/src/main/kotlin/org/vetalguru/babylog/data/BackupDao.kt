package org.vetalguru.babylog.data

import androidx.room.Dao
import androidx.room.Query

/** Every record, deleted ones too, for a copy of the data in a file. */
@Dao
interface BackupDao {
    @Query("SELECT * FROM children ORDER BY id")
    suspend fun allChildren(): List<ChildEntity>

    @Query("SELECT * FROM events ORDER BY startedAt, id")
    suspend fun allEvents(): List<EventEntity>

    @Query("SELECT * FROM contacts ORDER BY id")
    suspend fun allContacts(): List<ContactEntity>

    @Query("SELECT * FROM photos ORDER BY takenAt, id")
    suspend fun allPhotos(): List<PhotoEntity>
}

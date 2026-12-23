package org.vetalguru.babylog.data

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert

@Dao
interface PhotosDao {
    @Upsert suspend fun upsertPhoto(p: PhotoEntity)

    @Query("SELECT * FROM photos WHERE id = :id")
    suspend fun photo(id: String): PhotoEntity?

    /** The photos of an event, not deleted, oldest first. */
    @Query("SELECT * FROM photos WHERE eventId = :eventId AND deleted = 0 ORDER BY takenAt, id")
    suspend fun photos(eventId: String): List<PhotoEntity>

    @Query("SELECT * FROM photos WHERE pending = 1 ORDER BY updatedAt, id LIMIT :limit")
    suspend fun pendingPhotos(limit: Int): List<PhotoEntity>

    /** Photos whose file the server does not hold yet. */
    @Query("SELECT * FROM photos WHERE deleted = 0 AND uploaded = 0 ORDER BY takenAt, id")
    suspend fun photosNotUploaded(): List<PhotoEntity>

    /** Photos whose file is on the server, newest first. */
    @Query("SELECT * FROM photos WHERE deleted = 0 AND uploaded = 1 ORDER BY takenAt DESC, id")
    suspend fun photosUploaded(): List<PhotoEntity>

    /** The files the photos not deleted use. */
    @Query("SELECT DISTINCT sha256 FROM photos WHERE deleted = 0")
    suspend fun liveShas(): List<String>

    /** The server now holds the file of this version. */
    @Query("UPDATE photos SET uploaded = 1 WHERE id = :id AND sha256 = :sha256")
    suspend fun markUploaded(id: String, sha256: String)
}

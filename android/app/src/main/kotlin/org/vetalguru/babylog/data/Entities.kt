package org.vetalguru.babylog.data

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * The phone's copy of the records. [pending] marks a change made on this
 * phone that the server has not accepted yet. Times are milliseconds since
 * the Unix epoch.
 */
@Entity(tableName = "children")
data class ChildEntity(
    @PrimaryKey val id: String,
    val name: String,
    val birthDate: String?,
    val sex: String?,
    val deviceId: String,
    val updatedAt: Long,
    val deleted: Boolean,
    val serverSeq: Long?,
    val pending: Boolean,
)

@Entity(
    tableName = "events",
    indices = [Index("childId", "type", "startedAt"), Index("pending")],
)
data class EventEntity(
    @PrimaryKey val id: String,
    val childId: String,
    val type: String,
    val startedAt: Long,
    val endedAt: Long?,
    /** The payload as compact JSON, as the server stores it. */
    val payload: String,
    val deviceId: String,
    val updatedAt: Long,
    val deleted: Boolean,
    val authorUserId: Long?,
    val serverSeq: Long?,
    val pending: Boolean,
)

@Entity(tableName = "contacts")
data class ContactEntity(
    @PrimaryKey val id: String,
    val name: String,
    val role: String,
    val phone: String?,
    val telegram: String?,
    val note: String?,
    val deviceId: String,
    val updatedAt: Long,
    val deleted: Boolean,
    val serverSeq: Long?,
    val pending: Boolean,
)

/**
 * A photo of an event. The JPEG lives in the app's files (PhotoFiles);
 * [uploaded] is the server's word that it holds the file of [sha256].
 */
@Entity(tableName = "photos", indices = [Index("eventId"), Index("pending")])
data class PhotoEntity(
    @PrimaryKey val id: String,
    val eventId: String,
    val takenAt: Long,
    val problem: Boolean,
    val note: String?,
    val sha256: String,
    val size: Long,
    val uploaded: Boolean,
    val deviceId: String,
    val updatedAt: Long,
    val deleted: Boolean,
    val serverSeq: Long?,
    val pending: Boolean,
)

/** One row: the cursor of the last sync. */
@Entity(tableName = "sync_state")
data class SyncState(@PrimaryKey val id: Int = 1, val cursor: Long)

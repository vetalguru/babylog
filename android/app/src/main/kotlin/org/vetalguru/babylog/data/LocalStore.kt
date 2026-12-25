package org.vetalguru.babylog.data

import androidx.room.withTransaction
import kotlinx.serialization.json.Json
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.FieldError
import org.vetalguru.babylog.model.Photo
import org.vetalguru.babylog.model.Rules

/** A record the rules refused; nothing was stored. */
class InvalidRecordException(val error: FieldError) : IllegalArgumentException("${error.field}: ${error.message}")

/**
 * The phone's records. Every change made here is checked with the server's
 * rules, stored at once (offline first) and marked pending until the server
 * accepts it. Changes from the server are merged with the same rule as on the
 * server: the later updated_at wins, on a tie the larger device id.
 */
class LocalStore(private val db: BabyDatabase, private val now: () -> Long) {
    private val dao = db.records()
    private val photoDao = db.photos()

    /** Saves a child made or changed on this phone. */
    suspend fun saveChild(c: Child) {
        Rules.validateChild(c, now())?.let { throw InvalidRecordException(it) }
        dao.upsertChild(c.toEntity(pending = true))
    }

    /** Saves an event made or changed on this phone. */
    suspend fun saveEvent(e: Event) {
        Rules.validate(e, now())?.let { throw InvalidRecordException(it) }
        dao.upsertEvent(e.toEntity(pending = true))
    }

    /** Saves a contact made or changed on this phone. */
    suspend fun saveContact(c: Contact) {
        Rules.validateContact(c, now())?.let { throw InvalidRecordException(it) }
        dao.upsertContact(c.toEntity(pending = true))
    }

    /**
     * Saves a photo record made or changed on this phone. The server's
     * [Photo.uploaded] is kept as it was for the same file.
     */
    suspend fun savePhoto(p: Photo) {
        Rules.validatePhoto(p, now())?.let { throw InvalidRecordException(it) }
        val local = photoDao.photo(p.id)
        val uploaded = local != null && local.uploaded && local.sha256 == p.sha256
        photoDao.upsertPhoto(p.toEntity(pending = true, uploaded = uploaded))
    }

    suspend fun photo(id: String): Photo? = photoDao.photo(id)?.toModel()

    /** The photos of an event, not deleted, oldest first. */
    suspend fun photos(eventId: String): List<Photo> = photoDao.photos(eventId).map { it.toModel() }

    suspend fun pendingPhotos(limit: Int = 1000): List<Photo> = photoDao.pendingPhotos(limit).map { it.toModel() }

    /** Photos whose file the server does not hold yet, oldest first. */
    suspend fun photosNotUploaded(): List<Photo> = photoDao.photosNotUploaded().map { it.toModel() }

    /** Photos whose file is on the server, newest first. */
    suspend fun photosUploaded(): List<Photo> = photoDao.photosUploaded().map { it.toModel() }

    /** The SHA-256 of the files the photos not deleted use. */
    suspend fun liveShas(): Set<String> = photoDao.liveShas().toSet()

    /** The server answered 204 to the upload of this file. */
    suspend fun markUploaded(id: String, sha256: String) = photoDao.markUploaded(id, sha256)

    /** Contacts not deleted, by name. */
    suspend fun contacts(): List<Contact> = dao.contacts().map { it.toModel() }

    suspend fun pendingContacts(limit: Int = 1000): List<Contact> = dao.pendingContacts(limit).map { it.toModel() }

    /** Children not deleted, by name. */
    suspend fun children(): List<Child> = dao.children().map { it.toModel() }

    /** The child shown on this phone: [id] while it exists, else the first by name. */
    suspend fun currentChild(id: String?): Child? = children().let { all -> all.firstOrNull { it.id == id } ?: all.firstOrNull() }

    suspend fun pendingChildren(limit: Int = 1000): List<Child> = dao.pendingChildren(limit).map { it.toModel() }
    suspend fun pendingEvents(limit: Int = 1000): List<Event> = dao.pendingEvents(limit).map { it.toModel() }

    suspend fun cursor(): Long = dao.cursor() ?: 0L

    /**
     * Merges what the server sent and moves the cursor, in one transaction.
     * A server version that equals the local pending one means the server
     * accepted it; a newer one replaces it; an older one (the phone changed
     * the record again meanwhile) leaves the local change pending.
     */
    suspend fun applyFromServer(
        children: List<Child>,
        events: List<Event>,
        cursor: Long,
        contacts: List<Contact> = emptyList(),
        photos: List<Photo> = emptyList(),
    ) {
        db.withTransaction {
            for (c in contacts) {
                val local = dao.contact(c.id)
                if (local == null || !local.pending || !olderThan(c.updatedAt, c.deviceId, local.updatedAt, local.deviceId)) {
                    dao.upsertContact(c.toEntity(pending = false))
                }
            }
            for (c in children) {
                val local = dao.child(c.id)
                if (local == null || !local.pending || !olderThan(c.updatedAt, c.deviceId, local.updatedAt, local.deviceId)) {
                    dao.upsertChild(c.toEntity(pending = false))
                }
            }
            for (e in events) {
                val local = dao.event(e.id)
                if (local == null || !local.pending || !olderThan(e.updatedAt, e.deviceId, local.updatedAt, local.deviceId)) {
                    dao.upsertEvent(e.toEntity(pending = false))
                }
            }
            for (p in photos) {
                val local = photoDao.photo(p.id)
                if (local == null || !local.pending || !olderThan(p.updatedAt, p.deviceId, local.updatedAt, local.deviceId)) {
                    photoDao.upsertPhoto(p.toEntity(pending = false, uploaded = p.uploaded == true))
                }
            }
            if (cursor > (dao.cursor() ?: 0L)) dao.setSyncState(SyncState(cursor = cursor))
        }
    }

    /** Copies of the data in a file: read everything, restore a copy. */
    fun backups(): BackupStore = BackupStore(db, now)

    /** Bounded reads for screens that refresh often. */
    val history: HistoryStore get() = HistoryStore(db)

    /** The latest event of [type] for a child, for "how long ago". */
    suspend fun latest(childId: String, type: String): Event? = dao.latest(childId, type)?.toModel()

    suspend fun running(childId: String): List<Event> = dao.running(childId).map { it.toModel() }

    /** All of a child's events of one type, oldest first. */
    suspend fun ofType(childId: String, type: String): List<Event> = dao.ofType(childId, type).map { it.toModel() }

    /** The day's timeline for a child, newest first (see Day.touches). */
    suspend fun day(childId: String, from: Long, to: Long): List<Event> = dao.day(childId, from, to).map { it.toModel() }

    companion object {
        /** True when version A is older than version B (same order as the server). */
        fun olderThan(updA: Long, devA: String, updB: Long, devB: String): Boolean = updA < updB || (updA == updB && devA < devB)
    }
}

internal fun Child.toEntity(pending: Boolean) = ChildEntity(
    id = id, name = name, birthDate = birthDate, sex = sex, deviceId = deviceId,
    updatedAt = updatedAt, deleted = deleted, serverSeq = serverSeq, pending = pending,
)

internal fun ChildEntity.toModel() = Child(
    id = id,
    name = name,
    birthDate = birthDate,
    sex = sex,
    deviceId = deviceId,
    updatedAt = updatedAt,
    deleted = deleted,
    serverSeq = serverSeq,
)

internal fun Contact.toEntity(pending: Boolean) = ContactEntity(
    id = id, name = name, role = role, phone = phone, telegram = telegram, note = note, deviceId = deviceId,
    updatedAt = updatedAt, deleted = deleted, serverSeq = serverSeq, pending = pending,
)

internal fun ContactEntity.toModel() = Contact(
    id = id, name = name, role = role, phone = phone, telegram = telegram, note = note, deviceId = deviceId,
    updatedAt = updatedAt, deleted = deleted, serverSeq = serverSeq,
)

internal fun Event.toEntity(pending: Boolean) = EventEntity(
    id = id, childId = childId, type = type, startedAt = startedAt, endedAt = endedAt,
    payload = payload.toString(), deviceId = deviceId, updatedAt = updatedAt, deleted = deleted,
    authorUserId = authorUserId, serverSeq = serverSeq, pending = pending,
)

internal fun EventEntity.toModel() = Event(
    id = id, childId = childId, type = type, startedAt = startedAt, endedAt = endedAt,
    payload = Json.parseToJsonElement(payload), deviceId = deviceId, updatedAt = updatedAt,
    deleted = deleted, authorUserId = authorUserId, serverSeq = serverSeq,
)

internal fun Photo.toEntity(pending: Boolean, uploaded: Boolean) = PhotoEntity(
    id = id, eventId = eventId, takenAt = takenAt, problem = problem, note = note, sha256 = sha256, size = size,
    uploaded = uploaded, deviceId = deviceId, updatedAt = updatedAt, deleted = deleted, serverSeq = serverSeq, pending = pending,
)

internal fun PhotoEntity.toModel() = Photo(
    id = id, eventId = eventId, takenAt = takenAt, problem = problem, note = note, sha256 = sha256, size = size,
    deviceId = deviceId, updatedAt = updatedAt, deleted = deleted, uploaded = uploaded, serverSeq = serverSeq,
)

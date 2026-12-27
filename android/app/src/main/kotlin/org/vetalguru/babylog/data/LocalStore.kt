package org.vetalguru.babylog.data

import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.vetalguru.babylog.data.LibraryRecords.draft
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
 * rules and stored at once (offline first); the library gives it its time and
 * this phone's id, and keeps it until a server or a folder has it too. The
 * reads below are of Room's tables, which hold the same.
 */
class LocalStore(private val db: BabyDatabase, private val now: () -> Long) {
    private val dao = db.records()
    private val photoDao = db.photos()

    // Room's own thread, so that writes and reads take turns the way they did.
    private val thread = db.queryExecutor.asCoroutineDispatcher()

    /** Blocks: the first use brings the records of an older version over. */
    val library by lazy { Library(SupportDb(db.openHelper.writableDatabase), now) }

    /** Brings the records of an older version over now, not at the first tap. */
    suspend fun prepare() = write { }

    /** Saves a child made or changed on this phone; returns it with its time and device. */
    suspend fun saveChild(c: Child): Child = write {
        val new = c.copy(deviceId = records.deviceId, updatedAt = now())
        Rules.validateChild(new, now())?.let { throw InvalidRecordException(it) }
        LibraryRecords.child(records.save(LibraryRecords.of(home, new).draft()))
    }

    /** Saves an event made or changed on this phone; returns it with its time and device. */
    suspend fun saveEvent(e: Event): Event = write {
        val new = e.copy(deviceId = records.deviceId, updatedAt = now())
        Rules.validate(new, now())?.let { throw InvalidRecordException(it) }
        LibraryRecords.event(records.save(LibraryRecords.of(home, new).draft()))
    }

    /** Saves a contact made or changed on this phone; returns it with its time and device. */
    suspend fun saveContact(c: Contact): Contact = write {
        val new = c.copy(deviceId = records.deviceId, updatedAt = now())
        Rules.validateContact(new, now())?.let { throw InvalidRecordException(it) }
        LibraryRecords.contact(records.save(LibraryRecords.of(home, new).draft()))
    }

    /** Saves a photo record made or changed on this phone; returns it with its time and device. */
    suspend fun savePhoto(p: Photo): Photo = write {
        val new = p.copy(deviceId = records.deviceId, updatedAt = now())
        Rules.validatePhoto(new, now())?.let { throw InvalidRecordException(it) }
        LibraryRecords.photo(records.save(LibraryRecords.of(home, new).draft()))
    }

    // In one transaction, so that joining a folder, which gives the space another id, does not come in between.
    private suspend fun <T> write(block: Library.() -> T): T = withContext(thread) { library.run { records.together { block() } } }

    suspend fun photo(id: String): Photo? = photoDao.photo(id)?.toModel()

    /** The photos of an event, not deleted, oldest first. */
    suspend fun photos(eventId: String): List<Photo> = photoDao.photos(eventId).map { it.toModel() }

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

    /** Children not deleted, by name. */
    suspend fun children(): List<Child> = dao.children().map { it.toModel() }

    /** The child shown on this phone: [id] while it exists, else the first by name. */
    suspend fun currentChild(id: String?): Child? = children().let { all -> all.firstOrNull { it.id == id } ?: all.firstOrNull() }

    /** Copies of the data in a file: read everything, restore a copy. */
    fun backups(): BackupStore = BackupStore(db, { library }, now)

    /** Bounded reads for screens that refresh often. */
    val history: HistoryStore get() = HistoryStore(db)

    /** The latest event of [type] for a child, for "how long ago". */
    suspend fun latest(childId: String, type: String): Event? = dao.latest(childId, type)?.toModel()

    suspend fun running(childId: String): List<Event> = dao.running(childId).map { it.toModel() }

    /** All of a child's events of one type, oldest first. */
    suspend fun ofType(childId: String, type: String): List<Event> = dao.ofType(childId, type).map { it.toModel() }

    /** The day's timeline for a child, newest first (see Day.touches). */
    suspend fun day(childId: String, from: Long, to: Long): List<Event> = dao.day(childId, from, to).map { it.toModel() }
}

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

internal fun ContactEntity.toModel() = Contact(
    id = id, name = name, role = role, phone = phone, telegram = telegram, note = note, deviceId = deviceId,
    updatedAt = updatedAt, deleted = deleted, serverSeq = serverSeq,
)

internal fun EventEntity.toModel() = Event(
    id = id, childId = childId, type = type, startedAt = startedAt, endedAt = endedAt,
    payload = Json.parseToJsonElement(payload), deviceId = deviceId, updatedAt = updatedAt,
    deleted = deleted, authorUserId = authorUserId, serverSeq = serverSeq,
)

internal fun PhotoEntity.toModel() = Photo(
    id = id, eventId = eventId, takenAt = takenAt, problem = problem, note = note, sha256 = sha256, size = size,
    deviceId = deviceId, updatedAt = updatedAt, deleted = deleted, uploaded = uploaded, serverSeq = serverSeq,
)

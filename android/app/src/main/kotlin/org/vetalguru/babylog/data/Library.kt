package org.vetalguru.babylog.data

import org.vetalguru.babylog.data.LibraryRecords.HOME
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.Photo
import org.vetalguru.offlinesync.Db
import org.vetalguru.offlinesync.Record
import org.vetalguru.offlinesync.RecordStore

/**
 * The records as offline-sync keeps them, in the app's own database: it
 * gives every change its time and device, and knows what a server or a
 * folder has not seen. The screens read Room's tables, which are written in
 * the same transactions ([Tables]).
 *
 * The first start of a database from 0.8.0 or earlier takes in everything
 * its tables hold, deleted records too, with the times and devices they had.
 * The tables themselves are not touched. If anything came out different, the
 * whole step is undone and throws.
 */
class Library(db: Db, now: () -> Long) {
    private val tables = Tables(db)
    val records = RecordStore(db, projection = tables, now = now)

    init {
        records.together { if (records.space(HOME) == null) takeOver() }
    }

    /** The id of babylog's space. It changes once, when this phone joins a folder of another one. */
    val home: String get() = checkNotNull(records.space(HOME)).id

    /** The server says which photos' files it holds. Tell it before the records of the same answer are taken in. */
    fun filesOnServer(photos: List<Photo>) = tables.filesOnServer(photos)

    private fun takeOver() {
        val space = records.openSpace(HOME).id
        val old = tables.read()
        tables.untouched { records.load(old.records(space)) }
        check(records.all(space, deleted = null).models() == old) { "the records did not come over as they were" }
    }
}

/** All records of a kind by id, without what is the server's own (server_seq, author_user_id, uploaded). */
internal data class Models(
    val children: Map<String, Child>,
    val events: Map<String, Event>,
    val contacts: Map<String, Contact>,
    val photos: Map<String, Photo>,
) {
    fun records(space: String): List<Record> = children.values.map { LibraryRecords.of(space, it) } +
        events.values.map { LibraryRecords.of(space, it) } +
        contacts.values.map { LibraryRecords.of(space, it) } +
        photos.values.map { LibraryRecords.of(space, it) }
}

internal fun List<Record>.models(): Models {
    val kinds = groupBy { it.kind }
    fun <T> of(kind: String, model: (Record) -> T) = kinds[kind].orEmpty().associate { it.id to model(it) }
    return Models(
        of(LibraryRecords.CHILD, LibraryRecords::child),
        of(LibraryRecords.EVENT, LibraryRecords::event),
        of(LibraryRecords.CONTACT, LibraryRecords::contact),
        of(LibraryRecords.PHOTO, LibraryRecords::photo),
    )
}

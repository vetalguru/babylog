package org.vetalguru.babylog.data

import kotlinx.serialization.json.Json
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.Photo
import org.vetalguru.offlinesync.Db
import org.vetalguru.offlinesync.Key
import org.vetalguru.offlinesync.Projection
import org.vetalguru.offlinesync.Record

/**
 * Room's tables, which the screens read, written from the records. In plain
 * SQL, because it runs inside the library's transaction, on its thread.
 *
 * `pending`, `serverSeq` and `authorUserId` are of 0.8.0 and earlier: what a
 * server has not seen is the library's to know now.
 */
internal class Tables(private val db: Db) : Projection {
    // Only inside the transaction that brings the old records over.
    private var still = false

    /** Photos whose file the server holds, by its last answer: id to SHA-256. */
    @Volatile private var onServer: Map<String, String> = emptyMap()

    override fun put(records: List<Record>) {
        if (still) return
        for (r in records) {
            when (r.kind) {
                LibraryRecords.CHILD -> put(LibraryRecords.child(r))
                LibraryRecords.EVENT -> put(LibraryRecords.event(r))
                LibraryRecords.CONTACT -> put(LibraryRecords.contact(r))
                LibraryRecords.PHOTO -> put(LibraryRecords.photo(r))
            }
        }
    }

    override fun remove(keys: List<Key>) {
        for (k in keys) NAMES[k.kind]?.let { db.exec("DELETE FROM $it WHERE id = ?", k.id) }
    }

    /** Runs [block], which gives back what the tables hold already, without writing them. */
    fun untouched(block: () -> Unit) {
        still = true
        try {
            block()
        } finally {
            still = false
        }
    }

    fun filesOnServer(photos: List<Photo>) {
        onServer = photos.filter { it.uploaded == true }.associate { it.id to it.sha256 }
        for (p in photos) {
            db.exec("UPDATE photos SET uploaded = ? WHERE id = ? AND sha256 = ?", bit(p.uploaded == true), p.id, p.sha256)
        }
    }

    private fun put(c: Child) = db.exec(
        "INSERT OR REPLACE INTO children (id, name, birthDate, sex, deviceId, updatedAt, deleted, serverSeq, pending) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, NULL, 0)",
        c.id,
        c.name,
        c.birthDate,
        c.sex,
        c.deviceId,
        c.updatedAt,
        bit(c.deleted),
    )

    private fun put(e: Event) = db.exec(
        "INSERT OR REPLACE INTO events (id, childId, type, startedAt, endedAt, payload, deviceId, updatedAt, deleted, " +
            "authorUserId, serverSeq, pending) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, NULL, 0)",
        e.id,
        e.childId,
        e.type,
        e.startedAt,
        e.endedAt,
        e.payload.toString(),
        e.deviceId,
        e.updatedAt,
        bit(e.deleted),
    )

    private fun put(c: Contact) = db.exec(
        "INSERT OR REPLACE INTO contacts (id, name, role, phone, telegram, note, deviceId, updatedAt, deleted, serverSeq, pending) " +
            "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, 0)",
        c.id,
        c.name,
        c.role,
        c.phone,
        c.telegram,
        c.note,
        c.deviceId,
        c.updatedAt,
        bit(c.deleted),
    )

    /** `uploaded` is about the file, not the record: it stays while the file is the same. */
    private fun put(p: Photo) = db.exec(
        "INSERT OR REPLACE INTO photos (id, eventId, takenAt, problem, note, sha256, size, uploaded, deviceId, updatedAt, deleted, " +
            "serverSeq, pending) VALUES (?, ?, ?, ?, ?, ?, ?, " +
            "coalesce((SELECT uploaded FROM photos WHERE id = ? AND sha256 = ?), ?), ?, ?, ?, NULL, 0)",
        p.id,
        p.eventId,
        p.takenAt,
        bit(p.problem),
        p.note,
        p.sha256,
        p.size,
        p.id,
        p.sha256,
        bit(onServer[p.id] == p.sha256),
        p.deviceId,
        p.updatedAt,
        bit(p.deleted),
    )

    /** Everything the tables hold, deleted records too. */
    fun read(): Models = Models(
        all("children", "id, name, birthDate?, sex?, deviceId, updatedAt, deleted") {
            Child(it.text(), it.text(), it.textOrNull(), it.textOrNull(), it.text(), it.long(), it.flag())
        }.associateBy { it.id },
        all("events", "id, childId, type, startedAt, endedAt?, payload, deviceId, updatedAt, deleted") {
            Event(
                it.text(), it.text(), it.text(), it.long(), it.longOrNull(),
                Json.parseToJsonElement(it.text()), it.text(), it.long(), it.flag(),
            )
        }.associateBy { it.id },
        all("contacts", "id, name, role, phone?, telegram?, note?, deviceId, updatedAt, deleted") {
            Contact(
                it.text(), it.text(), it.text(), it.textOrNull(), it.textOrNull(), it.textOrNull(),
                it.text(), it.long(), it.flag(),
            )
        }.associateBy { it.id },
        all("photos", "id, eventId, takenAt, problem, note?, sha256, size, deviceId, updatedAt, deleted") {
            Photo(
                it.text(), it.text(), it.long(), it.flag(), it.textOrNull(), it.text(), it.long(),
                it.text(), it.long(), it.flag(),
            )
        }.associateBy { it.id },
    )

    /** The rows of [table]; a column that can be NULL has a question mark, and is read with one of the `OrNull`. */
    private fun <T> all(table: String, columns: String, model: (Fields) -> T): List<T> {
        val select = columns.split(", ").joinToString { c ->
            if (c.endsWith('?')) c.dropLast(1).let { "$it IS NULL, coalesce($it, 0)" } else c
        }
        return db.query("SELECT $select FROM $table") { model(Fields(it)) }
    }

    /** The fields of a row from left to right. */
    private class Fields(private val row: Db.Row) {
        private var next = 0

        fun text(): String = row.text(next++)
        fun long(): Long = row.long(next++)
        fun flag(): Boolean = long() != 0L
        fun textOrNull(): String? = flag().let { none -> text().takeUnless { none } }
        fun longOrNull(): Long? = flag().let { none -> long().takeUnless { none } }
    }

    private companion object {
        val NAMES = mapOf(
            LibraryRecords.CHILD to "children",
            LibraryRecords.EVENT to "events",
            LibraryRecords.CONTACT to "contacts",
            LibraryRecords.PHOTO to "photos",
        )

        fun bit(b: Boolean) = if (b) 1L else 0L
    }
}

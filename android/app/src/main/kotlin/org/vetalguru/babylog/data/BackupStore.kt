package org.vetalguru.babylog.data

import androidx.room.withTransaction
import org.vetalguru.babylog.data.LocalStore.Companion.olderThan
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.Photo
import org.vetalguru.babylog.model.Rules

/** Reads every record for a copy in a file, and restores a copy into the phone's records. */
class BackupStore(private val db: BabyDatabase, private val now: () -> Long) {
    private val dao = db.records()
    private val photoDao = db.photos()
    private val backup = db.backup()

    /** Every record of each kind, deleted ones too. */
    data class Everything(val children: List<Child>, val events: List<Event>, val contacts: List<Contact>, val photos: List<Photo>)

    /** Every record, deleted ones too, for a copy of the data in a file. */
    suspend fun everything(): Everything = db.withTransaction {
        Everything(
            children = backup.allChildren().map { it.toModel() },
            events = backup.allEvents().map { it.toModel() },
            contacts = backup.allContacts().map { it.toModel() },
            photos = backup.allPhotos().map { it.toModel() },
        )
    }

    /** What a restore did: records added, records replaced by a newer copy, records kept as they were, records refused. */
    data class Restored(val added: Int, val updated: Int, val kept: Int, val refused: Int)

    private class Tally {
        var added = 0
        var updated = 0
        var kept = 0
        var refused = 0

        suspend fun merge(problem: Any?, localUpd: Long?, localDev: String?, upd: Long, dev: String, save: suspend () -> Unit) {
            when {
                problem != null -> refused++
                localUpd == null || localDev == null -> save().also { added++ }
                olderThan(localUpd, localDev, upd, dev) -> save().also { updated++ }
                else -> kept++
            }
        }

        fun result() = Restored(added, updated, kept, refused)
    }

    /**
     * Restores records from a copy, in one transaction. A record the phone
     * doesn't have is added; one it has is replaced only by a newer version,
     * by the same rule as sync. Restored records wait to go to the server,
     * which takes an identical version as already there. Records that break
     * the rules are refused, not stored, and so is a photo whose file the
     * phone doesn't hold ([hasFile] by SHA-256).
     */
    suspend fun restore(
        children: List<Child>,
        events: List<Event>,
        contacts: List<Contact>,
        photos: List<Photo> = emptyList(),
        hasFile: (String) -> Boolean = { true },
    ): Restored = db.withTransaction {
        val at = now()
        val t = Tally()
        for (c in children) {
            val l = dao.child(c.id)
            t.merge(Rules.validateChild(c, at), l?.updatedAt, l?.deviceId, c.updatedAt, c.deviceId) {
                dao.upsertChild(c.toEntity(pending = true))
            }
        }
        for (c in contacts) {
            val l = dao.contact(c.id)
            t.merge(Rules.validateContact(c, at), l?.updatedAt, l?.deviceId, c.updatedAt, c.deviceId) {
                dao.upsertContact(c.toEntity(pending = true))
            }
        }
        for (e in events) {
            val l = dao.event(e.id)
            t.merge(Rules.validate(e, at), l?.updatedAt, l?.deviceId, e.updatedAt, e.deviceId) {
                dao.upsertEvent(e.toEntity(pending = true))
            }
        }
        for (p in photos) {
            val l = photoDao.photo(p.id)
            val problem = Rules.validatePhoto(p, at) ?: NO_FILE.takeIf { !p.deleted && !hasFile(p.sha256) }
            // The server's copy of the file counts only for the same file it already had.
            val uploaded = l != null && l.uploaded && l.sha256 == p.sha256
            t.merge(problem, l?.updatedAt, l?.deviceId, p.updatedAt, p.deviceId) {
                photoDao.upsertPhoto(p.toEntity(pending = true, uploaded = uploaded))
            }
        }
        t.result()
    }

    private companion object {
        const val NO_FILE = "the photo's file is not on the phone"
    }
}

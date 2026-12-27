package org.vetalguru.babylog.data

import androidx.room.withTransaction
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.Photo
import org.vetalguru.babylog.model.Rules
import org.vetalguru.offlinesync.Record
import org.vetalguru.offlinesync.RecordStore

/** Reads every record for a copy in a file, and restores a copy into the phone's records. */
class BackupStore(private val db: BabyDatabase, private val library: () -> Library, private val now: () -> Long) {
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

    /** Sorts a copy's records out by what the phone has. */
    private class Tally(private val records: RecordStore) {
        val newer = mutableListOf<Record>()
        var added = 0
        var kept = 0
        var refused = 0

        fun take(r: Record, problem: Any?) {
            val here = records.get(r.key)
            when {
                problem != null -> refused++
                here == null -> added++.also { newer += r }
                here.stamp < r.stamp -> newer += r
                else -> kept++
            }
        }

        fun result() = Restored(added, updated = newer.size - added, kept, refused)
    }

    /**
     * Restores records from a copy, in one transaction. A record the phone
     * doesn't have is added; one it has is replaced only by a newer version,
     * by the same rule as sync. Restored records go to the server or the
     * folder like any others. Records that break the rules are refused, not
     * stored, and so is a photo whose file the phone doesn't hold ([hasFile]
     * by SHA-256).
     */
    suspend fun restore(
        children: List<Child>,
        events: List<Event>,
        contacts: List<Contact>,
        photos: List<Photo> = emptyList(),
        hasFile: (String) -> Boolean = { true },
    ): Restored = withContext(db.queryExecutor.asCoroutineDispatcher()) {
        val library = library()
        library.records.together {
            val at = now()
            val home = library.home
            val t = Tally(library.records)
            for (c in children) t.take(LibraryRecords.of(home, c), Rules.validateChild(c, at))
            for (c in contacts) t.take(LibraryRecords.of(home, c), Rules.validateContact(c, at))
            for (e in events) t.take(LibraryRecords.of(home, e), Rules.validate(e, at))
            for (p in photos) {
                val problem = Rules.validatePhoto(p, at) ?: NO_FILE.takeIf { !p.deleted && !hasFile(p.sha256) }
                t.take(LibraryRecords.of(home, p), problem)
            }
            library.records.load(t.newer)
            t.result()
        }
    }

    private companion object {
        const val NO_FILE = "the photo's file is not on the phone"
    }
}

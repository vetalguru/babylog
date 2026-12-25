package org.vetalguru.babylog.data

import androidx.room.withTransaction
import org.vetalguru.babylog.data.LocalStore.Companion.olderThan
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.Rules

/** Reads every record for a copy in a file, and restores a copy into the phone's records. */
class BackupStore(private val db: BabyDatabase, private val now: () -> Long) {
    private val dao = db.records()
    private val backup = db.backup()

    /** Every record, deleted ones too, for a copy of the data in a file. */
    suspend fun everything(): Triple<List<Child>, List<Event>, List<Contact>> = db.withTransaction {
        Triple(
            backup.allChildren().map {
                it.toModel()
            },
            backup.allEvents().map { it.toModel() },
            backup.allContacts().map { it.toModel() },
        )
    }

    /** What a restore did: records added, records replaced by a newer copy, records kept as they were, records refused. */
    data class Restored(val added: Int, val updated: Int, val kept: Int, val refused: Int)

    /**
     * Restores records from a copy, in one transaction. A record the phone
     * doesn't have is added; one it has is replaced only by a newer version,
     * by the same rule as sync. Restored records wait to go to the server,
     * which takes an identical version as already there. Records that break
     * the rules are refused, not stored.
     */
    suspend fun restore(children: List<Child>, events: List<Event>, contacts: List<Contact>): Restored = db.withTransaction {
        var added = 0
        var updated = 0
        var kept = 0
        var refused = 0
        suspend fun <T> merge(
            local: T?,
            incomingUpd: Long,
            incomingDev: String,
            upd: (T) -> Long,
            dev: (T) -> String,
            save: suspend () -> Unit,
        ) {
            when {
                local == null -> {
                    save()
                    added++
                }

                olderThan(upd(local), dev(local), incomingUpd, incomingDev) -> {
                    save()
                    updated++
                }

                else -> kept++
            }
        }
        val at = now()
        for (c in children) {
            if (Rules.validateChild(c, at) != null) {
                refused++
                continue
            }
            merge(dao.child(c.id), c.updatedAt, c.deviceId, {
                it.updatedAt
            }, { it.deviceId }) { dao.upsertChild(c.toEntity(pending = true)) }
        }
        for (c in contacts) {
            if (Rules.validateContact(c, at) != null) {
                refused++
                continue
            }
            merge(dao.contact(c.id), c.updatedAt, c.deviceId, {
                it.updatedAt
            }, { it.deviceId }) { dao.upsertContact(c.toEntity(pending = true)) }
        }
        for (e in events) {
            if (Rules.validate(e, at) != null) {
                refused++
                continue
            }
            merge(dao.event(e.id), e.updatedAt, e.deviceId, {
                it.updatedAt
            }, { it.deviceId }) { dao.upsertEvent(e.toEntity(pending = true)) }
        }
        Restored(added, updated, kept, refused)
    }
}

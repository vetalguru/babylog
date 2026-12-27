package org.vetalguru.babylog.net

import kotlinx.coroutines.runBlocking
import org.vetalguru.babylog.data.Library
import org.vetalguru.babylog.data.LibraryRecords
import org.vetalguru.offlinesync.Record
import org.vetalguru.offlinesync.SyncServer

/** babylog's server as offline-sync needs it. */
class LibraryServer(private val api: ApiClient, private val library: Library) : SyncServer {
    override fun exchange(cursor: Long, changes: List<Record>): SyncServer.Answer {
        val kinds = changes.groupBy { it.kind }
        fun <T> of(kind: String, model: (Record) -> T) = kinds[kind].orEmpty().map(model)
        val request = SyncRequest(
            cursor,
            of(LibraryRecords.CHILD, LibraryRecords::child),
            of(LibraryRecords.EVENT, LibraryRecords::event),
            of(LibraryRecords.CONTACT, LibraryRecords::contact),
            of(LibraryRecords.PHOTO, LibraryRecords::photo),
        )
        // The library blocks its thread, and so may this.
        val res = runBlocking { api.sync(request) }
        library.filesOnServer(res.photos)
        val home = library.home
        val records = res.children.map { LibraryRecords.of(home, it) } + res.events.map { LibraryRecords.of(home, it) } +
            res.contacts.map { LibraryRecords.of(home, it) } + res.photos.map { LibraryRecords.of(home, it) }
        return SyncServer.Answer(res.cursor, res.more, records)
    }
}

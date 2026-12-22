package org.vetalguru.babylog.net

import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.photos.PhotoFiles

/**
 * One sync: push this phone's pending changes, pull what is new, and repeat
 * while the server says more or changes are still waiting. Each round is
 * applied in one transaction, so a dropped connection loses nothing: the
 * next sync starts from the stored cursor and pushes what is still pending.
 *
 * Then the photo files: upload the ones the server does not hold yet (their
 * records are on the server by then), fetch the ones this phone lacks, and
 * remove the files no photo uses any more.
 */
class SyncEngine(
    private val store: LocalStore,
    private val api: ApiClient,
    private val files: PhotoFiles? = null,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    data class Report(val rounds: Int, val pushed: Int, val pulled: Int, val cursor: Long, val uploaded: Int = 0, val downloaded: Int = 0)

    suspend fun run(maxRounds: Int = 50): Report {
        var rounds = 0
        var pushed = 0
        var pulled = 0
        while (rounds < maxRounds) {
            val children = store.pendingChildren(BATCH)
            val events = store.pendingEvents(BATCH)
            val contacts = store.pendingContacts(BATCH)
            val photos = store.pendingPhotos(BATCH)
            val res = api.sync(SyncRequest(store.cursor(), children, events, contacts, photos))
            store.applyFromServer(res.children, res.events, res.cursor, res.contacts, res.photos)
            rounds++
            pushed += children.size + events.size + contacts.size + photos.size
            pulled += res.children.size + res.events.size + res.contacts.size + res.photos.size
            val fullBatch = listOf(children.size, events.size, contacts.size, photos.size).any { it == BATCH }
            if (!res.more && !fullBatch) break
        }
        val f = files ?: return Report(rounds, pushed, pulled, store.cursor())
        return Report(rounds, pushed, pulled, store.cursor(), upload(f), download(f).also { cleanUp(f) })
    }

    private suspend fun upload(f: PhotoFiles): Int {
        var n = 0
        for (p in store.photosNotUploaded()) {
            // A photo taken on the other phone whose file has not reached the
            // server yet: nothing to send from here.
            if (!f.has(p.sha256)) continue
            try {
                api.putPhotoFile(p.id, f.read(p.sha256))
                store.markUploaded(p.id, p.sha256)
                n++
            } catch (e: ApiException) {
                // 409/422: the record changed meanwhile; the next sync sends
                // the right file. Anything else stops the uploads for now.
                if (e.status != HTTP_CONFLICT && e.status != HTTP_UNPROCESSABLE) throw e
            }
        }
        return n
    }

    private suspend fun download(f: PhotoFiles): Int {
        var n = 0
        for (p in store.photosUploaded().filterNot { f.has(it.sha256) }) {
            val bytes = api.getPhotoFile(p.id)
            // A file of another version (changed in between) waits for the next sync.
            if (PhotoFiles.sha256(bytes) == p.sha256) {
                f.write(bytes)
                n++
            }
        }
        return n
    }

    private suspend fun cleanUp(f: PhotoFiles) {
        f.keepOnly(store.liveShas(), now())
    }

    companion object {
        /** The server takes at most 1000 records of each kind a call. */
        const val BATCH = 1000
        private const val HTTP_CONFLICT = 409
        private const val HTTP_UNPROCESSABLE = 422
    }
}

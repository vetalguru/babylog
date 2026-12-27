package org.vetalguru.babylog.net

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.offlinesync.ServerSync

/**
 * One sync with the babylog server: the library pushes what the server has
 * not seen, pulls what is new, and repeats while either side has more. A
 * dropped connection loses nothing: the next sync goes on from there.
 *
 * Then the photo files: upload the ones the server does not hold yet (their
 * records are on the server by then), fetch the ones this phone lacks, and
 * remove the files no photo uses any more.
 *
 * @param name tells servers and households apart: a new one gets everything.
 */
class SyncEngine(
    private val store: LocalStore,
    private val api: ApiClient,
    private val name: String,
    private val files: PhotoFiles? = null,
    private val now: () -> Long = { System.currentTimeMillis() },
) {
    /** What a sync did; [pulled] are the records that changed here. */
    data class Report(val rounds: Int, val pushed: Int, val pulled: Int, val uploaded: Int = 0, val downloaded: Int = 0)

    // Made at the first use: it needs the database.
    private val records by lazy { ServerSync(store.library.records, LibraryServer(api, store.library), name, batch = BATCH) }

    suspend fun run(): Report {
        val r = withContext(Dispatchers.IO) { records.sync() }
        val f = files ?: return Report(r.rounds, r.sent, r.received)
        return Report(r.rounds, r.sent, r.received, upload(f), download(f).also { cleanUp(f) })
    }

    /** How many changes the server has not seen. */
    suspend fun unsent(): Int = withContext(Dispatchers.IO) { records.unsent }

    /** Forgets the server: signed in again, it gets everything once more, which changes nothing there. */
    suspend fun forget() = withContext(Dispatchers.IO) { records.forget() }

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

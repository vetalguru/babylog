package org.vetalguru.babylog.net

import org.vetalguru.babylog.data.LocalStore

/**
 * One sync: push this phone's pending changes, pull what is new, and repeat
 * while the server says more or changes are still waiting. Each round is
 * applied in one transaction, so a dropped connection loses nothing: the
 * next sync starts from the stored cursor and pushes what is still pending.
 */
class SyncEngine(private val store: LocalStore, private val api: ApiClient) {
    data class Report(val rounds: Int, val pushed: Int, val pulled: Int, val cursor: Long)

    suspend fun run(maxRounds: Int = 50): Report {
        var rounds = 0
        var pushed = 0
        var pulled = 0
        while (rounds < maxRounds) {
            val children = store.pendingChildren(BATCH)
            val events = store.pendingEvents(BATCH)
            val res = api.sync(SyncRequest(store.cursor(), children, events))
            store.applyFromServer(res.children, res.events, res.cursor)
            rounds++
            pushed += children.size + events.size
            pulled += res.children.size + res.events.size
            val fullBatch = children.size == BATCH || events.size == BATCH
            if (!res.more && !fullBatch) break
        }
        return Report(rounds, pushed, pulled, store.cursor())
    }

    companion object {
        /** The server takes at most 1000 children and 1000 events a call. */
        const val BATCH = 1000
    }
}

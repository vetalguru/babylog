package org.vetalguru.babylog.sync

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.net.ApiClient
import org.vetalguru.babylog.net.SyncEngine
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.babylog.settings.Settings

/** Where the phone's records go, if anywhere: the server it is signed in to, or a folder on a NAS. */
interface Remote {
    /** One exchange; throws an IOException to try again later. */
    suspend fun sync()

    /** How many changes it has not seen. Needs no network. */
    suspend fun unsent(): Int

    /** Leaves it: what it has seen is forgotten. The records stay here and there. */
    suspend fun forget()

    companion object {
        /** True when there is one. */
        fun isOn(context: Context): Boolean = Settings(context).session != null || FolderPrefs(context).address != null

        /** The one that is connected, or null. */
        fun of(context: Context, store: LocalStore): Remote? = when {
            Settings(context).session != null -> ServerLink(context, store)
            FolderPrefs(context).address != null -> FolderLink(context, store)
            else -> null
        }
    }
}

// The screen, a change and the clock can all start a sync: one at a time.
private val one = Mutex()

/** Runs [block], which may block, off the screen's thread and never next to another one. */
internal suspend fun <T> exclusive(block: suspend () -> T): T = withContext(Dispatchers.IO) { one.withLock { block() } }

/** The babylog server the phone is signed in to. */
private class ServerLink(context: Context, store: LocalStore) : Remote {
    private val settings = Settings(context)
    private val session = checkNotNull(settings.session)
    private val engine = SyncEngine(
        store,
        ApiClient(session.serverUrl, token = { settings.session?.token }),
        "${session.serverUrl} ${session.user.householdId}",
        PhotoFiles.of(context),
    )

    override suspend fun sync() = exclusive { engine.run() }.let { }

    override suspend fun unsent() = engine.unsent()

    override suspend fun forget() = exclusive { engine.forget() }
}

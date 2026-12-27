package org.vetalguru.babylog.sync

import android.content.Context
import kotlin.math.abs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.vetalguru.babylog.data.LocalStore
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.offlinesync.NewerFormatException
import org.vetalguru.offlinesync.SpaceMissingException
import org.vetalguru.offlinesync.Storage
import org.vetalguru.offlinesync.StorageException
import org.vetalguru.offlinesync.WrongKeyException
import org.vetalguru.offlinesync.smb.SmbFolder
import org.vetalguru.offlinesync.webdav.WebDav

enum class FolderProblem {
    BAD_ADDRESS,
    UNREACHABLE,

    /** The name, the password or the rights. */
    DENIED,
    FULL,

    /** It has records already: their code is needed. */
    TAKEN,
    WRONG_CODE,

    /** The records are not in it any more: emptied, or another disk is mounted there. */
    EMPTY,
    NEWER,
    OTHER,

    /** It worked, but the clocks differ, and the later change wins by the clock. */
    CLOCK,
}

/** Opens the folder at an address, for a user with a password. */
typealias OpenFolder = (FolderAddress, user: String, password: String) -> Storage

/** This phone's records and photos in a folder on a NAS: connect it, sync with it, leave it. */
class FolderLink(
    context: Context,
    private val store: LocalStore,
    private val files: PhotoFiles = PhotoFiles.of(context),
    private val now: () -> Long = System::currentTimeMillis,
    private val open: OpenFolder = ::openFolder,
) : Remote {
    private val prefs = FolderPrefs(context)

    /**
     * Connects a folder and syncs with it. With no [code] this is the first
     * phone, and the folder gets its records; with the code of another phone
     * the records of both become one. Nothing is lost on either side.
     * Returns what went wrong; the folder is connected only if nothing did.
     */
    suspend fun connect(address: String, user: String, password: String, code: String): FolderProblem? {
        val folder = FolderAddress.parse(address) ?: return FolderProblem.BAD_ADDRESS
        return exclusive {
            problemOf {
                open(folder, user.trim(), password).use { storage ->
                    val old = prefs.code
                    if (code.isNotBlank()) {
                        val typed = code.trim().uppercase()
                        HomeFolder.join(store.library, storage, typed)
                        prefs.code = typed
                    } else {
                        // Kept first: a start that is cut short goes on with the same code.
                        val own = old ?: HomeFolder.newCode().also { prefs.code = it }
                        HomeFolder.start(store.library, storage, own)
                        if (old == null) prefs.codeIsNew = true
                    }
                    prefs.connect(folder, user.trim(), password)
                    exchange(storage)
                }
            }
        }
    }

    override suspend fun sync() {
        val problem = exclusive { problemOf { openCurrent()?.use { exchange(it) } } }
        if (problem == FolderProblem.UNREACHABLE) throw StorageException.Offline("the folder can't be reached")
    }

    override suspend fun unsent(): Int = withContext(Dispatchers.IO) { openCurrent()?.use { folder(it).unsent } ?: 0 }

    override suspend fun forget() = exclusive {
        openCurrent()?.use { folder(it).forget() }
        prefs.disconnect()
    }

    private fun openCurrent(): Storage? = prefs.address?.let { open(it, prefs.user, prefs.password) }

    private fun folder(storage: Storage) = HomeFolder(store.library, storage, prefs.code.orEmpty(), files)

    private suspend fun exchange(storage: Storage) {
        val r = folder(storage).sync()
        files.keepOnly(store.liveShas(), now())
        prefs.synced(now(), FolderProblem.CLOCK.takeIf { abs(r.clockSkewMs) > SKEW_MS })
    }

    /** Runs [block] and says what it met; kept for the screen when a folder is connected. */
    private suspend fun problemOf(block: suspend () -> Unit): FolderProblem? {
        val problem = try {
            block()
            return null
        } catch (e: StorageException) {
            when (e) {
                is StorageException.Offline -> FolderProblem.UNREACHABLE
                is StorageException.Denied -> FolderProblem.DENIED
                is StorageException.Full -> FolderProblem.FULL
                is StorageException.NotFound, is StorageException.Broken -> FolderProblem.OTHER
            }
        } catch (_: FolderTakenException) {
            FolderProblem.TAKEN
        } catch (_: UnknownCodeException) {
            FolderProblem.WRONG_CODE
        } catch (_: WrongKeyException) {
            FolderProblem.WRONG_CODE
        } catch (_: SpaceMissingException) {
            FolderProblem.EMPTY
        } catch (_: NewerFormatException) {
            FolderProblem.NEWER
        }
        if (prefs.address != null) prefs.failed(problem)
        return problem
    }

    private companion object {
        /** Clocks this far apart decide wrongly which change is the later one. */
        const val SKEW_MS = 300_000L
    }
}

private fun openFolder(a: FolderAddress, user: String, password: String): Storage = when (a) {
    is FolderAddress.WebDav -> WebDav(a.url, user, password, allowHttp = a.plain)
    is FolderAddress.Smb -> SmbFolder(a.host, a.share, a.path, user, password)
}

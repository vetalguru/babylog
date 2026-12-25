package org.vetalguru.babylog.record

import java.time.Instant
import java.time.ZoneId
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.vetalguru.babylog.data.BackupStore
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event

/**
 * A copy of everything on the phone in one JSON file: children, records and
 * contacts, deleted ones too, in the same form the server uses. Photos stay
 * out (they are files of their own). Without a server this file is the only
 * second copy, and the way to carry the records to a new install.
 */
@Serializable
data class BackupFile(
    val format: String = Backup.FORMAT,
    val version: Int = Backup.VERSION,
    @SerialName("exported_at") val exportedAt: Long,
    val children: List<Child> = emptyList(),
    val events: List<Event> = emptyList(),
    val contacts: List<Contact> = emptyList(),
)

object Backup {
    const val FORMAT = "babylog-backup"
    const val VERSION = 1
    const val MIME = "application/json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    /** Raised for a file that is not a babylog copy, or from a newer app. */
    class NotABackup(message: String) : Exception(message)

    suspend fun export(store: BackupStore, now: Long): BackupFile {
        val (children, events, contacts) = store.everything()
        return BackupFile(exportedAt = now, children = children, events = events, contacts = contacts)
    }

    fun encode(file: BackupFile): String = json.encodeToString(BackupFile.serializer(), file)

    fun decode(text: String): BackupFile {
        val file = runCatching { json.decodeFromString(BackupFile.serializer(), text) }.getOrNull()
        val problem = when {
            file == null || file.format != FORMAT -> "not a babylog copy"
            file.version > VERSION -> "made by a newer version of the app"
            else -> return file
        }
        throw NotABackup(problem)
    }

    suspend fun restore(store: BackupStore, file: BackupFile): BackupStore.Restored =
        store.restore(file.children, file.events, file.contacts)

    /** The file's suggested name: babylog-2026-12-25.json, by the phone's date. */
    fun fileName(now: Long, zone: ZoneId): String = "babylog-${Instant.ofEpochMilli(now).atZone(zone).toLocalDate()}.json"
}

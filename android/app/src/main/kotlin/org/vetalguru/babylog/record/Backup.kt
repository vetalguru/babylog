package org.vetalguru.babylog.record

import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.vetalguru.babylog.data.BackupStore
import org.vetalguru.babylog.model.Child
import org.vetalguru.babylog.model.Contact
import org.vetalguru.babylog.model.Event
import org.vetalguru.babylog.model.Photo

/**
 * A copy of everything on the phone in one JSON file: children, records,
 * contacts and photo records, deleted ones too, in the same form the server
 * uses. The photo files themselves are not in it: the automatic copy keeps
 * them next to it (photos/<sha256>.jpg). Without a server this file is the
 * only second copy, and the way to carry the records to a new install.
 *
 * Version 1 since 0.4.0; [photos] came in 0.5.0 and is optional, so a 0.4.0
 * file reads as one without photos, and 0.4.0 skips the field.
 */
@Serializable
data class BackupFile(
    val format: String = Backup.FORMAT,
    val version: Int = Backup.VERSION,
    @SerialName("exported_at") val exportedAt: Long,
    val children: List<Child> = emptyList(),
    val events: List<Event> = emptyList(),
    val contacts: List<Contact> = emptyList(),
    val photos: List<Photo> = emptyList(),
)

object Backup {
    const val FORMAT = "babylog-backup"
    const val VERSION = 1
    const val MIME = "application/json"
    private const val GZIP_0 = 0x1f.toByte()
    private const val GZIP_1 = 0x8b.toByte()

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    /** Raised for a file that is not a babylog copy, or from a newer app. */
    class NotABackup(message: String) : Exception(message)

    suspend fun export(store: BackupStore, now: Long): BackupFile {
        val all = store.everything()
        return BackupFile(exportedAt = now, children = all.children, events = all.events, contacts = all.contacts, photos = all.photos)
    }

    fun encode(file: BackupFile): String = json.encodeToString(BackupFile.serializer(), file)

    /** Reads a copy as plain JSON or gzip-compressed JSON (the automatic copies). */
    fun decodeBytes(bytes: ByteArray): BackupFile {
        val gzip = bytes.size >= 2 && bytes[0] == GZIP_0 && bytes[1] == GZIP_1
        val text = if (gzip) {
            runCatching { GZIPInputStream(bytes.inputStream()).use { it.readBytes() } }.getOrNull()?.decodeToString()
                ?: throw NotABackup("not a babylog copy")
        } else {
            bytes.decodeToString()
        }
        return decode(text)
    }

    /** Compresses [text] with gzip, as the automatic copies are written. */
    fun gzip(text: String): ByteArray =
        ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(text.toByteArray()) } }.toByteArray()

    /** Records not deleted in [file]: what a copy holds for the person. */
    fun liveCount(file: BackupFile): Int =
        file.children.count { !it.deleted } + file.events.count { !it.deleted } + file.contacts.count { !it.deleted } +
            file.photos.count { !it.deleted }

    fun decode(text: String): BackupFile {
        val file = runCatching { json.decodeFromString(BackupFile.serializer(), text) }.getOrNull()
        val problem = when {
            file == null || file.format != FORMAT -> "not a babylog copy"
            file.version > VERSION -> "made by a newer version of the app"
            else -> return file
        }
        throw NotABackup(problem)
    }

    /** Restores [file]; a photo record goes in only if [hasFile] says the phone holds its file. */
    suspend fun restore(store: BackupStore, file: BackupFile, hasFile: (String) -> Boolean): BackupStore.Restored =
        store.restore(file.children, file.events, file.contacts, file.photos, hasFile)

    /** The file's suggested name: babylog-2026-12-25.json, by the phone's date. */
    fun fileName(now: Long, zone: ZoneId): String = "babylog-${Instant.ofEpochMilli(now).atZone(zone).toLocalDate()}.json"
}

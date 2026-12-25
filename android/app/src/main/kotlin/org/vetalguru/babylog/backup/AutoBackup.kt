package org.vetalguru.babylog.backup

import java.io.IOException
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import org.vetalguru.babylog.data.BackupStore
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.babylog.record.Backup
import org.vetalguru.babylog.record.BackupFile

/**
 * The automatic copy: the same data as "Save a copy", gzip-compressed,
 * written into [folder] when the data changed since the last one, with the
 * photo files next to it in photos/. Each copy is a new file, so a failed
 * write never spoils the one before it. Which copies of this phone
 * ([device]) stay is [Retention]'s rule: they reach back for years. Copies
 * of another phone sharing the folder are left alone. Photo files stay,
 * because an older copy may still name them.
 */
class AutoBackup(
    private val store: BackupStore,
    private val photos: PhotoFiles,
    private val folder: BackupFolder,
    private val device: String,
    private val now: () -> Long,
    private val zone: ZoneId,
) {
    /**
     * What a run did: [written] is the new copy's name, or null when nothing
     * changed since [hash]; [size] the copy's size before compression;
     * [drop] the records in the copy before and in this one, when this one
     * holds far fewer.
     */
    data class Saved(val written: String?, val hash: String, val size: Int = 0, val drop: Pair<Int, Int>? = null)

    /** A copy found in the folder. */
    data class Found(val name: String, val file: BackupFile)

    /** Writes a new copy unless the data is the same as the copy with [lastHash] and that copy is still there. */
    @Throws(IOException::class)
    suspend fun run(lastHash: String?): Saved {
        val file = Backup.export(store, now())
        val body = Backup.encode(file.copy(exportedAt = 0))
        val hash = PhotoFiles.sha256(body.toByteArray())
        val mine = folder.list().mapNotNull { e -> e.name.takeIf { it.startsWith(prefix(device)) }?.let(Retention::parse) }
        if (hash == lastHash && mine.isNotEmpty()) return Saved(null, hash, body.length)
        savePhotos(file)
        val records = Backup.liveCount(file)
        val name = autoName(device, file.exportedAt, zone, records)
        val text = Backup.encode(file)
        folder.write(name, Backup.gzip(text))
        val copies = mine + listOfNotNull(Retention.parse(name))
        val keep = Retention.keep(copies, Instant.ofEpochMilli(file.exportedAt).atZone(zone).toLocalDate())
        copies.filter { it.name !in keep }.forEach { folder.delete(it.name) }
        val before = mine.maxByOrNull { it.stamp }?.records
        return Saved(name, hash, text.length, before?.takeIf { dropped(it, records) }?.let { it to records })
    }

    private fun savePhotos(file: BackupFile) {
        val live = file.photos.filter { !it.deleted && photos.has(it.sha256) }.map { it.sha256 }.toSet()
        if (live.isEmpty()) return
        val dir = folder.dir(PHOTOS)
        val there = dir.list().map { it.name }.toSet()
        for (sha in live) {
            if ("$sha.jpg" !in there) dir.write("$sha.jpg", photos.read(sha))
        }
    }

    /** The newest copy in the folder that reads as a babylog copy: automatic or saved by hand. */
    @Throws(IOException::class)
    fun newest(): Found? = folder.list()
        .filter { it.name.startsWith("babylog") && (it.name.endsWith(".json") || it.name.endsWith(".json.gz")) }
        .sortedWith(compareByDescending<BackupFolder.Entry> { it.modified }.thenByDescending { it.name })
        .firstNotNullOfOrNull { e ->
            runCatching { Found(e.name, Backup.decodeBytes(folder.read(e.name))) }.getOrNull()
        }

    /** Brings the photo files of [found] back from photos/, then restores its records. */
    @Throws(IOException::class)
    suspend fun restore(found: Found): BackupStore.Restored {
        val wanted = found.file.photos.filter { !it.deleted && !photos.has(it.sha256) }.map { it.sha256 }.toSet()
        if (wanted.isNotEmpty()) {
            val dir = folder.dir(PHOTOS)
            val there = dir.list().map { it.name }.toSet()
            for (sha in wanted) {
                // A file that doesn't match its name is left out, and so is its photo record.
                if ("$sha.jpg" in
                    there
                ) {
                    runCatching { dir.read("$sha.jpg") }.getOrNull()?.takeIf { PhotoFiles.sha256(it) == sha }?.let(photos::write)
                }
            }
        }
        return Backup.restore(store, found.file, photos::has)
    }

    companion object {
        const val PHOTOS = "photos"

        /** A copy with less than half the records of the one before, and at least this many fewer, is a sharp drop. */
        private const val DROP_MIN = 20

        fun dropped(before: Int, now: Int): Boolean = now * 2 < before && before - now >= DROP_MIN

        private const val DEVICE_CHARS = 8
        private val stamp = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")

        /** The start of this phone's copy names: babylog-auto-<first 8 characters of its device id>-. */
        fun prefix(device: String): String = "babylog-auto-${device.filter { it.isLetterOrDigit() }.take(DEVICE_CHARS)}-"

        /**
         * babylog-auto-1a2b3c4d-2026-12-25-101500-n1234.json.gz, by the phone's
         * time, with the records in it: one phone's names sort by time.
         */
        fun autoName(device: String, at: Long, zone: ZoneId, records: Int): String =
            prefix(device) + stamp.format(Instant.ofEpochMilli(at).atZone(zone)) + "-n$records.json.gz"
    }
}

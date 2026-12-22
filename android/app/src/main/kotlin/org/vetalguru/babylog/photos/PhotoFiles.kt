package org.vetalguru.babylog.photos

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/**
 * The JPEG files of the photos in [dir] (the app's own files, not the
 * gallery), named by their SHA-256: a file is the exact version a record
 * names, and a changed photo is a new file. A file is written through a
 * temporary file, so a reader never sees half of one.
 */
class PhotoFiles(private val dir: File) {
    fun file(sha256: String): File = File(dir, "$sha256.jpg")

    fun has(sha256: String): Boolean = file(sha256).isFile

    fun read(sha256: String): ByteArray = file(sha256).readBytes()

    /** Stores [bytes] and returns their SHA-256, the name of the file. */
    @Throws(IOException::class)
    fun write(bytes: ByteArray): String {
        val sha = sha256(bytes)
        if (has(sha)) return sha
        if (!dir.isDirectory && !dir.mkdirs()) throw IOException("cannot create $dir")
        val tmp = File.createTempFile(".photo-", ".tmp", dir)
        try {
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(file(sha))) throw IOException("cannot move $tmp to ${file(sha)}")
        } finally {
            tmp.delete()
        }
        return sha
    }

    /**
     * Removes the files no record uses any more ([keep] are the SHA-256 of
     * the photos not deleted). Files younger than [graceMs] stay, because a
     * new photo's file is written just before its record.
     */
    fun keepOnly(keep: Set<String>, nowMs: Long, graceMs: Long = GRACE_MS): Int {
        var removed = 0
        dir.listFiles()?.forEach { f ->
            val sha = f.name.removeSuffix(".jpg")
            val ours = f.name.endsWith(".jpg") && !f.name.startsWith(".")
            if (ours && sha !in keep && nowMs - f.lastModified() > graceMs && f.delete()) removed++
        }
        return removed
    }

    companion object {
        /** The app's photo folder: files/photos, private to the app, left out of backups. */
        fun of(context: android.content.Context): PhotoFiles = PhotoFiles(File(context.filesDir, "photos"))

        /** A new photo's file waits this long for its record before it can go. */
        const val GRACE_MS = 3_600_000L

        /** The SHA-256 of [bytes] as 64 lower-case hex digits, as the server checks it. */
        fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
    }
}

package org.vetalguru.babylog.backup

import java.io.IOException

/**
 * A folder the user picked outside the app (it stays after the app is
 * removed), where the automatic copies go. Every call throws [IOException]
 * when the folder can't be reached, for example after the app lost the
 * permission or the folder was deleted.
 */
interface BackupFolder {
    /** A file in the folder: its name and when it was last written (ms). */
    data class Entry(val name: String, val modified: Long)

    @Throws(IOException::class)
    fun list(): List<Entry>

    @Throws(IOException::class)
    fun read(name: String): ByteArray

    /** Writes [bytes] as [name], replacing a file of that name. */
    @Throws(IOException::class)
    fun write(name: String, bytes: ByteArray)

    @Throws(IOException::class)
    fun delete(name: String)

    /** The folder [name] inside this one, made if it isn't there. */
    @Throws(IOException::class)
    fun dir(name: String): BackupFolder
}

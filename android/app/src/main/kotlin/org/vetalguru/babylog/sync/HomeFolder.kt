package org.vetalguru.babylog.sync

import org.vetalguru.babylog.data.Library
import org.vetalguru.babylog.data.LibraryRecords
import org.vetalguru.babylog.photos.PhotoFiles
import org.vetalguru.offlinesync.BlobRef
import org.vetalguru.offlinesync.Blobs
import org.vetalguru.offlinesync.FolderSync
import org.vetalguru.offlinesync.Record
import org.vetalguru.offlinesync.SpaceFolder
import org.vetalguru.offlinesync.SpaceSecret
import org.vetalguru.offlinesync.Storage
import org.vetalguru.offlinesync.WrongKeyException

/** The code opens nothing in this folder. */
class UnknownCodeException : IllegalArgumentException("no records in this folder open with the code")

/** The folder has records of another phone, so it takes their code to join them. */
class FolderTakenException : IllegalStateException("the folder has records already")

/**
 * The records and photos in a folder on a NAS, with no server: every phone
 * writes files of its own there, encrypted with a key made from the code,
 * and reads those of the others. Blocks.
 */
class HomeFolder(library: Library, storage: Storage, code: String, files: PhotoFiles) {
    private val sync =
        FolderSync(storage, library.records, library.home, secret(code), LibraryPhotos(files))

    fun sync(): FolderSync.Report = sync.sync()

    /** How many changes are not in the folder yet. Needs no network. */
    val unsent: Int get() = sync.unsent

    /** Leaves the folder. The records stay here and there. */
    fun forget() = sync.forget()

    companion object {
        private const val APP = "babylog"

        /** A code for [start]. Keep it before the call: one that was cut short goes on with the same code. */
        fun newCode(): String = SpaceSecret.random().code

        private fun secret(code: String) = SpaceSecret.parse(code) ?: throw UnknownCodeException()

        /** The first phone: the folder gets its records. */
        fun start(library: Library, storage: Storage, code: String) {
            val secret = secret(code)
            if ((SpaceFolder.spaces(storage, APP) - library.home).isNotEmpty()) throw FolderTakenException()
            try {
                SpaceFolder.create(storage, library.home, APP, secret)
            } catch (e: WrongKeyException) {
                throw FolderTakenException().initCause(e)
            }
        }

        /** Another phone: its records and those in the folder become one. */
        fun join(library: Library, storage: Storage, code: String) {
            val secret = secret(code)
            val there = SpaceFolder.find(storage, APP, secret) ?: throw UnknownCodeException()
            library.records.moveSpace(LibraryRecords.HOME, there)
        }
    }
}

/** The photos' files for a folder. */
internal class LibraryPhotos(private val files: PhotoFiles) : Blobs {
    override val kinds = setOf(LibraryRecords.PHOTO)

    override fun refs(record: Record): List<BlobRef> = LibraryRecords.photo(record).let { listOf(BlobRef(it.sha256, it.size)) }
    override fun has(sha256: String): Boolean = files.has(sha256)
    override fun read(sha256: String): ByteArray = files.read(sha256)
    override fun write(sha256: String, bytes: ByteArray) {
        check(files.write(bytes) == sha256) { "a photo with another content" }
    }
}

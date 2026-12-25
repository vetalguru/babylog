package org.vetalguru.babylog.backup

import java.io.IOException

/** A folder in memory for the tests; [broken] makes every call fail as a folder that can't be reached. */
class MemoryFolder(private var clock: Long = 0) : BackupFolder {
    val files = sortedMapOf<String, Pair<ByteArray, Long>>()
    private val dirs = mutableMapOf<String, MemoryFolder>()
    var broken = false

    private fun check() {
        if (broken) throw IOException("no permission for the folder")
    }

    override fun list(): List<BackupFolder.Entry> {
        check()
        return files.map { (name, f) -> BackupFolder.Entry(name, f.second) }
    }

    override fun read(name: String): ByteArray {
        check()
        return files[name]?.first ?: throw IOException("no $name")
    }

    override fun write(name: String, bytes: ByteArray) {
        check()
        files[name] = bytes to ++clock
    }

    override fun delete(name: String) {
        check()
        files.remove(name)
    }

    override fun dir(name: String): BackupFolder {
        check()
        return dirs.getOrPut(name) { MemoryFolder() }
    }

    /** Places a file written at [modified], as another phone or a person would. */
    fun put(name: String, text: String, modified: Long) {
        files[name] = text.toByteArray() to modified
    }
}

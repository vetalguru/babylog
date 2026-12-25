package org.vetalguru.babylog.backup

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.webkit.MimeTypeMap
import java.io.FileNotFoundException
import java.io.IOException

/**
 * A folder the user picked in the system's file picker (a document tree),
 * reached through the app's lasting permission for it.
 */
class SafFolder(
    private val resolver: ContentResolver,
    private val tree: Uri,
    private val docId: String = DocumentsContract.getTreeDocumentId(tree),
) : BackupFolder {
    private data class Child(val id: String, val name: String, val modified: Long, val dir: Boolean)

    private val self: Uri get() = DocumentsContract.buildDocumentUriUsingTree(tree, docId)

    private fun children(): List<Child> = io {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val cols =
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_MIME_TYPE)
        val c = resolver.query(uri, cols, null, null, null) ?: throw IOException("the folder can't be read")
        c.use {
            buildList {
                while (it.moveToNext()) {
                    add(
                        Child(it.getString(0), it.getString(1), it.getLong(2), it.getString(3) == Document.MIME_TYPE_DIR),
                    )
                }
            }
        }
    }

    private fun find(name: String): Child? = children().firstOrNull { it.name == name }

    private fun uri(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    override fun list(): List<BackupFolder.Entry> = children().filter { !it.dir }.map { BackupFolder.Entry(it.name, it.modified) }

    override fun read(name: String): ByteArray = io {
        val f = find(name) ?: throw FileNotFoundException(name)
        resolver.openInputStream(uri(f.id))?.use { it.readBytes() } ?: throw IOException("$name can't be read")
    }

    override fun write(name: String, bytes: ByteArray) = io {
        val old = find(name)
        val target = old?.let { uri(it.id) }
            ?: DocumentsContract.createDocument(resolver, self, mimeOf(name), name)
            ?: throw IOException("$name can't be made")
        try {
            resolver.openOutputStream(target, "wt")?.use { it.write(bytes) } ?: throw IOException("$name can't be written")
        } catch (e: IOException) {
            // Leave no half-written new file behind; the reader skips a broken one anyway.
            if (old == null) runCatching { DocumentsContract.deleteDocument(resolver, target) }
            throw e
        }
    }

    override fun delete(name: String) = io {
        find(name)?.let { DocumentsContract.deleteDocument(resolver, uri(it.id)) }
        Unit
    }

    override fun dir(name: String): BackupFolder = io {
        val id = children().firstOrNull { it.name == name && it.dir }?.id
            ?: DocumentsContract.createDocument(resolver, self, Document.MIME_TYPE_DIR, name)?.let { DocumentsContract.getDocumentId(it) }
            ?: throw IOException("the folder $name can't be made")
        SafFolder(resolver, tree, id)
    }

    internal companion object {
        private const val ANY = "application/octet-stream"

        /**
         * The type a new file is made with: the one the system gives its last
         * extension, so the provider keeps the name as it is. With another
         * type it adds an extension of its own: babylog 0.6.0 made
         * "….json.gz" as application/json and got "….json.gz.json".
         */
        fun mimeOf(name: String, lookup: (String) -> String? = { MimeTypeMap.getSingleton().getMimeTypeFromExtension(it) }): String {
            val ext = name.substringAfterLast('.', "").lowercase()
            return ext.takeIf { it.isNotEmpty() && '/' !in it }?.let(lookup) ?: ANY
        }

        /** The provider's own failures (permission gone, folder deleted) as [IOException]. */
        inline fun <T> io(block: () -> T): T = try {
            block()
        } catch (e: SecurityException) {
            throw IOException("no permission for the folder", e)
        } catch (e: IllegalArgumentException) {
            throw IOException("the folder is gone", e)
        }
    }
}

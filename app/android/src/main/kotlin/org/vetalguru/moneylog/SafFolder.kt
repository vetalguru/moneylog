package org.vetalguru.moneylog

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import java.io.FileNotFoundException
import java.io.IOException
import org.vetalguru.moneylog.client.BackupFolder

/**
 * A folder picked in the system's file picker (a document tree), reached
 * through the app's lasting permission for it.
 */
class SafFolder(private val resolver: ContentResolver, private val tree: Uri) : BackupFolder {
    private data class Child(val id: String, val name: String, val modified: Long)

    private val root = DocumentsContract.getTreeDocumentId(tree)

    private fun children(): List<Child> = io {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, root)
        val columns = arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_LAST_MODIFIED)
        val c = resolver.query(uri, columns, null, null, null) ?: throw IOException("the folder can't be read")
        c.use { buildList { while (it.moveToNext()) add(Child(it.getString(0), it.getString(1), it.getLong(2))) } }
    }

    private fun find(name: String) = children().find { it.name == name }?.let { uri(it.id) }
    private fun uri(id: String): Uri = DocumentsContract.buildDocumentUriUsingTree(tree, id)

    override fun list() = children().map { BackupFolder.Entry(it.name, it.modified) }

    override fun read(name: String): ByteArray = io {
        val file = find(name) ?: throw FileNotFoundException(name)
        resolver.openInputStream(file)?.use { it.readBytes() } ?: throw IOException("$name can't be read")
    }

    override fun write(name: String, bytes: ByteArray): Unit = io {
        val old = find(name)
        val target = old
            ?: DocumentsContract.createDocument(resolver, uri(root), "application/gzip", name)
            ?: throw IOException("$name can't be made")
        try {
            resolver.openOutputStream(target, "wt")?.use { it.write(bytes) } ?: throw IOException("$name can't be written")
        } catch (e: IOException) {
            // Leave no half-written new file behind.
            if (old == null) runCatching { DocumentsContract.deleteDocument(resolver, target) }
            throw e
        }
    }

    override fun delete(name: String): Unit = io {
        find(name)?.let { DocumentsContract.deleteDocument(resolver, it) }
    }

    private companion object {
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

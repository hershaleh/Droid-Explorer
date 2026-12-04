package com.droidexplorer.app

import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import android.webkit.MimeTypeMap
import java.io.File
import java.io.FileNotFoundException

/**
 * Prototype of the "file layer" idea: Droid Explorer shows up in the system document picker, so any app that
 * uses the picker can open and save files through it. This first version exposes one app-owned folder (the
 * "shared box"); smart folders and remote sources come later, after real apps prove the approach works.
 *
 * Document ids are paths relative to the box. Every id is checked to stay inside the box.
 */
class ExplorerDocumentsProvider : DocumentsProvider() {

    private val box: File get() = File(context!!.filesDir, "shared").also { it.mkdirs() }

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<String>?): Cursor {
        val c = MatrixCursor(projection ?: ROOT_COLUMNS)
        c.newRow()
            .add(Root.COLUMN_ROOT_ID, ROOT_ID)
            .add(Root.COLUMN_DOCUMENT_ID, "")
            .add(Root.COLUMN_TITLE, "Droid Explorer")
            .add(Root.COLUMN_FLAGS, Root.FLAG_SUPPORTS_CREATE or Root.FLAG_SUPPORTS_IS_CHILD or Root.FLAG_SUPPORTS_SEARCH)
            .add(Root.COLUMN_ICON, R_ICON)
            .add(Root.COLUMN_AVAILABLE_BYTES, box.usableSpace)
        return c
    }

    override fun queryDocument(documentId: String, projection: Array<String>?): Cursor {
        val c = MatrixCursor(projection ?: DOC_COLUMNS)
        addRow(c, fileOf(documentId))
        return c
    }

    override fun queryChildDocuments(parentDocumentId: String, projection: Array<String>?, sortOrder: String?): Cursor {
        val c = MatrixCursor(projection ?: DOC_COLUMNS)
        val dir = fileOf(parentDocumentId)
        if (!dir.isDirectory) throw FileNotFoundException("Not a folder: $parentDocumentId")
        dir.listFiles()?.filter { !isTemp(it) }?.forEach { addRow(c, it) }
        return c
    }

    override fun querySearchDocuments(rootId: String, query: String, projection: Array<String>?): Cursor {
        val c = MatrixCursor(projection ?: DOC_COLUMNS)
        val q = query.trim().lowercase()
        if (q.isEmpty()) return c
        var found = 0
        box.walkTopDown().filter { it != box && !isTemp(it) && it.name.lowercase().contains(q) }.forEach {
            if (found++ < MAX_SEARCH_RESULTS) addRow(c, it)
        }
        return c
    }

    override fun openDocument(documentId: String, mode: String, signal: CancellationSignal?): ParcelFileDescriptor {
        val f = fileOf(documentId)
        if (f.isDirectory) throw FileNotFoundException("Is a folder: $documentId")
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.parseMode(mode))
    }

    override fun createDocument(parentDocumentId: String, mimeType: String, displayName: String): String {
        val parent = fileOf(parentDocumentId)
        if (!parent.isDirectory) throw FileNotFoundException("Not a folder: $parentDocumentId")
        val name = safeName(displayName)
        var target = File(parent, name)
        var i = 1
        while (target.exists()) {
            target = File(parent, uniqueName(name, i++))
        }
        val ok = if (mimeType == Document.MIME_TYPE_DIR) target.mkdir() else target.createNewFile()
        if (!ok) throw FileNotFoundException("Cannot create $name")
        return idOf(target)
    }

    override fun deleteDocument(documentId: String) {
        val f = fileOf(documentId)
        if (f == box) throw SecurityException("The root cannot be deleted")
        if (!f.deleteRecursively()) throw FileNotFoundException("Cannot delete $documentId")
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        val f = fileOf(documentId)
        if (f == box) throw SecurityException("The root cannot be renamed")
        val target = File(f.parentFile, safeName(displayName))
        if (target.exists()) throw FileNotFoundException("Name already exists")
        if (!f.renameTo(target)) throw FileNotFoundException("Cannot rename $documentId")
        return idOf(target)
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        val parent = fileOf(parentDocumentId).canonicalFile.toPath()
        return fileOf(documentId).canonicalFile.toPath().startsWith(parent)
    }

    private fun addRow(c: MatrixCursor, f: File) {
        if (!f.exists()) throw FileNotFoundException("Missing ${f.name}")
        val isDir = f.isDirectory
        var flags = Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME
        flags = flags or if (isDir) Document.FLAG_DIR_SUPPORTS_CREATE else Document.FLAG_SUPPORTS_WRITE
        c.newRow()
            .add(Document.COLUMN_DOCUMENT_ID, idOf(f))
            .add(Document.COLUMN_DISPLAY_NAME, if (f == box) "Droid Explorer" else f.name)
            .add(Document.COLUMN_SIZE, if (isDir) null else f.length())
            .add(Document.COLUMN_MIME_TYPE, if (isDir) Document.MIME_TYPE_DIR else mimeOf(f))
            .add(Document.COLUMN_LAST_MODIFIED, f.lastModified())
            .add(Document.COLUMN_FLAGS, flags)
    }

    /** Resolves a document id to a file and refuses anything that escapes the box (for example "../x"). */
    internal fun fileOf(documentId: String): File {
        val f = File(box, documentId).canonicalFile
        val root = box.canonicalFile
        if (f != root && !f.toPath().startsWith(root.toPath())) throw SecurityException("Outside the box: $documentId")
        if (!f.exists()) throw FileNotFoundException("Missing: $documentId")
        return f
    }

    private fun idOf(f: File): String {
        val root = box.canonicalFile.toPath()
        return root.relativize(f.canonicalFile.toPath()).toString()
    }

    private fun isTemp(f: File) = f.name.startsWith(".") && (f.name.endsWith(".part") || f.name.endsWith(".part.meta"))

    private fun safeName(name: String): String {
        val n = name.replace('/', '_').replace('\\', '_').trim()
        if (n.isEmpty() || n == "." || n == "..") throw FileNotFoundException("Bad name")
        return n
    }

    private fun uniqueName(name: String, i: Int): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) "${name.substring(0, dot)} ($i)${name.substring(dot)}" else "$name ($i)"
    }

    private fun mimeOf(f: File): String {
        val ext = f.extension.lowercase()
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
    }

    companion object {
        const val ROOT_ID = "box"
        private const val MAX_SEARCH_RESULTS = 200
        private val R_ICON = android.R.drawable.ic_menu_agenda
        private val ROOT_COLUMNS = arrayOf(
            Root.COLUMN_ROOT_ID, Root.COLUMN_DOCUMENT_ID, Root.COLUMN_TITLE,
            Root.COLUMN_FLAGS, Root.COLUMN_ICON, Root.COLUMN_AVAILABLE_BYTES,
        )
        private val DOC_COLUMNS = arrayOf(
            Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_SIZE,
            Document.COLUMN_MIME_TYPE, Document.COLUMN_LAST_MODIFIED, Document.COLUMN_FLAGS,
        )
    }
}

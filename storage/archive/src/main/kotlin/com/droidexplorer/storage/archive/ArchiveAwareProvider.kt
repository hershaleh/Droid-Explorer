package com.droidexplorer.storage.archive

import com.droidexplorer.core.capabilities.CapabilitySet
import com.droidexplorer.storage.api.StorageException
import com.droidexplorer.storage.api.StorageItem
import com.droidexplorer.storage.api.StorageProvider
import com.droidexplorer.storage.api.TransferListener
import com.droidexplorer.storage.api.TransferResult
import java.io.File

/** Message of the error raised when something tries to change the inside of an archive. */
const val ARCHIVE_READ_ONLY = "Archive is read-only"

/**
 * Lets a .zip (and read-only .7z / .tar / .tar.gz / .tar.bz2 / .tar.xz) file be opened like a folder, as Windows does: "/sdcard/a.zip/docs" lists the folder "docs" inside a.zip.
 * Browsing and copying out are supported; changing an archive from the inside is not (yet), so those calls fail with
 * [ARCHIVE_READ_ONLY]. Everything outside archives goes to [base] unchanged.
 */
class ArchiveAwareProvider(private val base: StorageProvider) : StorageProvider {
    override val capabilities: CapabilitySet get() = base.capabilities

    /** An archive file and the folder path inside it. */
    private data class Location(val zip: File, val inner: String)

    private fun resolve(path: String): Location? {
        val parts = path.split('/')
        var current = ""
        for (i in parts.indices) {
            current = if (i == 0) parts[0] else "$current/${parts[i]}"
            if (Archives.isArchive(parts[i]) && File(current).isFile) {
                return Location(File(current), parts.drop(i + 1).joinToString("/"))
            }
        }
        return null
    }

    override fun isReadOnly(path: String): Boolean = resolve(path) != null

    override fun list(path: String, includeHidden: Boolean): List<StorageItem> {
        val loc = resolve(path) ?: return base.list(path, includeHidden)
        val prefix = path.trimEnd('/')
        return try {
            Archives.list(loc.zip, loc.inner)
                .filter { includeHidden || !it.name.startsWith(".") }
                .map { StorageItem("$prefix/${it.name}", it.name, it.isDirectory, it.size, it.time, it.name.startsWith(".")) }
        } catch (e: ArchiveException) {
            throw StorageException(e.message ?: "archive", e)
        }
    }

    private fun readOnly(): Nothing = throw StorageException(ARCHIVE_READ_ONLY)

    override fun createFolder(parent: String, name: String): StorageItem =
        if (resolve(parent) != null) readOnly() else base.createFolder(parent, name)

    override fun rename(path: String, newName: String): StorageItem =
        if (resolve(path)?.inner?.isNotEmpty() == true) readOnly() else base.rename(path, newName)

    override fun copy(path: String, targetFolder: String): StorageItem =
        if (resolve(path)?.inner?.isNotEmpty() == true || resolve(targetFolder) != null) readOnly() else base.copy(path, targetFolder)

    override fun move(path: String, targetFolder: String): StorageItem =
        if (resolve(path)?.inner?.isNotEmpty() == true || resolve(targetFolder) != null) readOnly() else base.move(path, targetFolder)

    override fun delete(path: String) {
        if (resolve(path)?.inner?.isNotEmpty() == true) readOnly() else base.delete(path)
    }

    override fun transfer(sources: List<String>, targetFolder: String, move: Boolean, listener: TransferListener): TransferResult {
        if (resolve(targetFolder) != null) readOnly()
        val located = sources.map { it to resolve(it) }
        // A source that is the archive file itself is an ordinary file; only paths inside it are special.
        val inside = located.filter { it.second?.inner?.isNotEmpty() == true }
        if (inside.isEmpty()) return base.transfer(sources, targetFolder, move, listener)
        if (move || inside.size != sources.size) readOnly()
        val zips = inside.map { it.second!!.zip.path }.distinct()
        if (zips.size != 1) readOnly()
        return Archives.extract(inside.first().second!!.zip, File(targetFolder), listener, select = inside.map { it.second!!.inner })
    }
}

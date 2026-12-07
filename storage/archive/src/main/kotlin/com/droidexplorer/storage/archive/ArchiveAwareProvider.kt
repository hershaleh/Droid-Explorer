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
 * Browsing and copying out are supported. A .zip can also be changed from the inside (add files, new folder,
 * delete); other archive types fail with [ARCHIVE_READ_ONLY]. Everything outside archives goes to [base] unchanged.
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

    /** A .zip can be changed from the inside (files added, folders made, items deleted); the other archive types cannot. */
    private fun writableZip(loc: Location?) = loc != null && Archives.isZip(loc.zip.name)

    override fun isReadOnly(path: String): Boolean { val loc = resolve(path); return loc != null && !writableZip(loc) }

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

    override fun createFolder(parent: String, name: String): StorageItem {
        val loc = resolve(parent) ?: return base.createFolder(parent, name)
        if (!writableZip(loc)) readOnly()
        val inner = (if (loc.inner.isEmpty()) name else loc.inner + "/" + name)
        if (Archives.list(loc.zip, loc.inner).any { it.name.equals(name, ignoreCase = true) }) throw StorageException("Already exists: $name")
        ZipArchive.modify(loc.zip, addFolders = listOf(inner))
        return StorageItem(parent.trimEnd('/') + "/" + name, name, true, 0, System.currentTimeMillis(), false)
    }

    override fun rename(path: String, newName: String): StorageItem {
        val loc = resolve(path)
        if (loc?.inner?.isNotEmpty() != true) return base.rename(path, newName)
        if (!writableZip(loc)) readOnly()
        if (newName.isBlank() || newName.contains('/') || newName.contains('\\') || newName == "." || newName == "..") throw StorageException("Invalid name: $newName")
        val parentInner = loc.inner.substringBeforeLast('/', "")
        val oldName = loc.inner.substringAfterLast('/')
        val siblings = Archives.list(loc.zip, parentInner)
        if (!newName.equals(oldName, ignoreCase = true) && siblings.any { it.name.equals(newName, ignoreCase = true) }) throw StorageException("Already exists: $newName")
        val isDir = siblings.firstOrNull { it.name == oldName }?.isDirectory ?: false
        ZipArchive.modify(loc.zip, rename = loc.inner to (if (parentInner.isEmpty()) newName else "$parentInner/$newName"))
        return StorageItem(path.substringBeforeLast('/') + "/" + newName, newName, isDir, 0, System.currentTimeMillis(), newName.startsWith("."))
    }

    override fun copy(path: String, targetFolder: String): StorageItem =
        if (resolve(path)?.inner?.isNotEmpty() == true || resolve(targetFolder) != null) readOnly() else base.copy(path, targetFolder)

    override fun move(path: String, targetFolder: String): StorageItem =
        if (resolve(path)?.inner?.isNotEmpty() == true || resolve(targetFolder) != null) readOnly() else base.move(path, targetFolder)
    // (copy and move of one item go through transfer() in the app; these two stay read-only for archives.)

    override fun delete(path: String) {
        val loc = resolve(path)
        if (loc?.inner?.isNotEmpty() != true) return base.delete(path)
        if (!writableZip(loc)) readOnly()
        ZipArchive.modify(loc.zip, remove = listOf(loc.inner))
    }

    /** Adds ordinary files and folders to a zip. A move removes the sources only after the zip was rewritten. */
    private fun transferIntoZip(sources: List<String>, target: Location, move: Boolean, listener: TransferListener): TransferResult {
        if (!writableZip(target)) readOnly()
        if (sources.any { resolve(it)?.inner?.isNotEmpty() == true }) readOnly() // archive to archive: extract first
        val files = sources.map { File(it) }
        if (files.any { it.canonicalPath == target.zip.canonicalPath }) throw StorageException("Cannot add an archive to itself")
        val result = ZipArchive.modify(target.zip, add = files, into = target.inner, listener = listener)
        if (move && !result.cancelled) files.forEach { base.delete(it.path) }
        return result
    }

    override fun transfer(sources: List<String>, targetFolder: String, move: Boolean, listener: TransferListener): TransferResult {
        val targetLoc = resolve(targetFolder)
        if (targetLoc != null) return transferIntoZip(sources, targetLoc, move, listener)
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

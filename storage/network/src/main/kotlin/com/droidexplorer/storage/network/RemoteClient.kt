package com.droidexplorer.storage.network

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/** One file or folder on a remote (or local) file system. */
data class RemoteEntry(
    val name: String,
    val isDirectory: Boolean,
    val size: Long,
    val modifiedMillis: Long,
    /** A shortcut (symbolic link). A shortcut to a folder is shown as a folder but never copied into or deleted through. */
    val isLink: Boolean = false,
)

/**
 * The few operations a network protocol must offer. Paths are absolute and use "/" ("/" is the root).
 * Everything blocks: call from a background thread. [openRead] and [openWrite] may use their own connection,
 * so a copy from one place to another place on the same server works.
 */
interface RemoteClient : Closeable {
    fun list(path: String): List<RemoteEntry>
    fun stat(path: String): RemoteEntry?
    fun mkdir(path: String)
    fun rename(from: String, to: String)
    /** Deletes one file or one empty folder. */
    fun delete(path: String)
    fun openRead(path: String): InputStream
    fun openWrite(path: String): OutputStream
    /** Best effort: protocols that cannot set a modified time ignore this. */
    fun setModified(path: String, millis: Long) {}
    override fun close() {}
}

/** The device's own files seen through [RemoteClient], so one copy engine serves local and network places. */
class LocalFs(private val root: File? = null) : RemoteClient {
    private fun file(path: String) = if (root == null) File(path) else File(root, path.trimStart('/'))

    private fun entry(f: File) = RemoteEntry(f.name, f.isDirectory, if (f.isFile) f.length() else 0L, f.lastModified())

    override fun list(path: String): List<RemoteEntry> {
        val dir = file(path)
        if (!dir.isDirectory) throw IOException("Not a folder: $path")
        return dir.listFiles()?.map { entry(it) } ?: throw IOException("Cannot read: $path")
    }

    override fun stat(path: String): RemoteEntry? = file(path).takeIf { it.exists() }?.let { entry(it) }
    override fun mkdir(path: String) { if (!file(path).mkdir()) throw IOException("Cannot create: $path") }
    override fun rename(from: String, to: String) {
        val dst = file(to)
        if (dst.exists()) dst.delete()
        if (!file(from).renameTo(dst)) throw IOException("Cannot rename: $from")
    }
    override fun delete(path: String) { if (!file(path).delete()) throw IOException("Cannot delete: $path") }
    override fun openRead(path: String): InputStream = file(path).inputStream()
    override fun openWrite(path: String): OutputStream = file(path).outputStream()
    override fun setModified(path: String, millis: Long) { file(path).setLastModified(millis) }
}

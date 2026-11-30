package com.droidexplorer.storage.local

import com.droidexplorer.storage.api.RecycleBin
import com.droidexplorer.storage.api.StorageException
import com.droidexplorer.storage.api.StorageItem
import com.droidexplorer.storage.api.TrashedItem
import java.io.File

/**
 * A recycle bin for local storage. Each volume keeps its own hidden folder `.droid-trash` at its root, so moving
 * an item into it is a fast rename on the same volume (no copying). An entry is a folder `<id>` holding `data/<name>`
 * (the item) and `info.txt` (original path, deletion time).
 */
class LocalRecycleBin(private val volumeRoots: List<String>, private val now: () -> Long = System::currentTimeMillis) : RecycleBin {
    private val roots = volumeRoots.map { File(it).absoluteFile }
    private var counter = 0

    private fun rootOf(path: String): File? =
        roots.filter { path == it.path || path.startsWith(it.path.trimEnd('/') + "/") }.maxByOrNull { it.path.length }

    private fun binOf(root: File) = File(root, BIN_NAME)

    override fun supports(path: String): Boolean {
        val root = rootOf(path) ?: return false
        val f = File(path)
        return f.exists() && f.path != root.path && !f.path.startsWith(binOf(root).path)
    }

    @Synchronized override fun moveToBin(path: String): String {
        val root = rootOf(path) ?: throw StorageException("No bin for: $path")
        val source = File(path)
        if (!supports(path)) throw StorageException("Cannot move to the recycle bin: $path")
        val bin = binOf(root)
        val id = "${now()}-${counter++}"
        val entry = File(bin, id)
        val data = File(entry, "data")
        if (!data.mkdirs()) throw StorageException("Cannot create the recycle bin")
        File(bin, ".nomedia").let { if (!it.exists()) runCatching { it.createNewFile() } }
        File(entry, "info.txt").writeText("${source.absolutePath}\n${now()}\n")
        if (!source.renameTo(File(data, source.name))) {
            entry.deleteRecursively()
            throw StorageException("Cannot move to the recycle bin: $path")
        }
        return entry.path
    }

    override fun list(): List<TrashedItem> = roots.flatMap { root ->
        binOf(root).listFiles { f -> f.isDirectory }.orEmpty().mapNotNull { entry -> read(entry) }
    }

    private fun read(entry: File): TrashedItem? {
        val file = File(entry, "data").listFiles()?.singleOrNull() ?: return null
        val lines = runCatching { File(entry, "info.txt").readLines() }.getOrNull() ?: return null
        val original = lines.getOrNull(0) ?: return null
        val deleted = lines.getOrNull(1)?.toLongOrNull() ?: entry.lastModified()
        val item = StorageItem(file.path, file.name, file.isDirectory, if (file.isDirectory) 0 else file.length(), deleted, false)
        return TrashedItem(entry.path, item, original, deleted)
    }

    private fun entryFor(id: String): File {
        val entry = File(id)
        if (entry.parentFile?.name != BIN_NAME || !entry.isDirectory || roots.none { binOf(it).path == entry.parent }) {
            throw StorageException("Not in the recycle bin: $id")
        }
        return entry
    }

    @Synchronized override fun restore(id: String): StorageItem {
        val entry = entryFor(id)
        val trashed = read(entry) ?: throw StorageException("Damaged recycle bin entry")
        val original = File(trashed.originalPath)
        original.parentFile?.mkdirs()
        var target = original
        var n = 2
        while (target.exists()) {
            val base = original.nameWithoutExtension
            val ext = original.extension.let { if (it.isEmpty()) "" else ".$it" }
            target = File(original.parentFile, "$base ($n)$ext"); n++
        }
        if (!File(trashed.item.path).renameTo(target)) throw StorageException("Cannot restore: ${original.path}")
        entry.deleteRecursively()
        return StorageItem(target.path, target.name, target.isDirectory, if (target.isDirectory) 0 else target.length(), target.lastModified(), target.name.startsWith("."))
    }

    @Synchronized override fun deletePermanently(id: String) {
        val entry = entryFor(id)
        if (!entry.deleteRecursively()) throw StorageException("Cannot delete: $id")
    }

    @Synchronized override fun empty() {
        roots.forEach { root ->
            binOf(root).listFiles { f -> f.isDirectory }.orEmpty().forEach { it.deleteRecursively() }
        }
    }

    companion object { const val BIN_NAME = ".droid-trash" }
}

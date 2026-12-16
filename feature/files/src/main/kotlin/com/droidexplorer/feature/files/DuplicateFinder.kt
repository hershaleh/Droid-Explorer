package com.droidexplorer.feature.files

import com.droidexplorer.storage.local.LocalRecycleBin
import java.io.File
import java.nio.file.Files

data class DupFile(val path: String, val size: Long, val modified: Long)

/** Files with identical content. [wasted] is what deleting all but one copy would free. */
data class DupGroup(val size: Long, val files: List<DupFile>) {
    val wasted: Long get() = size * (files.size - 1)
}

enum class DupPhase { LISTING, COMPARING_START, COMPARING_FULL }

/**
 * Finds files with the same content in three steps, so only files that could really be equal are read in full:
 * same size, then the same first 64 KB, then the same SHA-256 of the whole file. Folders of the recycle bin, shortcuts
 * and (unless asked) hidden items are skipped. Nothing is ever deleted here.
 */
object DuplicateFinder {
    private const val HEAD = 64 * 1024L

    fun scan(
        roots: List<File>,
        minSize: Long = 1,
        includeHidden: Boolean = false,
        isActive: () -> Boolean = { true },
        onProgress: (DupPhase, Int, Int) -> Unit = { _, _, _ -> },
    ): List<DupGroup>? {
        val seen = HashSet<String>()
        val bySize = HashMap<Long, MutableList<File>>()
        var listed = 0
        fun walk(f: File) {
            if (!isActive()) return
            if (Files.isSymbolicLink(f.toPath())) return
            val name = f.name
            if (name == LocalRecycleBin.BIN_NAME) return
            if (f.isDirectory) {
                if (!includeHidden && name.startsWith(".") && f !in roots) return
                f.listFiles()?.forEach { walk(it) }
            } else if (f.isFile) {
                if (!includeHidden && name.startsWith(".")) return
                val size = f.length()
                if (size < minSize) return
                if (!seen.add(f.canonicalPath)) return
                bySize.getOrPut(size) { ArrayList() } += f
                if (++listed % 200 == 0) onProgress(DupPhase.LISTING, listed, 0)
            }
        }
        roots.forEach { walk(it) }
        if (!isActive()) return null
        onProgress(DupPhase.LISTING, listed, 0)

        val sameSize = bySize.filterValues { it.size > 1 }
        val startCandidates = sameSize.values.sumOf { it.size }
        var doneStart = 0
        val sameStart = ArrayList<Pair<Long, List<File>>>()
        for ((size, files) in sameSize) {
            val byHead = HashMap<String, MutableList<File>>()
            for (f in files) {
                if (!isActive()) return null
                val h = FileHash.sha256(f, isActive, limit = HEAD) ?: continue
                byHead.getOrPut(h) { ArrayList() } += f
                onProgress(DupPhase.COMPARING_START, ++doneStart, startCandidates)
            }
            byHead.values.filter { it.size > 1 }.forEach { sameStart += size to it }
        }

        val fullCandidates = sameStart.sumOf { it.second.size }
        var doneFull = 0
        val groups = ArrayList<DupGroup>()
        for ((size, files) in sameStart) {
            val byHash = HashMap<String, MutableList<File>>()
            for (f in files) {
                if (!isActive()) return null
                // A file that fits in the first block was already compared in full.
                val h = if (size <= HEAD) FileHash.sha256(f, isActive, limit = HEAD) else FileHash.sha256(f, isActive)
                h ?: continue
                byHash.getOrPut(h) { ArrayList() } += f
                onProgress(DupPhase.COMPARING_FULL, ++doneFull, fullCandidates)
            }
            byHash.values.filter { it.size > 1 }.forEach { same ->
                groups += DupGroup(size, same.map { DupFile(it.path, size, it.lastModified()) }.sortedBy { it.path })
            }
        }
        return groups.sortedWith(compareByDescending<DupGroup> { it.wasted }.thenBy { it.files.first().path })
    }

    /** In every group, picks all files except the newest (or the oldest) one. */
    fun allButOne(groups: List<DupGroup>, keepNewest: Boolean): Set<String> = groups.flatMap { g ->
        val keep = if (keepNewest) g.files.maxWith(compareBy<DupFile> { it.modified }.thenByDescending { it.path })
        else g.files.minWith(compareBy<DupFile> { it.modified }.thenBy { it.path })
        g.files.filter { it !== keep }.map { it.path }
    }.toSet()

    /** True when [path] is [folder] or inside it. */
    fun isUnder(path: String, folder: String) = path == folder || path.startsWith(folder.trimEnd('/') + "/")

    /** In every group that has a copy inside [folder], picks the copies outside it; groups with no copy there are left alone, so one copy is always kept. */
    fun allOutside(groups: List<DupGroup>, folder: String): Set<String> = groups.flatMap { g ->
        if (g.files.any { isUnder(it.path, folder) }) g.files.filter { !isUnder(it.path, folder) }.map { it.path } else emptyList()
    }.toSet()
}

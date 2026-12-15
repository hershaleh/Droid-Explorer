package com.droidexplorer.feature.files

import com.droidexplorer.storage.local.LocalRecycleBin
import java.io.File
import java.nio.file.Files

enum class CleanKind { EMPTY_FOLDER, EMPTY_FILE, TEMP }

data class CleanItem(val path: String, val kind: CleanKind, val isDirectory: Boolean, val bytes: Long)

data class CleanScan(val items: List<CleanItem>, val unreadable: Int)

/** Finds things that are safe to clear: empty folders, empty files and leftovers such as temporary and thumbnail-cache files. */
object Cleanup {
    private val tempExt = setOf("tmp", "temp", "bak", "old", "swp", "crdownload", "part", "dmp")
    private val tempNames = setOf("thumbs.db", "desktop.ini", ".ds_store", ".nomedia~")
    private val tempFolders = setOf(".thumbnails", ".thumbcache")

    fun isTempFile(name: String): Boolean {
        val n = name.lowercase()
        return n in tempNames || n.endsWith("~") || n.substringAfterLast('.', "") in tempExt
    }

    /** True when [path] is one of the [ignore]d paths or lies inside one. */
    fun ignored(path: String, ignore: Set<String>): Boolean =
        ignore.any { path == it || path.startsWith(it.trimEnd('/') + "/") }

    /** Null when cancelled. Shortcuts are never followed and the Recycle Bin folder is left alone; [ignore]d paths are skipped. */
    fun scan(root: File, ignore: Set<String> = emptySet(), isActive: () -> Boolean = { true }): CleanScan? {
        val out = ArrayList<CleanItem>()
        var unreadable = 0
        var stopped = false

        fun folderSize(d: File): Long = d.walkTopDown().filter { it.isFile }.sumOf { it.length() }

        /** True when [dir] holds nothing but (nested) empty folders; those are reported once, at the top. */
        fun walk(dir: File, isRoot: Boolean): Boolean {
            if (!isActive()) { stopped = true; return false }
            val list = dir.listFiles()
            if (list == null) { unreadable++; return false }
            var onlyEmpty = true
            val emptyChildren = ArrayList<File>()
            for (f in list) {
                if (stopped) return false
                if (Files.isSymbolicLink(f.toPath())) { onlyEmpty = false; continue }
                if (ignore.isNotEmpty() && ignored(f.path, ignore)) { onlyEmpty = false; continue }
                if (f.isDirectory) {
                    when {
                        f.name == LocalRecycleBin.BIN_NAME -> onlyEmpty = false
                        f.name.lowercase() in tempFolders -> {
                            out += CleanItem(f.path, CleanKind.TEMP, true, folderSize(f)); onlyEmpty = false
                        }
                        walk(f, false) -> emptyChildren += f
                        else -> onlyEmpty = false
                    }
                } else {
                    onlyEmpty = false
                    when {
                        f.length() == 0L -> out += CleanItem(f.path, CleanKind.EMPTY_FILE, false, 0)
                        isTempFile(f.name) -> out += CleanItem(f.path, CleanKind.TEMP, false, f.length())
                    }
                }
            }
            if (onlyEmpty && !isRoot) return true
            // Not itself removable: report the empty folders directly below it.
            emptyChildren.forEach { out += CleanItem(it.path, CleanKind.EMPTY_FOLDER, true, 0) }
            return false
        }
        walk(root, true)
        return if (stopped) null else CleanScan(out.sortedWith(compareBy({ it.kind }, { it.path.lowercase() })), unreadable)
    }
}

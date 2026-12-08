package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files

enum class DiffKind { ONLY_LEFT, ONLY_RIGHT, DIFFERENT, SAME }

/** One relative path found in either side, and how the two sides relate. */
data class DiffEntry(val relPath: String, val kind: DiffKind, val isDirectory: Boolean, val leftSize: Long, val rightSize: Long)

data class FolderDiff(val entries: List<DiffEntry>, val unreadable: Int) {
    fun count(k: DiffKind) = entries.count { it.kind == k && !it.isDirectory }
}

/** Result of comparing two single files. [firstDifference] is the byte offset of the first mismatch, or -1 when identical. */
data class FileDiff(val leftSize: Long, val rightSize: Long, val identical: Boolean, val firstDifference: Long)

object Compare {
    /** Byte-by-byte; stops at the first mismatch. */
    fun files(a: File, b: File): FileDiff {
        val la = a.length(); val lb = b.length()
        a.inputStream().buffered(65536).use { x ->
            b.inputStream().buffered(65536).use { y ->
                var pos = 0L
                while (true) {
                    val p = x.read(); val q = y.read()
                    if (p != q) return FileDiff(la, lb, false, pos)
                    if (p < 0) return FileDiff(la, lb, true, -1)
                    pos++
                }
            }
        }
    }

    /**
     * Compares two folders by relative path. Files of equal size are compared byte by byte, so "same" really is the
     * same. Shortcuts are not followed. Returns null when cancelled.
     */
    fun folders(a: File, b: File, isActive: () -> Boolean = { true }): FolderDiff? {
        val out = ArrayList<DiffEntry>()
        var unreadable = 0
        fun list(d: File): Map<String, File>? =
            d.listFiles()?.filter { !Files.isSymbolicLink(it.toPath()) }?.associateBy { it.name }

        fun addAll(dir: File, rel: String, left: Boolean) {
            val m = list(dir)
            if (m == null) { unreadable++; return }
            for ((name, f) in m.toSortedMap(String.CASE_INSENSITIVE_ORDER)) {
                if (!isActive()) return
                val r = if (rel.isEmpty()) name else "$rel/$name"
                val kind = if (left) DiffKind.ONLY_LEFT else DiffKind.ONLY_RIGHT
                val size = if (f.isDirectory) 0L else f.length()
                out += DiffEntry(r, kind, f.isDirectory, if (left) size else 0, if (left) 0 else size)
                if (f.isDirectory) addAll(f, r, left)
            }
        }

        fun walk(x: File, y: File, rel: String) {
            val mx = list(x); val my = list(y)
            if (mx == null || my == null) { unreadable++; return }
            val names = (mx.keys + my.keys).toSortedSet(String.CASE_INSENSITIVE_ORDER)
            for (n in names) {
                if (!isActive()) return
                val r = if (rel.isEmpty()) n else "$rel/$n"
                val l = mx[n]; val rt = my[n]
                when {
                    l != null && rt == null -> {
                        out += DiffEntry(r, DiffKind.ONLY_LEFT, l.isDirectory, if (l.isDirectory) 0 else l.length(), 0)
                        if (l.isDirectory) addAll(l, r, true)
                    }
                    l == null && rt != null -> {
                        out += DiffEntry(r, DiffKind.ONLY_RIGHT, rt.isDirectory, 0, if (rt.isDirectory) 0 else rt.length())
                        if (rt.isDirectory) addAll(rt, r, false)
                    }
                    l != null && rt != null -> {
                        when {
                            l.isDirectory && rt.isDirectory -> {
                                out += DiffEntry(r, DiffKind.SAME, true, 0, 0)
                                walk(l, rt, r)
                            }
                            l.isDirectory != rt.isDirectory ->
                                out += DiffEntry(r, DiffKind.DIFFERENT, l.isDirectory, l.length(), rt.length())
                            else -> {
                                val same = l.length() == rt.length() && files(l, rt).identical
                                out += DiffEntry(r, if (same) DiffKind.SAME else DiffKind.DIFFERENT, false, l.length(), rt.length())
                            }
                        }
                    }
                }
            }
        }
        walk(a, b, "")
        return if (isActive()) FolderDiff(out, unreadable) else null
    }
}

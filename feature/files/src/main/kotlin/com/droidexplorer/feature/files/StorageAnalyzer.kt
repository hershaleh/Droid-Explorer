package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import java.util.PriorityQueue

enum class AnalysisKind { IMAGES, VIDEO, AUDIO, DOCUMENTS, ARCHIVES, APPS, OTHER }

class KindTotal(var bytes: Long = 0, var files: Int = 0)

/** One direct child of the scanned folder with everything inside it counted. */
data class ChildSize(val path: String, val name: String, val isDirectory: Boolean, val bytes: Long)

data class LargeFile(val path: String, val bytes: Long)

class Analysis(
    val root: String,
    val totalBytes: Long,
    val fileCount: Int,
    val folderCount: Int,
    val byKind: Map<AnalysisKind, KindTotal>,
    val children: List<ChildSize>,
    val largest: List<LargeFile>,
    /** Folders that could not be read: the totals leave them out and must be shown as partial. */
    val unreadable: Int,
)

/** Measures a folder: total, by type, by direct child, and the biggest files. Shortcuts are not followed. */
object StorageAnalyzer {
    private val images = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "tif", "tiff", "svg", "raw", "dng")
    private val video = setOf("mp4", "mkv", "avi", "mov", "webm", "3gp", "m4v", "wmv", "flv", "ts")
    private val audio = setOf("mp3", "m4a", "wav", "flac", "ogg", "aac", "opus", "wma", "amr")
    private val documents = setOf("pdf", "doc", "docx", "odt", "xls", "xlsx", "ods", "ppt", "pptx", "odp", "txt", "md", "rtf", "csv", "epub")
    private val archives = setOf("zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "tbz2", "txz", "iso")

    fun kindOf(name: String): AnalysisKind {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when {
            ext in images -> AnalysisKind.IMAGES
            ext in video -> AnalysisKind.VIDEO
            ext in audio -> AnalysisKind.AUDIO
            ext in documents -> AnalysisKind.DOCUMENTS
            ext in archives -> AnalysisKind.ARCHIVES
            ext == "apk" || ext == "xapk" || ext == "apks" -> AnalysisKind.APPS
            else -> AnalysisKind.OTHER
        }
    }

    private const val MAX_DEPTH = 120
    private const val TOP_FILES = 20
    private const val MAX_CHILDREN = 200

    /** Null when cancelled ([isActive] false). [onProgress] gets the files and bytes counted so far. */
    fun scan(root: File, isActive: () -> Boolean = { true }, onProgress: (Int, Long) -> Unit = { _, _ -> }): Analysis? {
        val byKind = AnalysisKind.values().associateWith { KindTotal() }
        val heap = PriorityQueue<LargeFile>(compareBy { it.bytes })
        var files = 0
        var folders = 0
        var unreadable = 0
        var total = 0L
        var cancelled = false

        /** Returns the bytes inside [dir] (not following shortcuts). */
        fun walk(dir: File, depth: Int): Long {
            if (!isActive()) { cancelled = true; return 0 }
            val list = if (depth > MAX_DEPTH) null else dir.listFiles()
            if (list == null) { unreadable++; return 0 }
            var sum = 0L
            for (f in list) {
                if (cancelled) return sum
                if (Files.isSymbolicLink(f.toPath())) continue
                if (f.isDirectory) {
                    folders++
                    sum += walk(f, depth + 1)
                } else {
                    val size = f.length()
                    sum += size
                    files++
                    val k = byKind.getValue(kindOf(f.name)); k.bytes += size; k.files++
                    if (heap.size < TOP_FILES) heap += LargeFile(f.path, size) else if (size > heap.peek().bytes) { heap.poll(); heap += LargeFile(f.path, size) }
                    total += size
                    if (files % 500 == 0) onProgress(files, total)
                }
            }
            return sum
        }

        val children = ArrayList<ChildSize>()
        val top = root.listFiles()
        if (top == null) return Analysis(root.path, 0, 0, 0, byKind, emptyList(), emptyList(), 1)
        for (f in top) {
            if (cancelled || !isActive()) return null
            if (Files.isSymbolicLink(f.toPath())) continue
            if (f.isDirectory) {
                folders++
                children += ChildSize(f.path, f.name, true, walk(f, 1))
            } else {
                val size = f.length()
                files++
                val k = byKind.getValue(kindOf(f.name)); k.bytes += size; k.files++
                if (heap.size < TOP_FILES) heap += LargeFile(f.path, size) else if (size > heap.peek().bytes) { heap.poll(); heap += LargeFile(f.path, size) }
                total += size
                children += ChildSize(f.path, f.name, false, size)
            }
        }
        if (cancelled) return null
        onProgress(files, total)
        return Analysis(
            root = root.path,
            totalBytes = children.sumOf { it.bytes },
            fileCount = files,
            folderCount = folders,
            byKind = byKind,
            children = children.sortedByDescending { it.bytes }.take(MAX_CHILDREN),
            largest = heap.sortedByDescending { it.bytes },
            unreadable = unreadable,
        )
    }
}

/** Squarified treemap: rectangles for [values] (largest first) that fill a w by h box, each with an area in proportion to its value. */
object Treemap {
    class Cell(val index: Int, val x: Float, val y: Float, val w: Float, val h: Float)

    fun layout(values: List<Long>, width: Float, height: Float): List<Cell> {
        val items = values.withIndex().filter { it.value > 0 }.sortedByDescending { it.value }
        val total = items.sumOf { it.value }.toDouble()
        if (items.isEmpty() || total <= 0 || width <= 0 || height <= 0) return emptyList()
        val areas = items.map { it.value / total * width * height }
        val out = ArrayList<Cell>()
        var x = 0f; var y = 0f; var w = width; var h = height
        var start = 0
        while (start < items.size) {
            val side = minOf(w, h)
            var end = start + 1
            var best = worst(areas, start, end, side)
            while (end < items.size) {
                val next = worst(areas, start, end + 1, side)
                if (next > best) break
                best = next; end++
            }
            val rowArea = areas.subList(start, end).sum().toFloat()
            if (w >= h) {
                // a column on the left, as tall as the box
                val colW = if (h > 0) rowArea / h else 0f
                var cy = y
                for (i in start until end) { val ch = if (colW > 0) areas[i].toFloat() / colW else 0f; out += Cell(items[i].index, x, cy, colW, ch); cy += ch }
                x += colW; w -= colW
            } else {
                val rowH = if (w > 0) rowArea / w else 0f
                var cx = x
                for (i in start until end) { val cw = if (rowH > 0) areas[i].toFloat() / rowH else 0f; out += Cell(items[i].index, cx, y, cw, rowH); cx += cw }
                y += rowH; h -= rowH
            }
            start = end
        }
        return out
    }

    private fun worst(areas: List<Double>, from: Int, to: Int, side: Float): Double {
        var sum = 0.0; var max = Double.MIN_VALUE; var min = Double.MAX_VALUE
        for (i in from until to) { sum += areas[i]; max = maxOf(max, areas[i]); min = minOf(min, areas[i]) }
        val s2 = side.toDouble() * side
        return maxOf(s2 * max / (sum * sum), sum * sum / (s2 * min))
    }
}

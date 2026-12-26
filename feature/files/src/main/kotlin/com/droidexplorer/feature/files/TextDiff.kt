package com.droidexplorer.feature.files

import java.io.File

enum class LineKind { SAME, ADDED, REMOVED, GAP }

/** One row of a line-by-line comparison. [left] / [right] are 1-based line numbers (0 when the line is not on that side). */
data class TextDiffLine(val kind: LineKind, val text: String, val left: Int = 0, val right: Int = 0)

/** Line-level comparison of two text files (longest common subsequence), with the common start and end trimmed first. */
object TextDiff {
    const val MAX_LINES = 3000
    private const val MAX_BYTES = 1L * 1024 * 1024

    /** Null when either file is not a readable text file, or too big to compare line by line. */
    fun ofFiles(a: File, b: File): List<TextDiffLine>? {
        if (!a.isFile || !b.isFile || a.length() > MAX_BYTES || b.length() > MAX_BYTES) return null
        if (isBinary(a) || isBinary(b)) return null
        return compute(a.readLines(), b.readLines())
    }

    private fun isBinary(f: File): Boolean =
        f.inputStream().use { i -> val buf = ByteArray(4096); val n = i.read(buf); (0 until maxOf(n, 0)).any { buf[it] == 0.toByte() } }

    fun compute(a: List<String>, b: List<String>): List<TextDiffLine>? {
        var start = 0
        while (start < a.size && start < b.size && a[start] == b[start]) start++
        var endA = a.size; var endB = b.size
        while (endA > start && endB > start && a[endA - 1] == b[endB - 1]) { endA--; endB-- }
        val ma = endA - start; val mb = endB - start
        if (ma > MAX_LINES || mb > MAX_LINES) return null
        val out = ArrayList<TextDiffLine>()
        for (i in 0 until start) out += TextDiffLine(LineKind.SAME, a[i], i + 1, i + 1)
        // lcs[i][j] = length of the common subsequence of a[start+i..] and b[start+j..]
        val lcs = Array(ma + 1) { IntArray(mb + 1) }
        for (i in ma - 1 downTo 0) for (j in mb - 1 downTo 0)
            lcs[i][j] = if (a[start + i] == b[start + j]) lcs[i + 1][j + 1] + 1 else maxOf(lcs[i + 1][j], lcs[i][j + 1])
        var i = 0; var j = 0
        while (i < ma || j < mb) {
            when {
                i < ma && j < mb && a[start + i] == b[start + j] -> { out += TextDiffLine(LineKind.SAME, a[start + i], start + i + 1, start + j + 1); i++; j++ }
                j < mb && (i == ma || lcs[i][j + 1] >= lcs[i + 1][j]) -> { out += TextDiffLine(LineKind.ADDED, b[start + j], 0, start + j + 1); j++ }
                else -> { out += TextDiffLine(LineKind.REMOVED, a[start + i], start + i + 1, 0); i++ }
            }
        }
        for (k in 0 until a.size - endA) out += TextDiffLine(LineKind.SAME, a[endA + k], endA + k + 1, endB + k + 1)
        return out
    }

    /** Only the changed rows with [context] unchanged rows around them; skipped stretches become one GAP row. */
    fun hunks(lines: List<TextDiffLine>, context: Int = 2): List<TextDiffLine> {
        val keep = BooleanArray(lines.size)
        lines.forEachIndexed { i, l -> if (l.kind != LineKind.SAME) for (k in maxOf(0, i - context)..minOf(lines.lastIndex, i + context)) keep[k] = true }
        val out = ArrayList<TextDiffLine>()
        var skipped = 0
        lines.forEachIndexed { i, l ->
            if (keep[i]) { if (skipped > 0) { out += TextDiffLine(LineKind.GAP, "$skipped"); skipped = 0 }; out += l } else skipped++
        }
        if (skipped > 0) out += TextDiffLine(LineKind.GAP, "$skipped")
        return out
    }
}

package com.droidexplorer.feature.files

import com.droidexplorer.storage.local.LocalRecycleBin
import java.io.File
import java.nio.file.Files

/**
 * Finding pictures that look alike (the same photo saved twice, resized or recompressed). Each picture gets a 64-bit
 * "difference hash": it is shrunk to 9x8 grey squares and every square is compared with its right neighbour. Pictures
 * whose hashes differ in only a few bits look alike. This is a hint to look at, never proof, so nothing is picked automatically.
 */
object SimilarImages {
    const val W = 9
    const val H = 8
    val EXTENSIONS = setOf("jpg", "jpeg", "png", "webp", "bmp", "gif")

    /** The hash of a [W] x [H] grid of brightness values (row by row). */
    fun dHash(luma: IntArray): Long {
        require(luma.size == W * H)
        var hash = 0L
        for (y in 0 until H) for (x in 0 until W - 1) {
            hash = hash shl 1
            if (luma[y * W + x] > luma[y * W + x + 1]) hash = hash or 1L
        }
        return hash
    }

    fun distance(a: Long, b: Long): Int = java.lang.Long.bitCount(a xor b)

    /** Groups of hashes within [maxDistance] bits of each other (directly or through a chain); each group has at least two indexes. */
    fun group(hashes: List<Long>, maxDistance: Int): List<List<Int>> {
        val parent = IntArray(hashes.size) { it }
        fun find(i: Int): Int { var r = i; while (parent[r] != r) r = parent[r]; var c = i; while (parent[c] != r) { val n = parent[c]; parent[c] = r; c = n }; return r }
        for (i in hashes.indices) for (j in i + 1 until hashes.size) if (distance(hashes[i], hashes[j]) <= maxDistance) parent[find(i)] = find(j)
        return hashes.indices.groupBy { find(it) }.values.filter { it.size > 1 }
    }

    /** Brightness grid of a picture, from [pixels] (ARGB ints) of a [w] x [h] image, by averaging each of the grid's cells. */
    fun lumaGrid(pixels: IntArray, w: Int, h: Int): IntArray {
        val out = IntArray(W * H)
        for (gy in 0 until H) for (gx in 0 until W) {
            val x0 = gx * w / W; val x1 = maxOf(x0 + 1, (gx + 1) * w / W).coerceAtMost(w)
            val y0 = gy * h / H; val y1 = maxOf(y0 + 1, (gy + 1) * h / H).coerceAtMost(h)
            var sum = 0L; var n = 0
            for (y in y0 until y1) for (x in x0 until x1) {
                val p = pixels[y * w + x]
                sum += (((p shr 16) and 0xFF) * 299 + ((p shr 8) and 0xFF) * 587 + (p and 0xFF) * 114) / 1000; n++
            }
            out[gy * W + gx] = if (n == 0) 0 else (sum / n).toInt()
        }
        return out
    }

    /** The hash of a picture file through the system decoder (small decode); null when it cannot be read. */
    fun hashOf(file: File): Long? {
        val img = ImageLoading.load(file.path, 64) ?: return null
        val bmp = img.bitmap
        val w = bmp.width; val h = bmp.height
        if (w < 2 || h < 2) return null
        val px = IntArray(w * h); bmp.getPixels(px, 0, w, 0, 0, w, h)
        return dHash(lumaGrid(px, w, h))
    }

    /** Pictures in [roots] that look alike, as groups ordered by how much space the extra copies use. [hasher] is replaceable for tests. */
    fun scan(
        roots: List<File>,
        maxDistance: Int = 6,
        includeHidden: Boolean = false,
        isActive: () -> Boolean = { true },
        onProgress: (DupPhase, Int, Int) -> Unit = { _, _, _ -> },
        hasher: (File) -> Long? = ::hashOf,
        limit: Int = 8000,
    ): List<DupGroup>? {
        val files = ArrayList<File>(); val seen = HashSet<String>()
        fun walk(f: File) {
            if (!isActive() || files.size >= limit) return
            if (Files.isSymbolicLink(f.toPath()) || f.name == LocalRecycleBin.BIN_NAME) return
            if (f.isDirectory) {
                if (!includeHidden && f.name.startsWith(".") && f !in roots) return
                f.listFiles()?.forEach { walk(it) }
            } else if (f.isFile && f.extension.lowercase() in EXTENSIONS && (includeHidden || !f.name.startsWith(".")) && seen.add(f.canonicalPath)) {
                files += f
                if (files.size % 200 == 0) onProgress(DupPhase.LISTING, files.size, 0)
            }
        }
        roots.forEach { walk(it) }
        if (!isActive()) return null
        onProgress(DupPhase.LISTING, files.size, 0)
        val hashed = ArrayList<Pair<File, Long>>()
        for ((i, f) in files.withIndex()) {
            if (!isActive()) return null
            hasher(f)?.let { hashed += f to it }
            onProgress(DupPhase.COMPARING_START, i + 1, files.size)
        }
        val groups = group(hashed.map { it.second }, maxDistance).map { idx ->
            val fs = idx.map { hashed[it].first }
            DupGroup(fs.maxOf { it.length() }, fs.map { DupFile(it.path, it.length(), it.lastModified()) }.sortedBy { it.path })
        }
        return groups.sortedWith(compareByDescending<DupGroup> { it.wasted }.thenBy { it.files.first().path })
    }

    /** In every group, picks all files except the biggest one (usually the best quality). */
    fun allButLargest(groups: List<DupGroup>): Set<String> = groups.flatMap { g ->
        val keep = g.files.maxWith(compareBy<DupFile> { it.size }.thenByDescending { it.path })
        g.files.filter { it !== keep }.map { it.path }
    }.toSet()
}

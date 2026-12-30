package com.droidexplorer.feature.files

import java.io.File
import java.io.IOException

/** Cuts a big file into numbered parts (name.ext.001, .002, …) and joins them back. The original is never changed. */
object FileSplit {
    class Result(val files: List<File>?, val error: String?)

    fun partCount(size: Long, partBytes: Long): Long = if (size <= 0 || partBytes <= 0) 0 else (size + partBytes - 1) / partBytes

    private fun partName(base: String, i: Int) = "$base.%03d".format(i)

    /** Writes the parts beside [file]. Fails without writing anything if one of the part names is already taken. */
    fun split(file: File, partBytes: Long, isActive: () -> Boolean = { true }): Result {
        val size = file.length()
        val count = partCount(size, partBytes)
        if (count < 2) return Result(null, "TOO_SMALL")
        if (count > 999) return Result(null, "TOO_MANY")
        val dir = file.parentFile ?: return Result(null, "IO")
        val targets = (1..count.toInt()).map { File(dir, partName(file.name, it)) }
        if (targets.any { it.exists() }) return Result(null, "EXISTS")
        val written = ArrayList<File>()
        try {
            file.inputStream().buffered(65536).use { input ->
                val buf = ByteArray(65536)
                for (t in targets) {
                    val tmp = File(dir, ".${t.name}.part")
                    var left = partBytes
                    tmp.outputStream().buffered(65536).use { out ->
                        while (left > 0) {
                            if (!isActive()) throw IOException("CANCELLED")
                            val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                            if (n < 0) break
                            out.write(buf, 0, n); left -= n
                        }
                    }
                    if (!tmp.renameTo(t)) throw IOException("rename")
                    written += t
                }
            }
            return Result(written, null)
        } catch (e: IOException) {
            written.forEach { it.delete() }
            File(dir, ".").listFiles { f -> f.name.startsWith(".${file.name}.") && f.name.endsWith(".part") }?.forEach { it.delete() }
            return Result(null, if (e.message == "CANCELLED") "CANCELLED" else "IO")
        }
    }

    /** The "name.ext" of a part called "name.ext.001", or null for any other file. */
    fun baseOf(part: File): String? {
        val m = Regex("^(.+)\\.(\\d{3})$").matchEntire(part.name) ?: return null
        return m.groupValues[1]
    }

    /** The consecutive parts .001, .002, … next to [anyPart], or empty if .001 is missing. */
    fun partsOf(anyPart: File): List<File> {
        val base = baseOf(anyPart) ?: return emptyList()
        val dir = anyPart.parentFile ?: return emptyList()
        val out = ArrayList<File>()
        var i = 1
        while (true) {
            val f = File(dir, partName(base, i))
            if (!f.isFile) break
            out += f; i++
        }
        return out
    }

    /** Joins the parts into "name.ext" (numbered if taken). Checks the joined size equals the sum of the parts. */
    fun join(anyPart: File, isActive: () -> Boolean = { true }): Result {
        val parts = partsOf(anyPart)
        if (parts.size < 2) return Result(null, "NO_PARTS")
        val base = baseOf(anyPart)!!
        val dir = anyPart.parentFile!!
        var target = File(dir, base)
        var n = 2
        val stem = base.substringBeforeLast('.', base); val ext = base.substringAfterLast('.', "")
        while (target.exists()) { target = File(dir, if (ext.isEmpty() || stem == base) "$base ($n)" else "$stem ($n).$ext"); n++ }
        val tmp = File(dir, ".${target.name}.part")
        try {
            tmp.outputStream().buffered(65536).use { out ->
                val buf = ByteArray(65536)
                for (p in parts) p.inputStream().buffered(65536).use { input ->
                    while (true) {
                        if (!isActive()) throw IOException("CANCELLED")
                        val r = input.read(buf); if (r < 0) break
                        out.write(buf, 0, r)
                    }
                }
            }
            if (tmp.length() != parts.sumOf { it.length() }) throw IOException("size")
            if (!tmp.renameTo(target)) throw IOException("rename")
            return Result(listOf(target), null)
        } catch (e: IOException) {
            return Result(null, if (e.message == "CANCELLED") "CANCELLED" else "IO")
        } finally {
            tmp.delete()
        }
    }

    /** True for any part ("a.7z.001", "a.zip.002") of a split archive whose parts are all next to it. */
    fun isSplitArchive(part: File): Boolean {
        val base = baseOf(part) ?: return false
        return com.droidexplorer.storage.archive.Archives.isArchive(base) && partsOf(part).size >= 2
    }

    /** Joins the parts of a split archive into [intoDir]/"name.ext" (replacing an old copy) so it can be opened; null when it fails or is cancelled. */
    fun assemble(anyPart: File, intoDir: File, isActive: () -> Boolean = { true }): File? {
        val parts = partsOf(anyPart)
        val base = baseOf(anyPart) ?: return null
        if (parts.size < 2) return null
        intoDir.mkdirs()
        val target = File(intoDir, base)
        target.delete()
        val tmp = File(intoDir, "$base.part")
        return try {
            tmp.outputStream().buffered(65536).use { out ->
                val buf = ByteArray(65536)
                for (p in parts) p.inputStream().buffered(65536).use { input ->
                    while (true) {
                        if (!isActive()) throw IOException("CANCELLED")
                        val r = input.read(buf); if (r < 0) break
                        out.write(buf, 0, r)
                    }
                }
            }
            if (tmp.length() != parts.sumOf { it.length() } || !tmp.renameTo(target)) { tmp.delete(); null } else target
        } catch (e: IOException) { tmp.delete(); null }
    }
}

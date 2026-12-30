package com.droidexplorer.feature.files

import java.io.File

/** Cuts a big file into numbered parts (name.001, name.002, …) and joins them back. Never overwrites. */
object FileSplitter {
    /** Returns the parts created, or throws IllegalArgumentException with a short reason. */
    fun split(file: File, partBytes: Long): List<File> {
        require(file.isFile) { "not a file: ${file.path}" }
        require(partBytes >= 1) { "part size must be at least 1 byte" }
        val count = ((file.length() + partBytes - 1) / partBytes).coerceAtLeast(1)
        require(count <= 999) { "that would make more than 999 parts" }
        val parts = (1..count.toInt()).map { File(file.parentFile, "%s.%03d".format(file.name, it)) }
        require(parts.none { it.exists() }) { "a part already exists: ${parts.first { it.exists() }.name}" }
        val buf = ByteArray(64 * 1024)
        file.inputStream().use { input ->
            parts.forEach { part ->
                part.outputStream().use { out ->
                    var left = partBytes
                    while (left > 0) {
                        val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                        if (n < 0) break
                        out.write(buf, 0, n); left -= n
                    }
                }
            }
        }
        return parts
    }

    /** [first] is name.001; the result is "name" next to it. */
    fun join(first: File): File {
        require(first.isFile && first.name.endsWith(".001")) { "give the first part (name.001)" }
        val base = first.name.removeSuffix(".001")
        val target = File(first.parentFile, base)
        require(!target.exists()) { "$base already exists" }
        val parts = generateSequence(1) { it + 1 }.map { File(first.parentFile, "%s.%03d".format(base, it)) }.takeWhile { it.isFile }.toList()
        target.outputStream().use { out -> parts.forEach { p -> p.inputStream().use { it.copyTo(out) } } }
        return target
    }
}

package com.droidexplorer.feature.files

import java.io.File
import java.security.MessageDigest
import java.util.zip.CRC32

/** Checksums of a file, all computed in one pass so a big file is read only once. */
object FileHash {
    data class Sums(val md5: String, val sha1: String, val sha256: String, val crc32: String) {
        fun all(): List<String> = listOf(md5, sha1, sha256, crc32)
    }

    private fun hex(bytes: ByteArray): String = bytes.joinToString("") { "%02x".format(it) }

    /** Null when cancelled ([isActive] false) or the file cannot be read. [onProgress] gets the bytes read so far. */
    fun compute(file: File, isActive: () -> Boolean = { true }, onProgress: (Long) -> Unit = {}): Sums? = try {
        val md5 = MessageDigest.getInstance("MD5")
        val sha1 = MessageDigest.getInstance("SHA-1")
        val sha256 = MessageDigest.getInstance("SHA-256")
        val crc = CRC32()
        val buf = ByteArray(256 * 1024)
        var total = 0L
        file.inputStream().use { input ->
            while (true) {
                if (!isActive()) return null
                val n = input.read(buf)
                if (n < 0) break
                md5.update(buf, 0, n); sha1.update(buf, 0, n); sha256.update(buf, 0, n); crc.update(buf, 0, n)
                total += n
                onProgress(total)
            }
        }
        Sums(hex(md5.digest()), hex(sha1.digest()), hex(sha256.digest()), "%08x".format(crc.value))
    } catch (_: java.io.IOException) {
        null
    }

    /** SHA-256 only (used for finding identical files). */
    fun sha256(file: File, isActive: () -> Boolean = { true }, limit: Long = Long.MAX_VALUE): String? = try {
        val md = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(256 * 1024)
        var left = limit
        file.inputStream().use { input ->
            while (left > 0) {
                if (!isActive()) return null
                val n = input.read(buf, 0, minOf(buf.size.toLong(), left).toInt())
                if (n < 0) break
                md.update(buf, 0, n)
                left -= n
            }
        }
        hex(md.digest())
    } catch (_: java.io.IOException) {
        null
    }

    /** Text pasted from a web page may have spaces, colons or capitals; compare only the digits. */
    fun normalize(text: String): String = text.filter { it.isLetterOrDigit() }.lowercase()

    /** True when [typed] equals one of the checksums (a checksum shorter than 8 characters never counts). */
    fun matches(typed: String, sums: Sums): Boolean {
        val t = normalize(typed)
        return t.length >= 8 && sums.all().any { it == t }
    }
}

package com.droidexplorer.storage.archive

import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.Calendar
import java.util.TimeZone

/** A minimal ISO 9660 reader (with Joliet long names when present): the entries of a disc image, depth first. */
internal class IsoImage(file: File) : Closeable {
    class Item(val path: String, val isDirectory: Boolean, val lba: Long, val size: Long, val time: Long)

    private val raf = RandomAccessFile(file, "r")
    val items: List<Item>

    init {
        try {
            var root: ByteArray? = null
            var joliet = false
            var sector = 16L
            while (sector < 40) {
                val d = readAt(sector * SECTOR, SECTOR)
                if (d == null || String(d, 1, 5, Charsets.ISO_8859_1) != "CD001") break
                val type = d[0].toInt()
                if (type == 255) break
                if (type == 1 && root == null) root = d.copyOfRange(156, 190)
                if (type == 2 && d[88].toInt() == '%'.code && d[89].toInt() == '/'.code && d[90].toInt().toChar() in "@CE") { root = d.copyOfRange(156, 190); joliet = true }
                sector++
            }
            val r = root ?: throw IOException("not an ISO image")
            val out = ArrayList<Item>()
            walk(r, "", joliet, out, HashSet(), 0)
            items = out
        } catch (e: Exception) { raf.close(); throw e }
    }

    private fun readAt(pos: Long, len: Int): ByteArray? {
        if (pos < 0 || pos + len > raf.length()) return null
        val b = ByteArray(len); raf.seek(pos); raf.readFully(b); return b
    }

    private fun le32(b: ByteArray, o: Int) = (b[o].toLong() and 255) or ((b[o + 1].toLong() and 255) shl 8) or ((b[o + 2].toLong() and 255) shl 16) or ((b[o + 3].toLong() and 255) shl 24)

    private fun walk(rec: ByteArray, prefix: String, joliet: Boolean, out: MutableList<Item>, seen: MutableSet<Long>, depth: Int) {
        val lba = le32(rec, 2); val size = le32(rec, 10)
        if (depth > 32 || !seen.add(lba) || size > Int.MAX_VALUE) return
        val dir = readAt(lba * SECTOR, size.toInt()) ?: throw IOException("directory outside image")
        var pos = 0
        while (pos < dir.size) {
            val len = dir[pos].toInt() and 255
            if (len == 0) { pos = (pos / SECTOR + 1) * SECTOR; continue }
            if (pos + len > dir.size || len < 34) break
            val r = dir.copyOfRange(pos, pos + len)
            pos += len
            val nameLen = r[32].toInt() and 255
            if (33 + nameLen > r.size) break
            if (nameLen == 1 && (r[33].toInt() == 0 || r[33].toInt() == 1)) continue
            var name = if (joliet) String(r, 33, nameLen, Charsets.UTF_16BE) else String(r, 33, nameLen, Charsets.ISO_8859_1)
            name = name.substringBefore(';').removeSuffix(".")
            if (name.isEmpty() || '/' in name) continue
            val isDir = (r[25].toInt() and 2) != 0
            val path = prefix + name
            out += Item(if (isDir) "$path/" else path, isDir, le32(r, 2), le32(r, 10), time(r))
            if (isDir) walk(r, "$path/", joliet, out, seen, depth + 1)
        }
    }

    private fun time(r: ByteArray): Long = runCatching {
        Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear(); set((r[18].toInt() and 255) + 1900, (r[19].toInt() and 255) - 1, r[20].toInt() and 255, r[21].toInt() and 255, r[22].toInt() and 255, r[23].toInt() and 255)
        }.timeInMillis
    }.getOrDefault(0L)

    fun open(item: Item): InputStream {
        val start = item.lba * SECTOR
        var left = item.size
        raf.seek(start)
        return object : InputStream() {
            override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 255 }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (left <= 0) return -1
                val n = raf.read(b, off, minOf(len.toLong(), left).toInt())
                if (n > 0) left -= n
                return n
            }
        }
    }

    override fun close() = raf.close()

    private companion object { const val SECTOR = 2048 }
}

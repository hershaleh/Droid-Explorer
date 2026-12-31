package com.droidexplorer.feature.files

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

/**
 * Tags of Ogg Vorbis and Opus files: the comment header is the second packet of the first logical stream.
 * Writing rebuilds the header pages (the comment and, for Vorbis, the setup packet) and copies every later page
 * unchanged except for its page number and checksum. Files with more than one logical stream are refused.
 */
internal object OggTags {
    internal class Page(val bytes: ByteArray) {
        val type get() = bytes[5].toInt() and 255
        val granule: Long get() { var v = 0L; for (i in 13 downTo 6) v = (v shl 8) or (bytes[i].toLong() and 255); return v }
        val serial get() = le32(bytes, 14)
        val lacing: ByteArray get() = bytes.copyOfRange(27, 27 + (bytes[26].toInt() and 255))
        val dataStart get() = 27 + (bytes[26].toInt() and 255)
    }

    internal class Header(val opus: Boolean, val packets: List<ByteArray>, val pagesUsed: Int, val serial: Int)

    private fun le32(b: ByteArray, o: Int) = (b[o].toInt() and 255) or (b[o + 1].toInt() and 255 shl 8) or (b[o + 2].toInt() and 255 shl 16) or (b[o + 3].toInt() and 255 shl 24)

    private val crcTable = IntArray(256).also { t ->
        for (i in 0..255) { var r = i shl 24; repeat(8) { r = if (r and 0x80000000.toInt() != 0) (r shl 1) xor 0x04C11DB7 else r shl 1 }; t[i] = r }
    }

    internal fun crc(b: ByteArray): Int { var c = 0; for (x in b) c = (c shl 8) xor crcTable[((c ushr 24) xor (x.toInt() and 255)) and 255]; return c }

    internal fun pages(file: File): List<Page>? {
        val d = file.readBytes()
        val out = ArrayList<Page>()
        var i = 0
        while (i < d.size) {
            if (i + 27 > d.size || d[i] != 'O'.code.toByte() || d[i + 1] != 'g'.code.toByte() || d[i + 2] != 'g'.code.toByte() || d[i + 3] != 'S'.code.toByte()) return null
            val n = d[i + 26].toInt() and 255
            if (i + 27 + n > d.size) return null
            var size = 0
            for (k in 0 until n) size += d[i + 27 + k].toInt() and 255
            if (i + 27 + n + size > d.size) return null
            out += Page(d.copyOfRange(i, i + 27 + n + size)); i += 27 + n + size
        }
        return out.takeIf { it.isNotEmpty() }
    }

    /** The identification, comment (and, for Vorbis, setup) packets and how many pages they use. */
    internal fun header(pages: List<Page>): Header? {
        val first = pages[0]
        if (first.type and 2 == 0) return null
        val firstData = first.bytes.copyOfRange(first.dataStart, first.bytes.size)
        val opus = firstData.size >= 8 && String(firstData, 0, 8, Charsets.ISO_8859_1) == "OpusHead"
        val vorbis = firstData.size >= 7 && firstData[0].toInt() == 1 && String(firstData, 1, 6, Charsets.ISO_8859_1) == "vorbis"
        if (!opus && !vorbis) return null
        val need = if (opus) 2 else 3
        val packets = ArrayList<ByteArray>()
        val cur = ByteArrayOutputStream()
        var used = 0
        for (p in pages) {
            if (p.serial != first.serial) return null
            used++
            var o = p.dataStart
            for (l in p.lacing) {
                val n = l.toInt() and 255
                cur.write(p.bytes, o, n); o += n
                if (n < 255) { packets += cur.toByteArray(); cur.reset() }
            }
            if (packets.size >= need) break
        }
        if (packets.size < need || cur.size() > 0) return null
        if (packets.size > need) return null // audio started inside the last header page
        return Header(opus, packets, used, first.serial)
    }

    private fun commentPrefix(opus: Boolean) = if (opus) "OpusTags".toByteArray(Charsets.ISO_8859_1) else byteArrayOf(3) + "vorbis".toByteArray(Charsets.ISO_8859_1)

    /** vendor and comment strings of the file, or null if it is not a readable Ogg Vorbis/Opus file. */
    fun comments(file: File): Pair<ByteArray, List<String>>? {
        val pages = pages(file) ?: return null
        val h = header(pages) ?: return null
        val c = h.packets[1]
        val pre = commentPrefix(h.opus)
        if (c.size < pre.size || !c.copyOfRange(0, pre.size).contentEquals(pre)) return null
        return AudioTags.parseComments(c.copyOfRange(pre.size, c.size))
    }

    private fun page(type: Int, granule: Long, serial: Int, seq: Int, lacing: ByteArray, data: ByteArray): ByteArray {
        val out = ByteArray(27 + lacing.size + data.size)
        "OggS".toByteArray(Charsets.ISO_8859_1).copyInto(out)
        out[5] = type.toByte()
        for (i in 0 until 8) out[6 + i] = (granule ushr (8 * i)).toByte()
        for (i in 0 until 4) { out[14 + i] = (serial ushr (8 * i)).toByte(); out[18 + i] = (seq ushr (8 * i)).toByte() }
        out[26] = lacing.size.toByte()
        lacing.copyInto(out, 27); data.copyInto(out, 27 + lacing.size)
        val c = crc(out)
        for (i in 0 until 4) out[22 + i] = (c ushr (8 * i)).toByte()
        return out
    }

    /** Pages that carry [packets] one after another, ending on a page boundary. Returns the pages. */
    internal fun paginate(packets: List<ByteArray>, serial: Int, firstSeq: Int): List<ByteArray> {
        val segs = ArrayList<Int>() // lacing values
        val ends = ArrayList<Boolean>() // whether the segment ends a packet
        val data = ByteArrayOutputStream()
        val bytesPerSeg = ArrayList<ByteArray>()
        for (p in packets) {
            var o = 0
            do {
                val n = minOf(255, p.size - o)
                bytesPerSeg += p.copyOfRange(o, o + n); segs += n; o += n
                ends += (n < 255)
            } while (n == 255 || o < p.size)
        }
        val out = ArrayList<ByteArray>()
        var i = 0; var seq = firstSeq; var continued = false
        while (i < segs.size) {
            val end = minOf(segs.size, i + 255)
            val lac = ByteArray(end - i) { segs[i + it].toByte() }
            data.reset(); for (k in i until end) data.write(bytesPerSeg[k])
            val completes = (i until end).any { ends[it] }
            out += page(if (continued) 1 else 0, if (completes) 0L else -1L, serial, seq++, lac, data.toByteArray())
            continued = !ends[end - 1]
            i = end
        }
        return out
    }

    fun write(file: File, tmp: File, vendorFallback: ByteArray, edit: (List<String>) -> List<String>): Boolean {
        val pages = pages(file) ?: return false
        val h = header(pages) ?: return false
        val pre = commentPrefix(h.opus)
        val old = h.packets[1]
        if (old.size < pre.size || !old.copyOfRange(0, pre.size).contentEquals(pre)) return false
        val parsed = AudioTags.parseComments(old.copyOfRange(pre.size, old.size)) ?: return false
        val body = ByteArrayOutputStream()
        body.write(pre)
        val vendor = if (parsed.first.isEmpty()) vendorFallback else parsed.first
        val list = edit(parsed.second)
        fun le(v: Int) = byteArrayOf(v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte())
        body.write(le(vendor.size)); body.write(vendor); body.write(le(list.size))
        for (c in list) { val b = c.toByteArray(Charsets.UTF_8); body.write(le(b.size)); body.write(b) }
        if (!h.opus) body.write(1)
        val newPackets = if (h.opus) listOf(body.toByteArray()) else listOf(body.toByteArray(), h.packets[2])
        for (p in pages.drop(h.pagesUsed)) if (p.serial != h.serial) return false
        tmp.outputStream().buffered().use { out ->
            out.write(pages[0].bytes)
            var seq = 1
            for (p in paginate(newPackets, h.serial, seq)) { out.write(p); seq++ }
            for (p in pages.drop(h.pagesUsed)) {
                val b = p.bytes.copyOf()
                for (i in 0 until 4) { b[18 + i] = (seq ushr (8 * i)).toByte(); b[22 + i] = 0 }
                val c = crc(b)
                for (i in 0 until 4) b[22 + i] = (c ushr (8 * i)).toByte()
                out.write(b); seq++
            }
        }
        return true
    }
}

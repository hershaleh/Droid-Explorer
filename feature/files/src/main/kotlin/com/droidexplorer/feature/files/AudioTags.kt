package com.droidexplorer.feature.files

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile

/**
 * Title, artist and album of FLAC, M4A and Ogg (Vorbis or Opus) files (MP3 goes through [Id3Tags]). Only these three fields are changed;
 * everything else in the file, including the audio bytes and other tags, is kept. The file is rewritten through a
 * temporary file, and a copy of the original is kept first ("name (original).ext") unless one exists.
 */
object AudioTags {
    private val fields = listOf(MediaTags.Field.TITLE, MediaTags.Field.ARTIST, MediaTags.Field.ALBUM)
    private val vorbisKeys = mapOf(MediaTags.Field.TITLE to "TITLE", MediaTags.Field.ARTIST to "ARTIST", MediaTags.Field.ALBUM to "ALBUM")
    private val mp4Types = mapOf(MediaTags.Field.TITLE to "\u00A9nam", MediaTags.Field.ARTIST to "\u00A9ART", MediaTags.Field.ALBUM to "\u00A9alb")

    fun isFlac(f: File) = f.extension.equals("flac", ignoreCase = true)
    fun isMp4Audio(f: File) = f.extension.lowercase() in setOf("m4a", "m4b")
    fun isOgg(f: File) = f.extension.lowercase() in setOf("ogg", "oga", "opus")
    fun supports(f: File) = Id3Tags.isMp3(f) || isFlac(f) || isMp4Audio(f) || isOgg(f)

    fun read(file: File): Map<MediaTags.Field, String>? = when {
        Id3Tags.isMp3(file) -> Id3Tags.read(file)
        isFlac(file) -> runCatching { readFlac(file) }.getOrNull()
        isMp4Audio(file) -> runCatching { readMp4(file) }.getOrNull()
        isOgg(file) -> runCatching { readOgg(file) }.getOrNull()
        else -> null
    }

    fun write(file: File, values: Map<MediaTags.Field, String>, backup: Boolean = true): Boolean = when {
        Id3Tags.isMp3(file) -> Id3Tags.write(file, values, backup)
        !file.canWrite() -> false
        isFlac(file) -> guarded(file, backup) { writeFlac(file, values, it) }
        isMp4Audio(file) -> guarded(file, backup) { writeMp4(file, values, it) }
        isOgg(file) -> guarded(file, backup) { writeOgg(file, values, it) }
        else -> false
    }

    private fun guarded(file: File, backup: Boolean, body: (File) -> Boolean): Boolean {
        val dir = file.parentFile ?: return false
        val tmp = File(dir, ".${file.name}.part")
        return try {
            if (!body(tmp)) return false
            if (backup) {
                val copy = File(dir, "${file.nameWithoutExtension} (original).${file.extension}")
                if (!copy.exists()) file.copyTo(copy)
            }
            file.delete() && tmp.renameTo(file)
        } catch (_: IOException) { false } finally { tmp.delete() }
    }

    private fun u32le(b: ByteArray, o: Int) = (b[o].toInt() and 255) or (b[o + 1].toInt() and 255 shl 8) or (b[o + 2].toInt() and 255 shl 16) or (b[o + 3].toInt() and 255 shl 24)
    private fun u32be(b: ByteArray, o: Int) = (b[o].toInt() and 255 shl 24) or (b[o + 1].toInt() and 255 shl 16) or (b[o + 2].toInt() and 255 shl 8) or (b[o + 3].toInt() and 255)
    private fun be32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private fun le32(v: Int) = byteArrayOf(v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte())

    // ---------------------------------------------------------------- FLAC

    internal class FlacBlock(val type: Int, val data: ByteArray)
    internal class FlacFile(val blocks: List<FlacBlock>, val audioStart: Long)

    internal fun parseFlac(file: File): FlacFile? = RandomAccessFile(file, "r").use { f ->
        val magic = ByteArray(4)
        if (f.length() < 8 || f.read(magic) < 4 || String(magic, Charsets.ISO_8859_1) != "fLaC") return null
        val blocks = ArrayList<FlacBlock>()
        while (true) {
            val h = ByteArray(4)
            f.readFully(h)
            val last = h[0].toInt() and 0x80 != 0
            val len = (h[1].toInt() and 255 shl 16) or (h[2].toInt() and 255 shl 8) or (h[3].toInt() and 255)
            if (len > f.length() - f.filePointer) return null
            val data = ByteArray(len)
            f.readFully(data)
            blocks += FlacBlock(h[0].toInt() and 0x7F, data)
            if (last) break
        }
        FlacFile(blocks, f.filePointer)
    }

    /** vendor + "KEY=value" strings of a Vorbis comment block. */
    internal fun parseComments(d: ByteArray): Pair<ByteArray, List<String>>? {
        if (d.size < 8) return null
        val vl = u32le(d, 0)
        if (vl < 0 || 4 + vl + 4 > d.size) return null
        val vendor = d.copyOfRange(4, 4 + vl)
        var o = 4 + vl
        val n = u32le(d, o); o += 4
        val list = ArrayList<String>()
        repeat(n) {
            if (o + 4 > d.size) return null
            val l = u32le(d, o); o += 4
            if (l < 0 || o + l > d.size) return null
            list += String(d, o, l, Charsets.UTF_8); o += l
        }
        return vendor to list
    }

    private fun buildComments(vendor: ByteArray, comments: List<String>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(le32(vendor.size)); out.write(vendor); out.write(le32(comments.size))
        for (c in comments) { val b = c.toByteArray(Charsets.UTF_8); out.write(le32(b.size)); out.write(b) }
        return out.toByteArray()
    }

    private fun readOgg(file: File): Map<MediaTags.Field, String>? {
        val comments = OggTags.comments(file)?.second ?: return null
        return fields.associateWith { fld ->
            val key = vorbisKeys.getValue(fld)
            comments.firstOrNull { it.substringBefore('=', "").equals(key, ignoreCase = true) }?.substringAfter('=').orEmpty()
        }
    }

    private fun writeOgg(file: File, values: Map<MediaTags.Field, String>, tmp: File): Boolean {
        val changed = values.keys.map { vorbisKeys.getValue(it) }
        val added = fields.filter { it in values && values.getValue(it).isNotEmpty() }.map { vorbisKeys.getValue(it) + "=" + values.getValue(it) }
        return OggTags.write(file, tmp, "Droid Explorer".toByteArray()) { old ->
            old.filter { c -> changed.none { k -> c.substringBefore('=', "").equals(k, ignoreCase = true) } } + added
        }
    }

    private fun readFlac(file: File): Map<MediaTags.Field, String>? {
        val flac = parseFlac(file) ?: return null
        val comments = flac.blocks.firstOrNull { it.type == 4 }?.let { parseComments(it.data) }?.second.orEmpty()
        return fields.associateWith { fld ->
            val key = vorbisKeys.getValue(fld)
            comments.firstOrNull { it.substringBefore('=', "").equals(key, ignoreCase = true) }?.substringAfter('=').orEmpty()
        }
    }

    private fun writeFlac(file: File, values: Map<MediaTags.Field, String>, tmp: File): Boolean {
        val flac = parseFlac(file) ?: return false
        val old = flac.blocks.firstOrNull { it.type == 4 }
        val parsed = old?.let { parseComments(it.data) ?: return false }
        val vendor = parsed?.first ?: "Droid Explorer".toByteArray()
        val changed = values.keys.map { vorbisKeys.getValue(it) }
        val kept = parsed?.second.orEmpty().filter { c -> changed.none { k -> c.substringBefore('=', "").equals(k, ignoreCase = true) } }
        val added = fields.filter { it in values && values.getValue(it).isNotEmpty() }.map { vorbisKeys.getValue(it) + "=" + values.getValue(it) }
        val blocks = ArrayList<FlacBlock>()
        blocks += flac.blocks.filter { it.type != 4 && it.type != 1 }
        blocks += FlacBlock(4, buildComments(vendor, kept + added))
        blocks += FlacBlock(1, ByteArray(1024))
        tmp.outputStream().buffered().use { out ->
            out.write("fLaC".toByteArray(Charsets.ISO_8859_1))
            blocks.forEachIndexed { i, b ->
                out.write((b.type or if (i == blocks.lastIndex) 0x80 else 0))
                out.write(byteArrayOf((b.data.size ushr 16).toByte(), (b.data.size ushr 8).toByte(), b.data.size.toByte()))
                out.write(b.data)
            }
            RandomAccessFile(file, "r").use { f -> f.seek(flac.audioStart); val buf = ByteArray(64 * 1024); while (true) { val n = f.read(buf); if (n < 0) break; out.write(buf, 0, n) } }
        }
        return true
    }

    // ---------------------------------------------------------------- MP4 / M4A

    internal class Atom(val type: String, val start: Long, val size: Long)

    internal fun topLevelAtoms(file: File): List<Atom>? = RandomAccessFile(file, "r").use { f ->
        val len = f.length()
        val out = ArrayList<Atom>()
        var pos = 0L
        while (pos < len) {
            if (pos + 8 > len) return null
            f.seek(pos)
            val h = ByteArray(8); f.readFully(h)
            var size = u32be(h, 0).toLong() and 0xFFFFFFFFL
            if (size == 1L) { size = f.readLong() } else if (size == 0L) size = len - pos
            if (size < 8 || pos + size > len) return null
            out += Atom(String(h, 4, 4, Charsets.ISO_8859_1), pos, size)
            pos += size
        }
        out
    }

    private class Box(val type: String, val start: Int, val size: Int)

    private fun children(b: ByteArray, from: Int, to: Int): List<Box>? {
        val out = ArrayList<Box>()
        var o = from
        while (o < to) {
            if (o + 8 > to) return null
            var size = u32be(b, o)
            if (size == 0) size = to - o
            if (size < 8 || o + size > to) return null
            out += Box(String(b, o + 4, 4, Charsets.ISO_8859_1), o, size)
            o += size
        }
        return out
    }

    private fun box(type: String, payload: ByteArray): ByteArray = be32(8 + payload.size) + type.toByteArray(Charsets.ISO_8859_1) + payload

    private fun moovOf(file: File, atoms: List<Atom>): ByteArray? {
        val m = atoms.firstOrNull { it.type == "moov" } ?: return null
        if (m.size > 200L * 1024 * 1024) return null
        return RandomAccessFile(file, "r").use { f -> f.seek(m.start); ByteArray(m.size.toInt()).also { f.readFully(it) } }
    }

    private fun find(b: ByteArray, parent: Box, headerExtra: Int = 0, type: String): Box? =
        children(b, parent.start + 8 + headerExtra, parent.start + parent.size)?.firstOrNull { it.type == type }

    private fun readMp4(file: File): Map<MediaTags.Field, String>? {
        val atoms = topLevelAtoms(file) ?: return null
        val moov = moovOf(file, atoms) ?: return null
        val root = Box("moov", 0, moov.size)
        val ilst = find(moov, root, 0, "udta")?.let { find(moov, it, 0, "meta") }?.let { find(moov, it, 4, "ilst") }
        val items = ilst?.let { children(moov, it.start + 8, it.start + it.size) }.orEmpty()
        return fields.associateWith { fld ->
            val t = mp4Types.getValue(fld)
            items.firstOrNull { it.type == t }?.let { item ->
                find(moov, item, 0, "data")?.let { d -> if (d.size > 16) String(moov, d.start + 16, d.size - 16, Charsets.UTF_8) else "" }
            }.orEmpty()
        }
    }

    private fun item(type: String, text: String): ByteArray =
        box(type, box("data", byteArrayOf(0, 0, 0, 1, 0, 0, 0, 0) + text.toByteArray(Charsets.UTF_8)))

    private fun newIlst(old: ByteArray?, oldBox: Box?, values: Map<MediaTags.Field, String>): ByteArray {
        val changed = values.keys.map { mp4Types.getValue(it) }
        val out = ByteArrayOutputStream()
        if (old != null && oldBox != null) for (c in children(old, oldBox.start + 8, oldBox.start + oldBox.size).orEmpty()) {
            if (c.type !in changed) out.write(old, c.start, c.size)
        }
        for (fld in fields) values[fld]?.takeIf { it.isNotEmpty() }?.let { out.write(item(mp4Types.getValue(fld), it)) }
        return box("ilst", out.toByteArray())
    }

    private val hdlr = box("hdlr", byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0) + "mdir".toByteArray() + "appl".toByteArray() + ByteArray(8) + byteArrayOf(0))

    /** A moov box with the three fields replaced; creates udta/meta/ilst when missing. */
    private fun newMoov(moov: ByteArray, values: Map<MediaTags.Field, String>): ByteArray? {
        val root = Box("moov", 0, moov.size)
        val top = children(moov, 8, moov.size) ?: return null
        val udta = top.firstOrNull { it.type == "udta" }
        val udtaKids = udta?.let { children(moov, it.start + 8, it.start + it.size) ?: return null }.orEmpty()
        val meta = udtaKids.firstOrNull { it.type == "meta" }
        val metaKids = meta?.let { children(moov, it.start + 12, it.start + it.size) ?: return null }.orEmpty()
        val ilstOld = metaKids.firstOrNull { it.type == "ilst" }
        val ilst = newIlst(moov, ilstOld, values)
        val metaBody = ByteArrayOutputStream().also { o ->
            o.write(byteArrayOf(0, 0, 0, 0))
            if (metaKids.none { it.type == "hdlr" }) o.write(hdlr)
            var wrote = false
            for (k in metaKids) { if (k.type == "ilst") { o.write(ilst); wrote = true } else o.write(moov, k.start, k.size) }
            if (!wrote) o.write(ilst)
        }.toByteArray()
        val newMeta = box("meta", metaBody)
        val udtaBody = ByteArrayOutputStream().also { o ->
            var wrote = false
            for (k in udtaKids) { if (k.type == "meta") { o.write(newMeta); wrote = true } else o.write(moov, k.start, k.size) }
            if (!wrote) o.write(newMeta)
        }.toByteArray()
        val newUdta = box("udta", udtaBody)
        val moovBody = ByteArrayOutputStream().also { o ->
            var wrote = false
            for (k in top) { if (k.type == "udta") { o.write(newUdta); wrote = true } else o.write(moov, k.start, k.size) }
            if (!wrote) o.write(newUdta)
        }.toByteArray()
        return box("moov", moovBody).also { check(root.size == moov.size) }
    }

    private val containers = setOf("trak", "mdia", "minf", "stbl")

    /** Adds [delta] to every chunk offset (stco / co64) under [from, to). */
    private fun shiftChunkOffsets(b: ByteArray, from: Int, to: Int, delta: Int): Boolean {
        for (c in children(b, from, to) ?: return false) {
            when (c.type) {
                in containers -> if (!shiftChunkOffsets(b, c.start + 8, c.start + c.size, delta)) return false
                "stco" -> { val n = u32be(b, c.start + 12); for (i in 0 until n) { val p = c.start + 16 + 4 * i; val v = u32be(b, p).toLong() and 0xFFFFFFFFL; val nv = v + delta; if (nv < 0 || nv > 0xFFFFFFFFL) return false; System.arraycopy(be32(nv.toInt()), 0, b, p, 4) } }
                "co64" -> { val n = u32be(b, c.start + 12); for (i in 0 until n) { val p = c.start + 16 + 8 * i; var v = 0L; for (k in 0 until 8) v = (v shl 8) or (b[p + k].toLong() and 255); v += delta; for (k in 0 until 8) b[p + k] = (v ushr (56 - 8 * k)).toByte() } }
            }
        }
        return true
    }

    /** The chunk offsets of every track (for checks). */
    internal fun chunkOffsets(file: File): List<Long> {
        val atoms = topLevelAtoms(file) ?: return emptyList()
        val moov = moovOf(file, atoms) ?: return emptyList()
        val out = ArrayList<Long>()
        fun walk(from: Int, to: Int) {
            for (c in children(moov, from, to).orEmpty()) when (c.type) {
                in containers -> walk(c.start + 8, c.start + c.size)
                "stco" -> for (i in 0 until u32be(moov, c.start + 12)) out += u32be(moov, c.start + 16 + 4 * i).toLong() and 0xFFFFFFFFL
            }
        }
        walk(8, moov.size)
        return out
    }

    private fun writeMp4(file: File, values: Map<MediaTags.Field, String>, tmp: File): Boolean {
        val atoms = topLevelAtoms(file) ?: return false
        if (atoms.any { it.type == "moof" }) return false // fragmented files keep offsets elsewhere
        val moovAtom = atoms.firstOrNull { it.type == "moov" } ?: return false
        val moov = moovOf(file, atoms) ?: return false
        val rebuilt = newMoov(moov, values) ?: return false
        val delta = rebuilt.size - moov.size
        val moovFirst = atoms.firstOrNull { it.type == "mdat" }?.let { moovAtom.start < it.start } ?: false
        if (moovFirst && delta != 0 && !shiftChunkOffsets(rebuilt, 8, rebuilt.size, delta)) return false
        tmp.outputStream().buffered().use { out ->
            RandomAccessFile(file, "r").use { f ->
                val buf = ByteArray(64 * 1024)
                for (a in atoms) {
                    if (a.type == "moov") { out.write(rebuilt); continue }
                    f.seek(a.start)
                    var left = a.size
                    while (left > 0) { val n = f.read(buf, 0, minOf(left, buf.size.toLong()).toInt()); if (n < 0) throw IOException("short read"); out.write(buf, 0, n); left -= n }
                }
            }
        }
        return true
    }
}

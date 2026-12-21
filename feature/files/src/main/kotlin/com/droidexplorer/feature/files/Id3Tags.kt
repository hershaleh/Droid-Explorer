package com.droidexplorer.feature.files

import java.io.File
import java.io.IOException

/** Reads and rewrites the title, artist and album of an MP3 (ID3v2); every other frame (cover, lyrics...) is kept as it was. */
object Id3Tags {
    private val frameIds = mapOf(MediaTags.Field.TITLE to "TIT2", MediaTags.Field.ARTIST to "TPE1", MediaTags.Field.ALBUM to "TALB")

    private class Frame(val id: String, val body: ByteArray)
    private class Tag(val frames: List<Frame>, val totalSize: Int)

    private fun syncsafe(b: ByteArray, o: Int) = (b[o].toInt() and 127 shl 21) or (b[o + 1].toInt() and 127 shl 14) or (b[o + 2].toInt() and 127 shl 7) or (b[o + 3].toInt() and 127)
    private fun plain(b: ByteArray, o: Int) = (b[o].toInt() and 255 shl 24) or (b[o + 1].toInt() and 255 shl 16) or (b[o + 2].toInt() and 255 shl 8) or (b[o + 3].toInt() and 255)

    private fun parse(data: ByteArray): Tag? {
        if (data.size < 10 || String(data, 0, 3, Charsets.ISO_8859_1) != "ID3") return null
        val version = data[3].toInt()
        if (version != 3 && version != 4) return null
        val size = syncsafe(data, 6)
        val flags = data[5].toInt()
        if (flags and 0x80 != 0 || size < 0 || 10 + size > data.size) return null // whole-tag unsynchronisation: leave such files alone
        var pos = 10
        if (flags and 0x40 != 0) { // extended header
            pos += if (version == 4) syncsafe(data, pos) else plain(data, pos) + 4
        }
        val end = 10 + size
        val frames = ArrayList<Frame>()
        while (pos + 10 <= end) {
            if (data[pos].toInt() == 0) break
            val id = String(data, pos, 4, Charsets.ISO_8859_1)
            val len = if (version == 4) syncsafe(data, pos + 4) else plain(data, pos + 4)
            val fflags = ((data[pos + 8].toInt() and 255) shl 8) or (data[pos + 9].toInt() and 255)
            pos += 10
            if (len < 0 || pos + len > end) break
            // Compressed, encrypted or per-frame unsynchronised frames cannot be carried over safely: they are dropped.
            val unsafe = if (version == 4) fflags and 0x000F != 0 else fflags and 0x00C0 != 0
            if (!unsafe && len > 0) frames += Frame(id, data.copyOfRange(pos, pos + len))
            pos += len
        }
        return Tag(frames, end)
    }

    private fun decode(body: ByteArray): String {
        if (body.isEmpty()) return ""
        val text = body.copyOfRange(1, body.size)
        val s = when (body[0].toInt()) {
            0 -> String(text, Charsets.ISO_8859_1)
            1 -> String(text, Charsets.UTF_16)
            2 -> String(text, Charsets.UTF_16BE)
            else -> String(text, Charsets.UTF_8)
        }
        return s.trimEnd('\u0000').trim()
    }

    private fun encode(value: String): ByteArray = byteArrayOf(3) + value.toByteArray(Charsets.UTF_8)

    private fun head(file: File): ByteArray? = try {
        file.inputStream().use { i ->
            val h = ByteArray(10)
            if (i.read(h) < 10 || String(h, 0, 3, Charsets.ISO_8859_1) != "ID3") null
            else { val all = ByteArray(10 + syncsafe(h, 6)); h.copyInto(all); var n = 10; while (n < all.size) { val r = i.read(all, n, all.size - n); if (r < 0) break; n += r }; if (n < all.size) null else all }
        }
    } catch (_: IOException) { null }

    fun isMp3(f: File) = f.extension.equals("mp3", ignoreCase = true)

    /** The three fields of an MP3 (empty text when missing). Null if it is not an MP3 or its tag cannot be read. */
    fun read(file: File): Map<MediaTags.Field, String>? {
        if (!isMp3(file)) return null
        val tag = if (file.length() < 10) null else (head(file)?.let { parse(it) })
        val frames = tag?.frames.orEmpty()
        return frameIds.mapValues { (_, id) -> frames.firstOrNull { it.id == id }?.let { decode(it.body) }.orEmpty() }
    }

    /** Writes the given fields as an ID3v2.3 tag; a copy of the original is kept first ("name (original).mp3") unless one exists. */
    fun write(file: File, values: Map<MediaTags.Field, String>, backup: Boolean = true): Boolean {
        if (!isMp3(file) || !file.canWrite()) return false
        val dir = file.parentFile ?: return false
        return try {
            val old = head(file)?.let { parse(it) }
            if (old == null && head(file) != null) return false // an ID3 tag we cannot rewrite safely
            if (backup) {
                val copy = File(dir, "${file.nameWithoutExtension} (original).${file.extension}")
                if (!copy.exists()) file.copyTo(copy)
            }
            val keep = old?.frames.orEmpty().filter { f -> frameIds.none { (field, id) -> id == f.id && field in values } }
            val frames = ArrayList<Frame>(keep)
            for ((field, id) in frameIds) values[field]?.let { v -> if (v.isNotEmpty()) frames += Frame(id, encode(v)) }
            val tag = java.io.ByteArrayOutputStream()
            for (f in frames) {
                tag.write(f.id.toByteArray(Charsets.ISO_8859_1))
                tag.write(byteArrayOf((f.body.size shr 24).toByte(), (f.body.size shr 16).toByte(), (f.body.size shr 8).toByte(), f.body.size.toByte(), 0, 0))
                tag.write(f.body)
            }
            tag.write(ByteArray(256)) // padding
            val body = tag.toByteArray()
            val header = byteArrayOf('I'.code.toByte(), 'D'.code.toByte(), '3'.code.toByte(), 3, 0, 0,
                (body.size shr 21 and 127).toByte(), (body.size shr 14 and 127).toByte(), (body.size shr 7 and 127).toByte(), (body.size and 127).toByte())
            val skip = old?.totalSize ?: 0
            val tmp = File(dir, ".${file.name}.part")
            try {
                tmp.outputStream().buffered().use { out ->
                    out.write(header); out.write(body)
                    file.inputStream().buffered().use { i -> i.skip(skip.toLong()); i.copyTo(out) }
                }
                if (!file.delete() || !tmp.renameTo(file)) return false
            } finally { tmp.delete() }
            true
        } catch (_: IOException) { false }
    }
}

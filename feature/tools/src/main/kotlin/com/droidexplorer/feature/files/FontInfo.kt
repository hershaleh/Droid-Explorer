package com.droidexplorer.feature.files

import java.io.File
import java.nio.ByteBuffer

/** What a font file says about itself. */
data class FontInfo(
    val family: String, val style: String, val fullName: String, val version: String,
    val copyright: String, val license: String,
    val weight: Int, val italic: Boolean, val glyphs: Int,
    val scripts: List<String>, val format: String, val faces: Int,
) {
    companion object {
        val EXTENSIONS = setOf("ttf", "otf", "ttc", "otc")
        fun isFont(name: String) = name.substringAfterLast('.', "").lowercase() in EXTENSIONS

        /** Reads a TrueType/OpenType (or collection) file; null when it is not a font this reader understands. */
        fun read(file: File): FontInfo? = try {
            if (!file.isFile || file.length() < 64 || file.length() > 60L * 1024 * 1024) null else parse(file.readBytes())
        } catch (_: Exception) { null }

        // Characters that stand for a script: a font "covers" the script when it has the character.
        private val SCRIPTS = listOf(
            "Latin" to 0x41, "Hebrew" to 0x5D0, "Arabic" to 0x627, "Cyrillic" to 0x416, "Greek" to 0x3A9,
            "Devanagari" to 0x905, "Thai" to 0xE01, "Japanese (kana)" to 0x3042, "Chinese (Han)" to 0x4E2D, "Korean (Hangul)" to 0xAC00,
        )

        fun parse(data: ByteArray): FontInfo? {
            val b = ByteBuffer.wrap(data)
            var base = 0; var faces = 1
            if (data.size > 12 && String(data, 0, 4, Charsets.ISO_8859_1) == "ttcf") {
                faces = b.getInt(8).coerceIn(1, 1000); base = b.getInt(12)
            }
            if (base < 0 || base + 12 > data.size) return null
            val tag = String(data, base, 4, Charsets.ISO_8859_1)
            val cff = tag == "OTTO"
            if (!cff && b.getInt(base) != 0x00010000 && tag != "true") return null
            val n = b.getShort(base + 4).toInt() and 0xFFFF
            val tables = HashMap<String, Pair<Int, Int>>()
            for (i in 0 until n) {
                val e = base + 12 + i * 16
                if (e + 16 > data.size) return null
                val off = b.getInt(e + 8); val len = b.getInt(e + 12)
                if (off < 0 || len < 0 || off.toLong() + len > data.size) continue
                tables[String(data, e, 4, Charsets.ISO_8859_1)] = off to len
            }
            val names = tables["name"]?.let { readNames(b, data, it.first, it.second) } ?: emptyMap()
            val family = names[16] ?: names[1] ?: return null
            val style = names[17] ?: names[2] ?: ""
            var weight = 400; var italic = false
            tables["OS/2"]?.let { (o, l) ->
                if (l >= 64) { weight = (b.getShort(o + 4).toInt() and 0xFFFF).takeIf { it in 1..1000 } ?: 400; italic = b.getShort(o + 62).toInt() and 1 != 0 }
            }
            tables["head"]?.let { (o, l) -> if (l >= 46 && b.getShort(o + 44).toInt() and 2 != 0) italic = true }
            val glyphs = tables["maxp"]?.let { (o, l) -> if (l >= 6) b.getShort(o + 4).toInt() and 0xFFFF else 0 } ?: 0
            val cmap = tables["cmap"]?.let { CmapReader(b, it.first, it.second) }
            val scripts = if (cmap == null) emptyList() else SCRIPTS.filter { cmap.has(it.second) }.map { it.first }
            return FontInfo(
                family, style, names[4] ?: "$family $style".trim(), names[5].orEmpty(), names[0].orEmpty(), names[13].orEmpty(),
                weight, italic, glyphs, scripts, if (cff) "OpenType (CFF)" else "TrueType", faces,
            )
        }

        private fun readNames(b: ByteBuffer, data: ByteArray, off: Int, len: Int): Map<Int, String> {
            if (len < 6) return emptyMap()
            val count = b.getShort(off + 2).toInt() and 0xFFFF
            val strings = off + (b.getShort(off + 4).toInt() and 0xFFFF)
            data class Rec(val platform: Int, val lang: Int, val id: Int, val text: String)
            val recs = ArrayList<Rec>()
            for (i in 0 until count) {
                val r = off + 6 + i * 12
                if (r + 12 > data.size) break
                val platform = b.getShort(r).toInt() and 0xFFFF
                val lang = b.getShort(r + 4).toInt() and 0xFFFF
                val id = b.getShort(r + 6).toInt() and 0xFFFF
                val l = b.getShort(r + 8).toInt() and 0xFFFF; val o = strings + (b.getShort(r + 10).toInt() and 0xFFFF)
                if (o < 0 || o + l > data.size) continue
                val text = when (platform) { 0, 3 -> String(data, o, l, Charsets.UTF_16BE); 1 -> String(data, o, l, Charsets.ISO_8859_1); else -> continue }
                recs.add(Rec(platform, lang, id, text.trim()))
            }
            // Prefer Windows English, then any Windows name, then Mac or Unicode ones.
            return recs.groupBy { it.id }.mapValues { (_, l) ->
                (l.firstOrNull { it.platform == 3 && it.lang == 0x409 } ?: l.firstOrNull { it.platform == 3 } ?: l.first()).text
            }.filterValues { it.isNotEmpty() }
        }
    }

    /** Looks up characters in the font's character map (formats 4 and 12, the ones fonts use for text). */
    private class CmapReader(val b: ByteBuffer, val start: Int, val length: Int) {
        private val subtables: List<Int> = run {
            val n = b.getShort(start + 2).toInt() and 0xFFFF
            (0 until n).mapNotNull { i ->
                val r = start + 4 + i * 8
                if (r + 8 > b.capacity()) return@mapNotNull null
                val platform = b.getShort(r).toInt() and 0xFFFF; val enc = b.getShort(r + 2).toInt() and 0xFFFF
                if (platform == 0 || (platform == 3 && (enc == 1 || enc == 10))) start + b.getInt(r + 4) else null
            }
        }

        fun has(cp: Int): Boolean = subtables.any { runCatching { lookup(it, cp) }.getOrDefault(false) }

        private fun lookup(t: Int, cp: Int): Boolean {
            when (b.getShort(t).toInt() and 0xFFFF) {
                4 -> {
                    if (cp > 0xFFFF) return false
                    val segs = (b.getShort(t + 6).toInt() and 0xFFFF) / 2
                    val ends = t + 14; val starts = ends + segs * 2 + 2; val deltas = starts + segs * 2; val ranges = deltas + segs * 2
                    for (i in 0 until segs) {
                        val end = b.getShort(ends + i * 2).toInt() and 0xFFFF
                        if (cp > end) continue
                        val s = b.getShort(starts + i * 2).toInt() and 0xFFFF
                        if (cp < s) return false
                        val delta = b.getShort(deltas + i * 2).toInt() and 0xFFFF
                        val ro = b.getShort(ranges + i * 2).toInt() and 0xFFFF
                        val glyph = if (ro == 0) (cp + delta) and 0xFFFF else {
                            val g = b.getShort(ranges + i * 2 + ro + (cp - s) * 2).toInt() and 0xFFFF
                            if (g == 0) 0 else (g + delta) and 0xFFFF
                        }
                        return glyph != 0
                    }
                    return false
                }
                12 -> {
                    val groups = b.getInt(t + 12)
                    for (i in 0 until groups) {
                        val g = t + 16 + i * 12
                        val s = b.getInt(g); val e = b.getInt(g + 4)
                        if (cp in s..e) return b.getInt(g + 8) + (cp - s) != 0
                    }
                    return false
                }
            }
            return false
        }
    }
}

/** The person's own set of fonts, kept inside the app so they stay available. */
class FontCollection(private val dir: File) {
    fun list(): List<File> = dir.listFiles { f -> f.isFile && FontInfo.isFont(f.name) }.orEmpty().sortedBy { it.name.lowercase() }

    /** Copies a valid font into the collection under a name that is not taken; null if it is not a readable font. */
    fun add(src: File): File? {
        if (FontInfo.read(src) == null) return null
        dir.mkdirs()
        var dst = File(dir, src.name); var n = 2
        while (dst.exists()) { dst = File(dir, "${src.nameWithoutExtension} ($n).${src.extension}"); n++ }
        return try { src.copyTo(dst); dst } catch (_: java.io.IOException) { null }
    }

    fun remove(f: File): Boolean = f.parentFile == dir && f.delete()
    fun contains(src: File) = list().any { it.name == src.name && it.length() == src.length() }
}

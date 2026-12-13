package com.droidexplorer.feature.files

import java.io.File

data class Cue(val startMs: Long, val endMs: Long, val text: String)

/** Subtitles: SRT and WebVTT files are read into cues; the player shows the one for the current time. */
object Subtitles {
    val EXTENSIONS = listOf("srt", "vtt")
    private val time = Regex("(?:(\\d+):)?(\\d{1,2}):(\\d{2})[.,](\\d{1,3})")

    private fun ms(m: MatchResult): Long {
        val (h, mi, s, f) = m.destructured
        return (h.ifEmpty { "0" }.toLong() * 3600 + mi.toLong() * 60 + s.toLong()) * 1000 + f.padEnd(3, '0').toLong()
    }

    fun parse(text: String): List<Cue> {
        val out = ArrayList<Cue>()
        for (block in text.replace("\r\n", "\n").replace('\r', '\n').removePrefix("\uFEFF").split(Regex("\n{2,}"))) {
            val lines = block.split('\n').filter { it.isNotBlank() }
            val at = lines.indexOfFirst { "-->" in it }; if (at < 0) continue
            val parts = lines[at].split("-->")
            val a = time.find(parts[0]) ?: continue; val b = time.find(parts.getOrElse(1) { "" }) ?: continue
            val body = lines.drop(at + 1).joinToString("\n") { it.replace(Regex("<[^>]*>"), "").replace(Regex("\\{\\\\[^}]*}"), "").trim() }.trim()
            if (body.isNotEmpty()) out += Cue(ms(a), ms(b), body)
        }
        return out.sortedBy { it.startMs }
    }

    fun at(cues: List<Cue>, positionMs: Long): String? = cues.firstOrNull { positionMs >= it.startMs && positionMs < it.endMs }?.text

    /** A subtitle file next to [video] with the same name (video.srt, video.vtt), if any. */
    fun findFor(video: File): File? = EXTENSIONS.map { File(video.parentFile, video.nameWithoutExtension + "." + it) }.firstOrNull { it.isFile }

    fun load(file: File): List<Cue> = runCatching { parse(TextFile.read(file).text) }.getOrDefault(emptyList())
}

/** Where each video stopped, so playing it again continues from there. Keeps the latest 100. */
class PlaybackResume(private val settings: ExplorerSettings) {
    private fun load(): LinkedHashMap<String, Long> {
        val m = LinkedHashMap<String, Long>()
        settings.list(KEY).forEach { l -> val p = l.substringBefore('\t'); val v = l.substringAfter('\t', "").toLongOrNull(); if (p.isNotEmpty() && v != null) m[p] = v }
        return m
    }

    /** Remembers [positionMs]; a start (under 10 s) or an end (last 10 s) is forgotten instead. */
    fun save(path: String, positionMs: Long, durationMs: Long) {
        val m = load(); m.remove(path)
        if (positionMs >= MIN_MS && (durationMs <= 0 || positionMs < durationMs - END_MS)) m[path] = positionMs
        while (m.size > 100) m.remove(m.keys.first())
        settings.putList(KEY, m.map { (p, v) -> "$p\t$v" })
    }

    fun get(path: String): Long = load()[path] ?: 0L

    companion object { const val KEY = "playbackResume"; const val MIN_MS = 10_000L; const val END_MS = 10_000L }
}

object PlayerSpeeds {
    val VALUES = listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f)
    fun next(current: Float): Float = VALUES[(VALUES.indexOfFirst { it == current }.let { if (it < 0) VALUES.indexOf(1f) else it } + 1) % VALUES.size]
    fun label(s: Float): String = (if (s == s.toInt().toFloat()) s.toInt().toString() else s.toString().trimEnd('0')) + "×"
}

package com.droidexplorer.feature.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import java.io.File

/** Synced lyrics from a .lrc file next to the song: "[mm:ss.xx] line". */
object Lyrics {
    private val stamp = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.:](\\d{1,3}))?]")

    fun parse(text: String): List<Cue> {
        val starts = ArrayList<Pair<Long, String>>()
        for (raw in text.removePrefix("\uFEFF").lines()) {
            val marks = stamp.findAll(raw).toList()
            if (marks.isEmpty()) continue
            val line = raw.substring(marks.last().range.last + 1).trim()
            for (m in marks) {
                val (mi, s, f) = m.destructured
                starts += (mi.toLong() * 60 + s.toLong()) * 1000 + f.padEnd(3, '0').toLong() to line
            }
        }
        val sorted = starts.sortedBy { it.first }
        return sorted.mapIndexedNotNull { i, (t, line) ->
            if (line.isEmpty()) null else Cue(t, sorted.getOrNull(i + 1)?.first ?: (t + 8000), line)
        }
    }

    fun findFor(song: File): File? = File(song.parentFile, song.nameWithoutExtension + ".lrc").takeIf { it.isFile }

    fun load(song: File): List<Cue> = findFor(song)?.let { runCatching { parse(it.readText()) }.getOrNull() }.orEmpty()
}

/** The picture embedded in an audio file's tags, if any. */
object Cover {
    fun load(song: File, maxSide: Int = 800): Bitmap? = runCatching {
        val r = MediaMetadataRetriever()
        try {
            r.setDataSource(song.path)
            val bytes = r.embeddedPicture ?: return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > maxSide || bounds.outHeight / sample > maxSide) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        } finally { runCatching { r.release() } }
    }.getOrNull()
}

package com.droidexplorer.feature.files

import android.content.ContentResolver
import android.provider.MediaStore
import java.io.File

data class Track(val path: String, val title: String, val artist: String, val album: String, val durationMs: Long, val genre: String = "")

/** The phone's music, grouped by artist or album, plus simple playlists kept in the app's settings. */
object MusicLibrary {
    enum class By { ARTIST, ALBUM, GENRE, FOLDER }

    /** Every music file Android has indexed (needs the storage permission the app already asks for). */
    fun load(resolver: ContentResolver): List<Track> {
        val out = ArrayList<Track>()
        @Suppress("DEPRECATION")
        val withGenre = android.os.Build.VERSION.SDK_INT >= 30
        val cols = arrayOf(MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.DURATION) +
            if (withGenre) arrayOf(MediaStore.Audio.Media.GENRE) else emptyArray()
        runCatching {
            resolver.query(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols, "${MediaStore.Audio.Media.IS_MUSIC} != 0", null, MediaStore.Audio.Media.TITLE + " COLLATE NOCASE")?.use { c ->
                while (c.moveToNext()) {
                    val path = c.getString(0) ?: continue
                    fun s(i: Int) = c.getString(i)?.takeUnless { it == "<unknown>" }.orEmpty()
                    out.add(Track(path, s(1).ifBlank { File(path).nameWithoutExtension }, s(2), s(3), c.getLong(4), if (withGenre) s(5) else ""))
                }
            }
        }
        return out
    }

    /** Groups sorted by name ignoring case; tracks without that tag are collected under the empty name, last. */
    fun groups(tracks: List<Track>, by: By): List<Pair<String, List<Track>>> {
        val key: (Track) -> String = { when (by) { By.ARTIST -> it.artist; By.ALBUM -> it.album; By.GENRE -> it.genre; By.FOLDER -> File(it.path).parent.orEmpty() } }
        val map = tracks.groupBy { key(it).trim().lowercase() }
        fun name(list: List<Track>) = key(list.first()).trim()
        val named = map.filterKeys { it.isNotEmpty() }.values.sortedBy { it.let(::name).lowercase() }.map { name(it) to it.sortedBy { t -> t.title.lowercase() } }
        return named + listOfNotNull(map[""]?.let { "" to it.sortedBy { t -> t.title.lowercase() } })
    }

    fun search(tracks: List<Track>, text: String): List<Track> {
        val q = text.trim().lowercase()
        if (q.isEmpty()) return tracks
        return tracks.filter { q in it.title.lowercase() || q in it.artist.lowercase() || q in it.album.lowercase() }
    }
}

/** Reading and writing .m3u playlist files. */
object M3u {
    /** The entries of an .m3u/.m3u8 text; relative paths are resolved against [baseDir]. Comments and blank lines are skipped. */
    fun parse(text: String, baseDir: File): List<String> =
        text.lineSequence().map { it.trim().trimStart('\uFEFF') }.filter { it.isNotEmpty() && !it.startsWith("#") }
            .map { if (it.startsWith("/")) it else File(baseDir, it).path }.toList()

    fun write(paths: List<String>): String = "#EXTM3U\n" + paths.joinToString("\n") { it } + "\n"
    fun isPlaylist(name: String) = name.substringAfterLast('.', "").lowercase().let { it == "m3u" || it == "m3u8" }
}

/** Playlists stored as lists of file paths in the settings. */
class Playlists(private val settings: ExplorerSettings) {
    fun names(): List<String> = settings.list(NAMES)
    private fun key(name: String) = "playlist:$name"
    fun valid(name: String) = name.trim().let { it.isNotEmpty() && it.length <= 60 && '\n' !in it }

    /** Creates an empty playlist; false when the name is invalid or already used. */
    fun create(name: String): Boolean {
        val n = name.trim()
        if (!valid(n) || names().any { it.equals(n, ignoreCase = true) }) return false
        settings.putList(NAMES, names() + n)
        settings.putList(key(n), emptyList())
        return true
    }
    fun delete(name: String) { settings.putList(NAMES, names().filter { it != name }); settings.putList(key(name), emptyList()) }
    fun tracks(name: String): List<String> = settings.list(key(name))
    /** Adds paths that are not in the playlist yet, in the given order; returns how many were added. */
    fun add(name: String, paths: List<String>): Int {
        val have = tracks(name).toMutableList()
        val fresh = paths.filter { it !in have }.distinct()
        if (name !in names()) return 0
        settings.putList(key(name), have + fresh)
        return fresh.size
    }
    /** Moves [path] one place up ([delta] = -1) or down (+1) in the playlist; false when it cannot move. */
    fun move(name: String, path: String, delta: Int): Boolean {
        val l = tracks(name).toMutableList()
        val i = l.indexOf(path)
        val j = i + delta
        if (i < 0 || j !in l.indices) return false
        l[i] = l[j].also { l[j] = l[i] }
        settings.putList(key(name), l)
        return true
    }

    fun remove(name: String, path: String) { settings.putList(key(name), tracks(name).filter { it != path }) }

    companion object { const val NAMES = "playlistNames" }
}

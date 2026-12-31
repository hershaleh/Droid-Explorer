package com.droidexplorer.feature.files

import java.net.URLDecoder
import java.net.URLEncoder

/** One third-party component the app ships with. */
data class Component(val name: String, val version: String, val license: String, val purpose: String)

/** The open-source list shown in the updates center. Keep in step with gradle/libs.versions.toml (a test checks it). */
object OpenSource {
    val components = listOf(
        Component("Kotlin", "2.0.21", "Apache 2.0", "Language and runtime library"),
        Component("Jetpack Compose (BOM)", "2024.10.01", "Apache 2.0", "User interface"),
        Component("AndroidX Activity Compose", "1.9.3", "Apache 2.0", "Screens and back handling"),
        Component("SMBJ", "0.13.0", "Apache 2.0", "SMB network shares"),
        Component("SSHJ", "0.38.0", "Apache 2.0", "SFTP"),
        Component("BouncyCastle (with SSHJ)", "bundled", "MIT-style", "Encryption for SFTP"),
        Component("SLF4J (with SSHJ)", "bundled", "MIT", "Logging interface"),
        Component("OkHttp", "4.12.0", "Apache 2.0", "WebDAV and downloads"),
        Component("Apache Commons Compress", "1.27.1", "Apache 2.0", "7z, TAR and other archives"),
        Component("Selawik", "1.01", "SIL Open Font License 1.1", "The text font (Latin letters)"),
        Component("Junrar", "7.5.5", "UnRAR license (read only)", "Opening RAR archives"),
        Component("XZ for Java", "1.10", "Public domain", "XZ and 7z compression"),
        Component("PdfBox Android", "2.0.27.0", "Apache 2.0", "PDF text and search"),
        Component("AndroidSVG", "1.4", "Apache 2.0", "SVG pictures"),
        Component("Apache Commons Net", "3.11.1", "Apache 2.0", "FTP"),
    )
}

/** One line of update history. */
data class HistoryEntry(val time: Long, val event: String, val version: String)

/** What happened with updates, newest first: checks, installs started, and each version the app has actually run as. */
class UpdateHistory(private val settings: ExplorerSettings, private val limit: Int = 50) {
    fun entries(): List<HistoryEntry> = settings.list("updateHistory").mapNotNull {
        val f = it.split('|')
        val t = f.getOrNull(0)?.toLongOrNull() ?: return@mapNotNull null
        HistoryEntry(t, f.getOrNull(1) ?: return@mapNotNull null, f.getOrNull(2).orEmpty())
    }

    fun add(event: String, version: String = "", now: Long = System.currentTimeMillis()) {
        val line = "$now|${event.replace('|', '/')}|${version.replace('|', '/')}"
        settings.putList("updateHistory", (listOf(line) + settings.list("updateHistory")).take(limit))
    }

    /** Called at every start: a changed version means an update (or a first run) really happened. */
    fun noteRun(version: String, now: Long = System.currentTimeMillis()) {
        val last = settings.text("lastRunVersion")
        if (last == version) return
        add(if (last == null) "first-run" else "updated", version, now)
        settings.putText("lastRunVersion", version)
    }
}

/** A text backup of all the app's settings, so they can be kept or moved to another phone. */
object SettingsBackup {
    private const val HEADER = "droid-explorer-settings 1"

    fun encode(values: Map<String, Any>): String = buildString {
        append(HEADER).append('\n')
        values.toSortedMap().forEach { (k, v) ->
            val type = if (v is Boolean) "b" else "s"
            append(type).append('\t').append(URLEncoder.encode(k, "UTF-8")).append('\t').append(URLEncoder.encode(v.toString(), "UTF-8")).append('\n')
        }
    }

    const val FILE_PREFIX = "Droid Explorer settings"

    /** Writes the backup into [dir] under a name that is not taken yet. */
    fun save(settings: ExplorerSettings, dir: java.io.File): java.io.File? = try {
        var f = java.io.File(dir, "$FILE_PREFIX.txt"); var n = 2
        while (f.exists()) f = java.io.File(dir, "$FILE_PREFIX ($n).txt").also { n++ }
        f.writeText(encode(settings.snapshot())); f
    } catch (_: java.io.IOException) { null }

    /** Backups made by this app that lie in [dir]. */
    fun findIn(dir: java.io.File): List<java.io.File> =
        dir.listFiles { f -> f.isFile && f.name.startsWith(FILE_PREFIX) && f.name.endsWith(".txt") && f.length() < 1_000_000 }.orEmpty()
            .filter { runCatching { decode(it.readText()) != null }.getOrDefault(false) }.sortedBy { it.name }

    fun restore(settings: ExplorerSettings, file: java.io.File): Boolean {
        val values = runCatching { decode(file.readText()) }.getOrNull() ?: return false
        settings.restore(values); return true
    }

    /** The settings in [text], or null when it is not a backup made by this app. */
    fun decode(text: String): Map<String, Any>? {
        val lines = text.lines()
        if (lines.firstOrNull()?.trim() != HEADER) return null
        val out = LinkedHashMap<String, Any>()
        for (line in lines.drop(1)) {
            if (line.isBlank()) continue
            val f = line.split('\t')
            if (f.size != 3) return null
            val key = URLDecoder.decode(f[1], "UTF-8"); val value = URLDecoder.decode(f[2], "UTF-8")
            out[key] = when (f[0]) { "b" -> value.toBooleanStrictOrNull() ?: return null; "s" -> value; else -> return null }
        }
        return out
    }
}

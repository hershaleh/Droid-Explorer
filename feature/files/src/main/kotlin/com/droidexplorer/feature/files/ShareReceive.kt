package com.droidexplorer.feature.files

import java.io.File
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One thing another app shared with us: a file stream, or plain text. */
class Incoming(val name: String, val open: () -> InputStream?)

data class ShareResult(val saved: List<String>, val failed: List<String>)

/** Saving what other apps share into a folder. Never overwrites: a taken name becomes "name (1).ext". */
object ShareReceive {
    const val KEY_DEST = "shareDest"

    fun cleanName(raw: String): String {
        val s = raw.substringAfterLast('/').replace(Regex("[\\\\:*?\"<>|\\u0000-\\u001f]"), "_").trim().trimStart('.')
        return s.ifEmpty { "shared" }.take(150)
    }

    fun uniqueFile(dir: File, name: String): File {
        val n = cleanName(name)
        var f = File(dir, n); if (!f.exists()) return f
        val base = n.substringBeforeLast('.', n); val ext = if (n.contains('.')) "." + n.substringAfterLast('.') else ""
        var i = 1
        while (true) { f = File(dir, "$base ($i)$ext"); if (!f.exists()) return f; i++ }
    }

    fun textItem(text: String, now: Long = System.currentTimeMillis()) =
        Incoming("Shared text " + SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date(now)) + ".txt") { text.byteInputStream() }

    /** Why saving into [dest] is refused, or null. */
    fun refusal(dest: File): String? = when {
        dest.path.isBlank() -> "no-target"
        SystemLocations.isSystemPath(dest.path) -> "system"
        dest.exists() && !dest.isDirectory -> "no-target"
        else -> null
    }

    fun save(items: List<Incoming>, dest: File): ShareResult {
        dest.mkdirs()
        val ok = ArrayList<String>(); val bad = ArrayList<String>()
        for (it in items) {
            val f = uniqueFile(dest, it.name)
            try {
                val input = it.open() ?: throw java.io.IOException("open")
                input.use { s -> f.outputStream().use { o -> s.copyTo(o) } }
                ok += f.path
            } catch (e: Exception) { f.delete(); bad += it.name }
        }
        return ShareResult(ok, bad)
    }
}

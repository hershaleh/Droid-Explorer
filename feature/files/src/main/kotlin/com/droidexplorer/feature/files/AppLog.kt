package com.droidexplorer.feature.files

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** One line of the local error history. */
data class LogEntry(val time: String, val level: String, val tag: String, val message: String)

/**
 * The app's own error history. It stays on the device in one small file; nothing is ever sent anywhere by itself.
 * The file is cut down to its newer half when it grows past [MAX_BYTES].
 */
object AppLog {
    const val MAX_BYTES = 256 * 1024
    @Volatile var file: File? = null
    private val lock = Any()

    private fun stamp() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date())

    /** Messages are kept on one line each; a stack trace follows as indented lines. */
    fun log(level: String, tag: String, message: String, error: Throwable? = null) {
        val f = file ?: return
        synchronized(lock) {
            try {
                f.parentFile?.mkdirs()
                val text = buildString {
                    append(stamp()).append('\t').append(level).append('\t').append(tag).append('\t').append(message.replace('\n', ' ').replace('\t', ' ')).append('\n')
                    if (error != null) android.util.Log.getStackTraceString(error).lines().take(25).forEach { if (it.isNotBlank()) append("    ").append(it.trim()).append('\n') }
                }
                f.appendText(text)
                if (f.length() > MAX_BYTES) {
                    val all = f.readText()
                    val cut = all.indexOf('\n', all.length / 2).let { if (it < 0) all.length / 2 else it + 1 }
                    f.writeText(all.substring(cut))
                }
            } catch (_: java.io.IOException) { }
        }
    }

    fun error(tag: String, message: String, error: Throwable? = null) = log("E", tag, message, error)
    fun warn(tag: String, message: String) = log("W", tag, message)

    /** Newest first. Continuation (stack) lines belong to the entry above them. */
    fun read(limit: Int = 200): List<LogEntry> {
        val f = file?.takeIf { it.isFile } ?: return emptyList()
        val out = ArrayList<LogEntry>()
        synchronized(lock) {
            for (line in f.readLines()) {
                val p = line.split('\t')
                if (p.size >= 4 && !line.startsWith(" ")) out += LogEntry(p[0], p[1], p[2], p.subList(3, p.size).joinToString(" "))
            }
        }
        return out.asReversed().take(limit)
    }

    fun rawText(): String = file?.takeIf { it.isFile }?.let { synchronized(lock) { it.readText() } }.orEmpty()

    /** The log text keeping only entries stamped at or after [sinceMillis]; stack lines follow their entry. 0 keeps everything. */
    fun since(text: String, sinceMillis: Long): String {
        if (sinceMillis <= 0) return text
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        var keep = true
        return text.lineSequence().filter { line ->
            if (line.isNotEmpty() && !line.startsWith(" ")) {
                keep = runCatching { fmt.parse(line.substringBefore('\t'))!!.time >= sinceMillis }.getOrDefault(true)
            }
            keep && line.isNotEmpty()
        }.joinToString("\n", postfix = "\n").let { if (it == "\n") "" else it }
    }

    fun clear() { synchronized(lock) { file?.delete() } }

    /** Records an unexpected crash, then lets the previous handler (Android's own) carry on. */
    fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        if (previous is CrashHandler) return
        Thread.setDefaultUncaughtExceptionHandler(CrashHandler(previous))
    }

    private class CrashHandler(private val previous: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(t: Thread, e: Throwable) {
            error("crash", "${e.javaClass.name}: ${e.message}", e)
            previous?.uncaughtException(t, e)
        }
    }
}

/** Removes what could identify a person or open an account from text that is about to be shared. */
object Redactor {
    private val rules = listOf(
        Regex("(?i)(password|passwd|pwd|token|secret|api[_-]?key)\\s*[=:]\\s*\\S+") to "$1=[hidden]",
        Regex("(?i)([a-z][a-z0-9+.-]*://)[^/\\s:@]+:[^/\\s@]+@") to "$1[hidden]@",
        Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}") to "[email]",
        Regex("\\b(?:\\d{1,3}\\.){3}\\d{1,3}\\b") to "[ip]",
        Regex("(?i)\\b(?:[0-9a-f]{2}:){5}[0-9a-f]{2}\\b") to "[mac]",
    )

    fun redact(text: String): String = rules.fold(text) { acc, (re, to) -> re.replace(acc, to) }
}

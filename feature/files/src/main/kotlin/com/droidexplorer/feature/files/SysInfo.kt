package com.droidexplorer.feature.files

import java.io.File

/** Memory and uptime read from /proc, for the terminal's `free` and `uptime`. */
object SysInfo {
    /** Lines like "MemTotal:  3921756 kB" → total / used / available. Null when the text has no memory data. */
    fun memory(meminfo: String): List<String>? {
        val kb = meminfo.lineSequence().mapNotNull { l ->
            val m = Regex("(\\w+):\\s+(\\d+) kB").find(l) ?: return@mapNotNull null
            m.groupValues[1] to m.groupValues[2].toLong() * 1024
        }.toMap()
        val total = kb["MemTotal"] ?: return null
        val avail = kb["MemAvailable"] ?: kb["MemFree"] ?: return null
        val swapTotal = kb["SwapTotal"] ?: 0
        val swapFree = kb["SwapFree"] ?: 0
        return listOf(
            "memory  total ${formatBytes(total)}  used ${formatBytes(total - avail)}  available ${formatBytes(avail)}",
            "swap    total ${formatBytes(swapTotal)}  used ${formatBytes(swapTotal - swapFree)}",
        )
    }

    /** "12345.67 8910.11" → "up 3 h 25 min". Null when unreadable. */
    fun uptime(text: String): String? {
        val secs = text.trim().substringBefore(' ').toDoubleOrNull()?.toLong() ?: return null
        val d = secs / 86400; val h = secs % 86400 / 3600; val m = secs % 3600 / 60
        return "up " + (if (d > 0) "$d d " else "") + (if (d > 0 || h > 0) "$h h " else "") + "$m min"
    }

    fun readMemory(): List<String>? = runCatching { memory(File("/proc/meminfo").readText()) }.getOrNull()
    fun readUptime(): String? = runCatching { uptime(File("/proc/uptime").readText()) }.getOrNull()
}

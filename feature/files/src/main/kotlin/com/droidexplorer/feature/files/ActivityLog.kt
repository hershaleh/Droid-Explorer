package com.droidexplorer.feature.files

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import java.net.URLDecoder
import java.net.URLEncoder

/** How an operation ended. [RUNNING] is shown while it works; one still running at the next start was [INTERRUPTED]. */
object ActivityStatus {
    const val RUNNING = "running"
    const val DONE = "done"
    const val PARTIAL = "partial"
    const val FAILED = "failed"
    const val CANCELLED = "cancelled"
    const val INTERRUPTED = "interrupted"
}

/** One operation or notice in the activity center. [kind] is e.g. "copy", "move", "compress", "extract". */
data class ActivityEntry(
    val id: String, val time: Long, val kind: String, val status: String,
    val title: String, val detail: String, val read: Boolean,
)

/**
 * The activity center's memory: operations that ran, how they ended and why, newest first, kept between runs
 * (at most [limit]). Finished entries start unread and count in the badge until the person has looked.
 */
class ActivityLog(private val settings: ExplorerSettings, private val limit: Int = 100, private val clock: () -> Long = System::currentTimeMillis) {
    /** Changes on every update, so screens that read the log redraw. */
    var version by mutableIntStateOf(0); private set
    private var counter = 0

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun dec(s: String) = URLDecoder.decode(s, "UTF-8")

    private fun load(): List<ActivityEntry> = settings.list("activity").mapNotNull { line ->
        val f = line.split('|')
        if (f.size != 7) return@mapNotNull null
        val t = f[1].toLongOrNull() ?: return@mapNotNull null
        ActivityEntry(dec(f[0]), t, dec(f[2]), dec(f[3]), dec(f[4]), dec(f[5]), f[6] == "1")
    }

    private fun save(list: List<ActivityEntry>) {
        settings.putList("activity", list.take(limit).map { "${enc(it.id)}|${it.time}|${enc(it.kind)}|${enc(it.status)}|${enc(it.title)}|${enc(it.detail)}|${if (it.read) 1 else 0}" })
        version++
    }

    fun entries(): List<ActivityEntry> { version; return load() }
    fun unread(): Int { version; return load().count { !it.read && it.status != ActivityStatus.RUNNING } }
    fun running(): Int { version; return load().count { it.status == ActivityStatus.RUNNING } }

    fun begin(kind: String, title: String): String {
        val id = "${clock()}-${counter++}"
        save(listOf(ActivityEntry(id, clock(), kind, ActivityStatus.RUNNING, title, "", true)) + load())
        return id
    }

    fun finish(id: String, status: String, detail: String = "") {
        save(load().map { if (it.id == id) it.copy(status = status, detail = detail, read = false) else it })
    }

    /** A notice that is not an operation (for example an error that was shown). */
    fun note(kind: String, status: String, title: String, detail: String = "") {
        save(listOf(ActivityEntry("${clock()}-${counter++}", clock(), kind, status, title, detail, false)) + load())
    }

    fun markAllRead() { save(load().map { it.copy(read = true) }) }
    fun clear() { save(emptyList()) }

    /** At start: whatever was still running when the app stopped did not finish. */
    fun recoverInterrupted() {
        val list = load()
        if (list.any { it.status == ActivityStatus.RUNNING }) save(list.map { if (it.status == ActivityStatus.RUNNING) it.copy(status = ActivityStatus.INTERRUPTED, read = false) else it })
    }
}

/** Which entries the activity center shows. */
enum class ActivityFilter {
    ALL, PROBLEMS, UNREAD;
    fun apply(list: List<ActivityEntry>): List<ActivityEntry> = when (this) {
        ALL -> list
        PROBLEMS -> list.filter { it.status == ActivityStatus.FAILED || it.status == ActivityStatus.PARTIAL || it.status == ActivityStatus.INTERRUPTED }
        UNREAD -> list.filter { !it.read }
    }
}

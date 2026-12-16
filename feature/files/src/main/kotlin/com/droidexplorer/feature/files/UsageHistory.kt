package com.droidexplorer.feature.files

import java.net.URLDecoder
import java.net.URLEncoder

/** What a scan found at one moment: the total and the biggest direct children. */
data class UsageSnapshot(val root: String, val millis: Long, val totalBytes: Long, val children: Map<String, Long>)

/** How a folder changed between two scans. [changes] are (name, change in bytes, -1 for "new"/"gone" flags in [added]/[removed]). */
data class UsageChange(val totalDelta: Long, val changes: List<Pair<String, Long>>, val added: List<String>, val removed: List<String>)

/** Remembers earlier scans of a folder on this phone (a few per folder, small) so growth can be shown. Can be switched off. */
class UsageHistory(private val settings: ExplorerSettings) {
    var enabled: Boolean
        get() = !settings.bool(OFF_KEY, false)
        set(v) = settings.putBool(OFF_KEY, !v)

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun dec(s: String) = URLDecoder.decode(s, "UTF-8")

    private fun all(): List<UsageSnapshot> = settings.list(KEY).mapNotNull { line ->
        val p = line.split('\t'); if (p.size < 4) return@mapNotNull null
        val kids = p[3].split(',').filter { it.contains('|') }.associate { dec(it.substringBeforeLast('|')) to (it.substringAfterLast('|').toLongOrNull() ?: 0L) }
        val t = p[2].toLongOrNull() ?: return@mapNotNull null; val m = p[1].toLongOrNull() ?: return@mapNotNull null
        UsageSnapshot(dec(p[0]), m, t, kids)
    }

    /** Earlier scans of [root], newest first. */
    fun of(root: String): List<UsageSnapshot> = all().filter { it.root == root }.sortedByDescending { it.millis }

    /** Keeps [snap] (its 40 biggest children) and drops the oldest scans of that folder beyond [KEEP]. No-op when switched off. */
    fun record(snap: UsageSnapshot) {
        if (!enabled) return
        val top = snap.children.entries.sortedByDescending { it.value }.take(40).associate { it.key to it.value }
        val mine = (listOf(snap.copy(children = top)) + of(snap.root)).take(KEEP)
        val others = all().filter { it.root != snap.root }
        val lines = (others + mine).map { s -> listOf(enc(s.root), s.millis, s.totalBytes, s.children.entries.joinToString(",") { enc(it.key) + "|" + it.value }).joinToString("\t") }
        settings.putList(KEY, lines.takeLast(MAX_LINES))
    }

    fun clear(root: String? = null) {
        if (root == null) settings.putList(KEY, emptyList()) else settings.putList(KEY, all().filter { it.root != root }.map { s -> listOf(enc(s.root), s.millis, s.totalBytes, s.children.entries.joinToString(",") { enc(it.key) + "|" + it.value }).joinToString("\t") })
    }

    companion object {
        const val KEY = "usageHistory"
        const val OFF_KEY = "usageHistoryOff"
        const val KEEP = 12
        const val MAX_LINES = 120

        /** True when a folder grew a lot since the earlier scan: by 1 GB or more, or by 100 MB and a quarter of its old size. */
        fun grewFast(oldTotal: Long, newTotal: Long): Boolean {
            val d = newTotal - oldTotal
            return d >= 1_073_741_824L || (d >= 104_857_600L && d * 4 >= oldTotal)
        }

        /** What grew, shrank, appeared or vanished between [old] and [new]; changes are biggest first, tiny ones (under 1 MB) left out. */
        fun compare(old: UsageSnapshot, new: UsageSnapshot, minBytes: Long = 1_048_576): UsageChange {
            val names = old.children.keys + new.children.keys
            val deltas = names.map { n -> n to (new.children[n] ?: 0L) - (old.children[n] ?: 0L) }
                .filter { Math.abs(it.second) >= minBytes }.sortedByDescending { Math.abs(it.second) }
            val added = new.children.keys.filter { it !in old.children && (new.children[it] ?: 0) >= minBytes }.sorted()
            val removed = old.children.keys.filter { it !in new.children && (old.children[it] ?: 0) >= minBytes }.sorted()
            return UsageChange(new.totalBytes - old.totalBytes, deltas, added, removed)
        }
    }
}

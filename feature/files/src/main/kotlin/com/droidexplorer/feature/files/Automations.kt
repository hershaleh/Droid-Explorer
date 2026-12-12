package com.droidexplorer.feature.files

import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder

enum class AutoAction { MOVE, COPY, TAG }

/** "When a file in [source] fits all the conditions, do [action]". Looks only at files directly in the folder, never inside sub-folders. */
data class AutoRule(
    val id: String, val name: String, val enabled: Boolean,
    val source: String,
    /** Extensions separated by commas or spaces ("jpg, png"); empty = any. */
    val extensions: String = "",
    val nameContains: String = "",
    val minKb: Long = 0,
    val olderDays: Int = 0,
    val action: AutoAction = AutoAction.MOVE,
    /** Folder for move/copy. */
    val target: String = "",
    /** Label for the tag action. */
    val tag: String = "",
) {
    val hasCondition get() = extensions.isNotBlank() || nameContains.isNotBlank() || minKb > 0 || olderDays > 0
}

data class AutoStep(val from: String, val to: String?)
data class AutoResult(val done: Int, val failed: Int, val firstError: String?)

/** The saved rules (read afresh on every call) and the engine that finds and does what a rule says. */
class AutomationStore(private val settings: ExplorerSettings) {
    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    private fun dec(s: String) = URLDecoder.decode(s, "UTF-8")

    fun all(): List<AutoRule> = settings.list(KEY).mapNotNull { line ->
        val f = line.split('|'); if (f.size != 11) return@mapNotNull null
        AutoRule(dec(f[0]), dec(f[1]), f[2] == "1", dec(f[3]), dec(f[4]), dec(f[5]), f[6].toLongOrNull() ?: 0, f[7].toIntOrNull() ?: 0,
            runCatching { AutoAction.valueOf(f[8]) }.getOrDefault(AutoAction.MOVE), dec(f[9]), dec(f[10]))
    }
    private fun save(l: List<AutoRule>) = settings.putList(KEY, l.map { "${enc(it.id)}|${enc(it.name)}|${if (it.enabled) 1 else 0}|${enc(it.source)}|${enc(it.extensions)}|${enc(it.nameContains)}|${it.minKb}|${it.olderDays}|${it.action}|${enc(it.target)}|${enc(it.tag)}" })
    fun get(id: String) = all().firstOrNull { it.id == id }
    fun put(r: AutoRule) { val l = all(); save(if (l.any { it.id == r.id }) l.map { if (it.id == r.id) r else it } else l + r) }
    fun remove(id: String) = save(all().filter { it.id != id })
    fun newId(now: Long = System.currentTimeMillis()) = "r$now"

    companion object {
        const val KEY = "automations"

        /** Ready-made starting points; the folders are [downloads] and [pictures]. */
        fun templates(downloads: String, pictures: String, now: Long = System.currentTimeMillis()): List<AutoRule> = listOf(
            AutoRule("r$now", "photos", true, downloads, "jpg, jpeg, png, webp, heic", target = "$pictures/From Downloads"),
            AutoRule("r${now + 1}", "installers", true, downloads, "apk, apks, xapk", target = "$downloads/Installers"),
            AutoRule("r${now + 2}", "old", true, downloads, olderDays = 90, target = "$downloads/Old"),
        )

        /** Why [rule] must not run, or null when it is safe. */
        fun refusal(rule: AutoRule): String? = when {
            !rule.hasCondition -> "no-condition"
            !File(rule.source).isDirectory -> "no-source"
            rule.action != AutoAction.TAG && rule.target.isBlank() -> "no-target"
            rule.action == AutoAction.TAG && TagStore(InMemorySettings()).clean(rule.tag).isEmpty() -> "no-tag"
            rule.action != AutoAction.TAG && File(rule.target).canonicalPath == File(rule.source).canonicalPath -> "same-folder"
            rule.action != AutoAction.TAG && (SystemLocations.isSystemPath(rule.target) || SystemLocations.isSystemPath(rule.source)) -> "system"
            else -> null
        }

        private fun exts(s: String) = s.split(',', ' ', ';').map { it.trim().trimStart('.').lowercase() }.filter { it.isNotEmpty() }.toSet()

        fun matches(rule: AutoRule, f: File, now: Long): Boolean {
            if (!f.isFile) return false
            val e = exts(rule.extensions)
            if (e.isNotEmpty() && f.name.substringAfterLast('.', "").lowercase() !in e) return false
            if (rule.nameContains.isNotBlank() && !f.name.contains(rule.nameContains.trim(), ignoreCase = true)) return false
            if (rule.minKb > 0 && f.length() < rule.minKb * 1024) return false
            if (rule.olderDays > 0 && f.lastModified() > now - rule.olderDays * 86_400_000L) return false
            return true
        }

        /** What [rule] would do right now, without doing it. Empty when the rule is not safe to run. */
        fun plan(rule: AutoRule, now: Long = System.currentTimeMillis()): List<AutoStep> {
            if (refusal(rule) != null) return emptyList()
            val files = File(rule.source).listFiles()?.filter { matches(rule, it, now) }?.sortedBy { it.name.lowercase() }.orEmpty()
            return files.map { AutoStep(it.path, if (rule.action == AutoAction.TAG) null else free(File(rule.target), it.name).path) }
        }

        /** A name in [dir] that does not exist yet: "a.txt", "a (2).txt", ... Nothing is ever overwritten. */
        fun free(dir: File, name: String): File {
            var f = File(dir, name); var n = 2
            val base = name.substringBeforeLast('.', name); val ext = name.substringAfterLast('.', "").let { if (it.isEmpty() || it == name) "" else ".$it" }
            while (f.exists()) { f = File(dir, "$base ($n)$ext"); n++ }
            return f
        }

        /** Does the plan. A copy or move is checked by size before the original goes; errors are counted, never thrown. */
        fun run(rule: AutoRule, tags: TagStore?, now: Long = System.currentTimeMillis()): AutoResult {
            refusal(rule)?.let { return AutoResult(0, 0, it) }
            var done = 0; var failed = 0; var first: String? = null
            if (rule.action != AutoAction.TAG) File(rule.target).mkdirs()
            for (step in plan(rule, now)) {
                try {
                    val src = File(step.from)
                    when (rule.action) {
                        AutoAction.TAG -> if (tags?.add(listOf(src.path), rule.tag) != true) error("tag")
                        AutoAction.COPY -> { val dst = free(File(rule.target), src.name); src.copyTo(dst); check(dst.length() == src.length()) { "size" } }
                        AutoAction.MOVE -> {
                            val dst = free(File(rule.target), src.name)
                            if (!src.renameTo(dst)) { src.copyTo(dst); check(dst.length() == src.length()) { "size" }; check(src.delete()) { "delete" } }
                            tags?.moved(src.path, dst.path)
                        }
                    }
                    done++
                } catch (e: Exception) { failed++; if (first == null) first = e.message ?: e.javaClass.simpleName }
            }
            return AutoResult(done, failed, first)
        }
    }
}

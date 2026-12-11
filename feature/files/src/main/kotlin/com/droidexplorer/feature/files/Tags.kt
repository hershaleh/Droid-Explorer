package com.droidexplorer.feature.files

/** Labels the user puts on files and folders (saved in the settings as "path<TAB>label,label" lines). */
class TagStore(private val settings: ExplorerSettings) {
    private val map = LinkedHashMap<String, MutableSet<String>>()

    init {
        settings.list(KEY).forEach { line ->
            val p = line.substringBefore('\t', ""); val t = line.substringAfter('\t', "")
            if (p.isNotEmpty() && t.isNotEmpty()) map[p] = t.split(',').filter { it.isNotBlank() }.toCollection(LinkedHashSet())
        }
    }

    private fun save() = settings.putList(KEY, map.filterValues { it.isNotEmpty() }.map { (p, t) -> p + "\t" + t.joinToString(",") })

    /** A label without commas, tabs or line breaks, at most 30 characters; empty when nothing usable is left. */
    fun clean(label: String) = label.replace(Regex("[,\\t\\r\\n]"), " ").replace(Regex(" +"), " ").trim().take(30).trim()

    fun tagsOf(path: String): List<String> = map[path]?.toList().orEmpty()
    fun add(paths: Collection<String>, label: String): Boolean {
        val l = clean(label); if (l.isEmpty()) return false
        paths.forEach { p -> if (map.getOrPut(p) { LinkedHashSet() }.none { it.equals(l, true) }) map[p]!!.add(l) }
        save(); return true
    }
    fun remove(paths: Collection<String>, label: String) {
        paths.forEach { p -> map[p]?.removeAll { it.equals(label, true) }; if (map[p]?.isEmpty() == true) map.remove(p) }
        save()
    }
    /** Every label with the number of items carrying it, most used first. */
    fun all(): List<Pair<String, Int>> = map.values.flatten().groupingBy { it.lowercase() }.eachCount().map { (k, n) -> (map.values.flatten().first { it.lowercase() == k }) to n }.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.lowercase() })
    fun pathsWith(label: String): List<String> = map.filterValues { s -> s.any { it.equals(label, true) } }.keys.sorted()
    /** A moved or renamed item keeps its labels. */
    fun moved(from: String, to: String) {
        val keys = map.keys.filter { it == from || it.startsWith("$from/") }
        if (keys.isEmpty()) return
        keys.forEach { k -> map.remove(k)?.let { map[to + k.removePrefix(from)] = it } }
        save()
    }
    /** Drops labels of items that no longer exist. Returns how many items were dropped. */
    fun forgetMissing(exists: (String) -> Boolean): Int {
        val gone = map.keys.filterNot(exists); gone.forEach { map.remove(it) }
        if (gone.isNotEmpty()) save(); return gone.size
    }

    companion object { const val KEY = "tags" }
}

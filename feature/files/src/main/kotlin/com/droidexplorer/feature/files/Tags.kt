package com.droidexplorer.feature.files

/** Labels the user puts on files and folders (saved in the settings as "path<TAB>label,label" lines). */
class TagStore(private val settings: ExplorerSettings) {
    private fun load(): LinkedHashMap<String, MutableSet<String>> {
        val map = LinkedHashMap<String, MutableSet<String>>()
        settings.list(KEY).forEach { line ->
            val p = line.substringBefore('\t', ""); val t = line.substringAfter('\t', "")
            if (p.isNotEmpty() && t.isNotEmpty()) map[p] = t.split(',').filter { it.isNotBlank() }.toCollection(LinkedHashSet())
        }
        return map
    }

    private fun save(map: Map<String, Set<String>>) = settings.putList(KEY, map.filterValues { it.isNotEmpty() }.map { (p, t) -> p + "\t" + t.joinToString(",") })

    /** A label without commas, tabs or line breaks, at most 30 characters; empty when nothing usable is left. */
    fun clean(label: String) = label.replace(Regex("[,\\t\\r\\n]"), " ").replace(Regex(" +"), " ").trim().take(30).trim()

    fun tagsOf(path: String): List<String> = load()[path]?.toList().orEmpty()
    /** Every labelled item with its labels, read once; use it when many items are checked in a row (a search). */
    fun snapshot(): Map<String, List<String>> = load().mapValues { it.value.toList() }
    fun add(paths: Collection<String>, label: String): Boolean {
        val l = clean(label); if (l.isEmpty()) return false
        val map = load()
        paths.forEach { p -> if (map.getOrPut(p) { LinkedHashSet() }.none { it.equals(l, true) }) map[p]!!.add(l) }
        save(map); return true
    }
    fun remove(paths: Collection<String>, label: String) {
        val map = load()
        paths.forEach { p -> map[p]?.removeAll { it.equals(label, true) }; if (map[p]?.isEmpty() == true) map.remove(p) }
        save(map)
    }
    /** Every label with the number of items carrying it, most used first. */
    fun all(): List<Pair<String, Int>> = load().values.flatten().groupingBy { it.lowercase() }.eachCount().map { (k, n) -> (load().values.flatten().first { it.lowercase() == k }) to n }.sortedWith(compareByDescending<Pair<String, Int>> { it.second }.thenBy { it.first.lowercase() })
    fun pathsWith(label: String): List<String> = load().filterValues { s -> s.any { it.equals(label, true) } }.keys.sorted()
    /** A moved or renamed item keeps its labels. */
    fun moved(from: String, to: String) {
        val map = load()
        val keys = map.keys.filter { it == from || it.startsWith("$from/") }
        if (keys.isEmpty()) return
        keys.forEach { k -> map.remove(k)?.let { map[to + k.removePrefix(from)] = it } }
        save(map)
    }
    /** Drops labels of items that no longer exist. Returns how many items were dropped. */
    fun forgetMissing(exists: (String) -> Boolean): Int {
        val map = load()
        val gone = map.keys.filterNot(exists); gone.forEach { map.remove(it) }
        if (gone.isNotEmpty()) save(map); return gone.size
    }

    companion object { const val KEY = "tags" }
}

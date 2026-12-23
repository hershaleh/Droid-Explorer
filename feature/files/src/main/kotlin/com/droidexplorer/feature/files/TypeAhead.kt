package com.droidexplorer.feature.files

/** Type-to-select as in Windows: typing letters in the list jumps to the first item whose name starts with them. */
class TypeAhead(private val clock: () -> Long = System::currentTimeMillis, private val resetMs: Long = 1000) {
    private val buffer = StringBuilder()
    private var last = 0L

    /** Adds a typed character and returns the matching item, or null when nothing matches. */
    fun type(ch: Char, items: List<ExplorerItem>): ExplorerItem? {
        val now = clock()
        if (now - last > resetMs) buffer.clear()
        last = now
        buffer.append(ch)
        return find(items, buffer.toString())
    }

    companion object {
        fun find(items: List<ExplorerItem>, prefix: String): ExplorerItem? =
            items.firstOrNull { it.name.startsWith(prefix, ignoreCase = true) }
    }
}

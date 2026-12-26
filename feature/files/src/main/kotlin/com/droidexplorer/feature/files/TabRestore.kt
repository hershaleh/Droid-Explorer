package com.droidexplorer.feature.files

/** Remembers which folders the tabs showed, so they can be opened again at the next start (Folder Options > General). */
object TabRestore {
    const val ENABLED = "restoreTabs"
    private const val PATHS = "savedTabs"
    private const val INDEX = "savedTabIndex"

    fun enabled(s: ExplorerSettings) = s.bool(ENABLED, false)

    fun save(s: ExplorerSettings, paths: List<String>, selected: Int) {
        s.putList(PATHS, paths)
        s.putText(INDEX, selected.toString())
    }

    /** The saved tabs that can still be shown: [keep] decides per path (a folder that was deleted is skipped). */
    fun load(s: ExplorerSettings, keep: (String) -> Boolean): Pair<List<String>, Int> {
        val paths = s.list(PATHS).filter(keep)
        val index = (s.text(INDEX)?.toIntOrNull() ?: 0).coerceIn(0, maxOf(paths.lastIndex, 0))
        return paths to index
    }
}

package com.droidexplorer.feature.files

import com.droidexplorer.storage.api.SortKey
import com.droidexplorer.storage.api.SortOrder

/** The view a single folder remembers, like Windows remembering the view of each folder. */
data class FolderView(val viewMode: ViewMode, val sort: SortOrder)

/**
 * Remembers [FolderView]s per folder path, most recently used last, at most [limit] of them so the list
 * stays small on weak devices. Stored as plain lines in [ExplorerSettings]; a damaged line is skipped.
 */
class FolderViews(private val settings: ExplorerSettings, private val limit: Int = 300) {
    private val key = "folderViews"

    fun get(path: String): FolderView? = read().firstOrNull { it.first == path }?.second

    fun put(path: String, view: FolderView) {
        val all = read().filter { it.first != path } + (path to view)
        settings.putList(key, all.takeLast(limit).map { encode(it.first, it.second) })
    }

    private fun read(): List<Pair<String, FolderView>> = settings.list(key).mapNotNull { decode(it) }

    private fun encode(path: String, v: FolderView) = listOf(v.viewMode.name, v.sort.key.name, v.sort.ascending, path).joinToString("\t")

    private fun decode(line: String): Pair<String, FolderView>? {
        val p = line.split('\t', limit = 4)
        if (p.size != 4) return null
        val mode = runCatching { ViewMode.valueOf(p[0]) }.getOrNull() ?: return null
        val sortKey = runCatching { SortKey.valueOf(p[1]) }.getOrNull() ?: return null
        return p[3] to FolderView(mode, SortOrder(sortKey, p[2] == "true"))
    }
}

package com.droidexplorer.feature.files

/** The speed limit (KB per second, empty = none) and the number of simultaneous downloads, remembered between runs. */
object DownloadSettings {
    const val LIMIT_KEY = "dlLimitKb"
    const val PARALLEL_KEY = "dlParallel"
    const val MAX_PARALLEL = 5

    fun load(queue: DownloadQueue, settings: ExplorerSettings) {
        queue.limitBytesPerSec = (settings.text(LIMIT_KEY)?.toLongOrNull() ?: 0L).coerceAtLeast(0) * 1024
        queue.maxParallel = (settings.text(PARALLEL_KEY)?.toIntOrNull() ?: queue.maxParallel).coerceIn(1, MAX_PARALLEL)
    }

    fun applyLimit(queue: DownloadQueue, settings: ExplorerSettings?, kbText: String) {
        val kb = kbText.toLongOrNull()?.coerceAtLeast(0) ?: 0L
        queue.limitBytesPerSec = kb * 1024
        settings?.putText(LIMIT_KEY, if (kb > 0) kb.toString() else null)
    }

    /** A value outside 1..5 (or empty) leaves the current number as it is. */
    fun applyParallel(queue: DownloadQueue, settings: ExplorerSettings?, text: String) {
        val n = text.toIntOrNull()?.takeIf { it in 1..MAX_PARALLEL } ?: return
        queue.maxParallel = n
        settings?.putText(PARALLEL_KEY, n.toString())
    }
}

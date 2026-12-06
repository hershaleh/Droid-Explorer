package com.droidexplorer.feature.files

/** What a copy or move was doing when the app was stopped. */
data class JournalEntry(val sources: List<String>, val target: String, val move: Boolean)

/**
 * A note kept while a paste is running. A paste that ends normally, is cancelled or fails removes it; only a stop
 * in the middle (app killed, phone restarted, battery) leaves it behind, and the next start offers to continue.
 * The engine itself resumes half-copied files and the continue step skips files that already arrived whole.
 */
class TransferJournal(private val settings: ExplorerSettings) {
    fun begin(entry: JournalEntry) {
        settings.putList(KEY, listOf(if (entry.move) "move" else "copy", entry.target) + entry.sources)
    }

    fun clear() { settings.putList(KEY, emptyList()) }

    /** Returns the interrupted operation, if any, and forgets it. */
    fun take(): JournalEntry? {
        val raw = settings.list(KEY)
        clear()
        if (raw.size < 3 || raw[0] !in setOf("copy", "move")) return null
        return JournalEntry(raw.drop(2), raw[1], raw[0] == "move")
    }

    private companion object { const val KEY = "transferJournal" }
}

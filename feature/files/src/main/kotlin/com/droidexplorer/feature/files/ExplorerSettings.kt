package com.droidexplorer.feature.files

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/** Where the file manager keeps the person's choices (view, sort, hidden items, favorites) between runs. */
interface ExplorerSettings {
    fun bool(key: String, default: Boolean): Boolean
    fun putBool(key: String, value: Boolean)
    fun text(key: String): String?
    fun putText(key: String, value: String?)
    fun list(key: String): List<String>
    fun putList(key: String, value: List<String>)
    /** Everything stored: booleans, and text (lists as lines). Used to back the settings up. */
    fun snapshot(): Map<String, Any>
    /** Writes back a [snapshot]; screens read their settings at start, so it applies on the next run. */
    fun restore(values: Map<String, Any>)
}

/** Settings that live only as long as the screen; used by tests and previews. */
class InMemorySettings : ExplorerSettings {
    private val map = mutableMapOf<String, Any?>()
    override fun bool(key: String, default: Boolean) = map[key] as? Boolean ?: default
    override fun putBool(key: String, value: Boolean) { map[key] = value }
    override fun text(key: String) = map[key] as? String
    override fun putText(key: String, value: String?) { map[key] = value }
    @Suppress("UNCHECKED_CAST")
    override fun list(key: String) = when (val v = map[key]) { is List<*> -> v as List<String>; is String -> v.split('\n').filter { it.isNotEmpty() }; else -> emptyList() }
    override fun putList(key: String, value: List<String>) { map[key] = value }
    override fun snapshot(): Map<String, Any> = map.mapNotNull { (k, v) -> when (v) { null -> null; is List<*> -> k to v.joinToString("\n"); else -> k to v } }.toMap()
    override fun restore(values: Map<String, Any>) { values.forEach { (k, v) -> map[k] = v } }
}

/** Settings stored in the app's private SharedPreferences. Lists are kept as lines (paths never contain a newline). */
class PrefsSettings(context: Context) : ExplorerSettings {
    private val prefs = context.applicationContext.getSharedPreferences("explorer", Context.MODE_PRIVATE)
    override fun bool(key: String, default: Boolean) = prefs.getBoolean(key, default)
    override fun putBool(key: String, value: Boolean) { prefs.edit().putBoolean(key, value).apply() }
    override fun text(key: String): String? = prefs.getString(key, null)
    override fun putText(key: String, value: String?) { prefs.edit().putString(key, value).apply() }
    override fun list(key: String): List<String> = prefs.getString(key, null)?.split('\n')?.filter { it.isNotEmpty() } ?: emptyList()
    override fun putList(key: String, value: List<String>) { prefs.edit().putString(key, value.joinToString("\n")).apply() }
    override fun snapshot(): Map<String, Any> = prefs.all.mapNotNull { (k, v) -> if (v is Boolean || v is String) k to v else null }.toMap()
    override fun restore(values: Map<String, Any>) {
        val e = prefs.edit()
        values.forEach { (k, v) -> when (v) { is Boolean -> e.putBoolean(k, v); is String -> e.putString(k, v) } }
        e.apply()
    }
}

/** Cut or copied items; shared by all tabs, as the Windows clipboard is. */
class ClipboardState {
    var paths by androidx.compose.runtime.mutableStateOf<List<String>>(emptyList())
    var isCut by androidx.compose.runtime.mutableStateOf(false)
}

/** An action the Undo command can reverse. [Deleted] holds recycle-bin entry ids; permanent deletes cannot be undone. */
sealed interface UndoOp {
    data class Renamed(val from: String, val to: String) : UndoOp
    /** Many renames at once: (old path, new path) pairs. */
    data class BulkRenamed(val pairs: List<Pair<String, String>>) : UndoOp
    data class CreatedFolder(val path: String) : UndoOp
    /** [sources] and [into] let Redo copy again; they are empty for older records. */
    data class Copied(val created: List<String>, val sources: List<String> = emptyList(), val into: String = "") : UndoOp
    data class Moved(val pairs: List<Pair<String, String>>) : UndoOp
    /** [paths] are where the items were, so Redo can move them to the bin again. */
    data class Deleted(val ids: List<String>, val paths: List<String> = emptyList()) : UndoOp
}

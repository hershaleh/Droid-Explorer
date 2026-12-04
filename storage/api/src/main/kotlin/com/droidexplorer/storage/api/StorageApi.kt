package com.droidexplorer.storage.api

import com.droidexplorer.core.capabilities.CapabilitySet

/** A file or folder as seen by the UI, independent of the underlying storage type. */
data class StorageItem(
    val path: String,
    val name: String,
    val isDirectory: Boolean,
    val sizeBytes: Long,
    val modifiedMillis: Long,
    val isHidden: Boolean,
)

enum class SortKey { NAME, MODIFIED, TYPE, SIZE }

data class SortOrder(val key: SortKey = SortKey.NAME, val ascending: Boolean = true)

class StorageException(message: String, cause: Throwable? = null) : Exception(message, cause)

/**
 * A storage backend. The UI asks [capabilities] and shows only the actions the provider declares.
 * Operations never overwrite silently: name collisions are resolved with [NameConflict].
 */
interface StorageProvider {
    val capabilities: CapabilitySet
    fun list(path: String, includeHidden: Boolean = false): List<StorageItem>
    fun createFolder(parent: String, name: String): StorageItem
    fun rename(path: String, newName: String): StorageItem
    fun copy(path: String, targetFolder: String): StorageItem
    fun move(path: String, targetFolder: String): StorageItem
    fun delete(path: String)

    /** True when [path] is somewhere nothing can be changed (for example inside an archive). */
    fun isReadOnly(path: String): Boolean = false

    /**
     * Copies or moves [sources] into [targetFolder] with progress, cancellation and Windows-style conflict
     * questions. Copying into the same folder never asks: it creates "name - עותק". Folders are merged.
     * Blocking: call from a background thread.
     */
    fun transfer(sources: List<String>, targetFolder: String, move: Boolean, listener: TransferListener): TransferResult
}

enum class ConflictChoice { REPLACE, SKIP, KEEP_BOTH }

/** [applyToAll] makes the same choice apply to every further conflict in this operation. */
/**
 * [skipIdentical]: from now on, silently skip conflicting files that have the same size and modification date
 * (the "Skip files with the same date and size" box of the Windows compare window).
 */
data class ConflictDecision(val choice: ConflictChoice, val applyToAll: Boolean = false, val skipIdentical: Boolean = false)

/** A file in the destination that has the same name as an incoming file. */
data class Conflict(val source: StorageItem, val existing: StorageItem, val totalItems: Int = 1)

data class TransferProgress(
    val currentName: String,
    val doneBytes: Long,
    val totalBytes: Long,
    val doneItems: Int,
    val totalItems: Int,
    val bytesPerSecond: Long,
)

enum class ErrorChoice { TRY_AGAIN, SKIP, CANCEL }

interface TransferListener {
    fun onProgress(progress: TransferProgress) {}

    /** Blocks until the user decides. Returning null cancels the whole operation. */
    fun onConflict(conflict: Conflict): ConflictDecision? = ConflictDecision(ConflictChoice.KEEP_BOTH)

    /**
     * Called when one item could not be copied. Blocks until the user decides, like Windows' Try again / Skip / Cancel.
     * Returning null (the default) stops the whole operation with the error, as before.
     */
    fun onError(item: StorageItem, message: String): ErrorChoice? = null

    fun isCancelled(): Boolean = false

    /** While true the transfer waits (the pause button of the progress window). */
    fun isPaused(): Boolean = false
}

/** [created] holds the new top-level paths in the destination (what to select afterwards). */
/**
 * Life of one copied file: PENDING -> COPYING (temporary file) -> COPIED (renamed into place) -> VERIFIED
 * (basic existence and size check passed). A move removes the source only after VERIFIED. This is not a checksum.
 */
enum class ItemState { PENDING, COPYING, COPIED, VERIFIED, FAILED }

data class ItemOutcome(val path: String, val state: ItemState)

data class TransferResult(
    val created: List<String>,
    val skipped: Int,
    val cancelled: Boolean,
    /** Final state of each file that reached at least the copy stage; folders are not listed. */
    val outcomes: List<ItemOutcome> = emptyList(),
)

/** Windows-style sorting: folders first, natural (numeric-aware) name order, case-insensitive. */
object Sorting {
    private val chunk = Regex("(\\d+)|(\\D+)")

    fun naturalKey(name: String): List<String> = chunk.findAll(name).map { it.value }.toList()

    fun compareKeys(ca: List<String>, cb: List<String>): Int {
        for (i in 0 until minOf(ca.size, cb.size)) {
            val x = ca[i]
            val y = cb[i]
            val r = if (x[0].isDigit() && y[0].isDigit()) {
                val nx = x.trimStart('0')
                val ny = y.trimStart('0')
                if (nx.length != ny.length) nx.length.compareTo(ny.length) else nx.compareTo(ny)
            } else {
                x.compareTo(y, ignoreCase = true)
            }
            if (r != 0) return r
        }
        return ca.size.compareTo(cb.size)
    }

    fun naturalCompare(a: String, b: String): Int = compareKeys(naturalKey(a), naturalKey(b))

    fun extension(name: String): String = name.substringAfterLast('.', "").lowercase()

    fun sort(items: List<StorageItem>, order: SortOrder): List<StorageItem> {
        // Keys are computed once per item, not once per comparison (large folders).
        val keys = HashMap<String, List<String>>(items.size * 2)
        items.forEach { keys[it.path] = naturalKey(it.name) }
        val byName = Comparator<StorageItem> { a, b -> compareKeys(keys.getValue(a.path), keys.getValue(b.path)) }
        val base: Comparator<StorageItem> = when (order.key) {
            SortKey.NAME -> byName
            SortKey.MODIFIED -> compareBy<StorageItem> { it.modifiedMillis }.then(byName)
            SortKey.SIZE -> compareBy<StorageItem> { it.sizeBytes }.then(byName)
            SortKey.TYPE -> Comparator<StorageItem> { a, b -> extension(a.name).compareTo(extension(b.name)) }.then(byName)
        }
        val directed = if (order.ascending) base else base.reversed()
        // Folders stay on top in both directions, as in Windows File Explorer.
        return items.sortedWith(compareByDescending<StorageItem> { it.isDirectory }.then(directed))
    }
}

/** Windows File Explorer name-collision rules. */
object NameConflict {
    /** Copy into the same folder: "a.txt" -> "a - עותק.txt", then "a - עותק (2).txt". */
    fun sameFolderCopyName(name: String, taken: (String) -> Boolean): String {
        val (stem, ext) = split(name)
        var candidate = "$stem - עותק$ext"
        var n = 2
        while (taken(candidate)) {
            candidate = "$stem - עותק ($n)$ext"
            n++
        }
        return candidate
    }

    /** Copy/move into another folder when the user chose "keep both": "a (1).txt", "a (2).txt". */
    fun keepBothName(name: String, taken: (String) -> Boolean): String {
        if (!taken(name)) return name
        val (stem, ext) = split(name)
        var n = 1
        while (taken("$stem ($n)$ext")) n++
        return "$stem ($n)$ext"
    }

    private fun split(name: String): Pair<String, String> {
        val dot = name.lastIndexOf('.')
        return if (dot <= 0) name to "" else name.substring(0, dot) to name.substring(dot)
    }
}

object NameRules {
    private val forbidden = charArrayOf('/', '\u0000')

    fun validate(name: String): String? = when {
        name.isBlank() -> "empty"
        name == "." || name == ".." -> "reserved"
        name.any { it in forbidden } -> "invalid-char"
        name.toByteArray().size > 255 -> "too-long"
        else -> null
    }
}

/** An item in the recycle bin. [item].path is where the item sits now (inside the bin); [originalPath] is where it was. */
data class TrashedItem(val id: String, val item: StorageItem, val originalPath: String, val deletedMillis: Long)

/**
 * A recycle bin. Only places that can really restore items support it ([supports]); elsewhere the UI says up front
 * that deleting is permanent and never offers a restore.
 */
interface RecycleBin {
    /** True when [path] can be moved to the bin (and so restored later). */
    fun supports(path: String): Boolean

    /** Moves [path] to the bin; returns the id of the new entry. Throws [StorageException] when it cannot. */
    fun moveToBin(path: String): String
    fun list(): List<TrashedItem>

    /** Puts the item back where it was; if that name is taken it gets a "(2)" style name. Returns the restored item. */
    fun restore(id: String): StorageItem
    fun deletePermanently(id: String)
    fun empty()
}

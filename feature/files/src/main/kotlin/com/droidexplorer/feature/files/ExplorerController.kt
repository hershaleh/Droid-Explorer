package com.droidexplorer.feature.files

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.droidexplorer.storage.api.Conflict
import com.droidexplorer.storage.api.ConflictChoice
import com.droidexplorer.storage.api.ConflictDecision
import com.droidexplorer.storage.api.RecycleBin
import com.droidexplorer.storage.api.SortKey
import com.droidexplorer.storage.api.SortOrder
import com.droidexplorer.storage.api.Sorting
import com.droidexplorer.storage.api.StorageItem
import com.droidexplorer.storage.api.StorageProvider
import com.droidexplorer.storage.api.TransferListener
import com.droidexplorer.storage.api.TrashedItem
import com.droidexplorer.storage.api.TransferResult
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Pure mapping helpers between storage items and rows (unit-tested without Android). */
object ItemMapping {
    fun kindOf(item: StorageItem): ItemKind {
        if (item.isDirectory) return ItemKind.Folder
        return when (Sorting.extension(item.name)) {
            "pdf" -> ItemKind.Pdf
            "zip", "rar", "7z", "tar", "gz", "tgz", "bz2", "xz", "tbz2", "txz" -> ItemKind.Zip
            "jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif", "svg", "tif", "tiff", "dng", "nef", "cr2", "cr3", "arw", "orf", "rw2", "raf", "srw", "pef" -> ItemKind.Image
            "mp3", "m4a", "wav", "flac", "ogg", "aac" -> ItemKind.Audio
            "mp4", "mkv", "avi", "mov", "webm", "3gp" -> ItemKind.Video
            "doc", "docx", "odt", "xls", "xlsx", "ppt", "pptx" -> ItemKind.Document
            "apk" -> ItemKind.Apk
            else -> ItemKind.Text
        }
    }

    /** Day/week/month boundaries computed once per listing, so grouping thousands of files stays cheap. */
    class GroupBounds(now: Long, firstDayOfWeek: Int = Calendar.SUNDAY) {
        private fun startOfDay(t: Long) = Calendar.getInstance().apply {
            timeInMillis = t
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }

        private val today = startOfDay(now)
        private val yesterday = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }.timeInMillis
        private val weekStart = (today.clone() as Calendar).apply {
            while (get(Calendar.DAY_OF_WEEK) != firstDayOfWeek) add(Calendar.DAY_OF_YEAR, -1)
        }
        private val lastWeekStart = (weekStart.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -7) }.timeInMillis
        private val monthStart = (today.clone() as Calendar).apply { set(Calendar.DAY_OF_MONTH, 1) }
        private val lastMonthStart = (monthStart.clone() as Calendar).apply { add(Calendar.MONTH, -1) }.timeInMillis
        private val yearStart = (today.clone() as Calendar).apply { set(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
        private val todayMs = today.timeInMillis
        private val weekMs = weekStart.timeInMillis
        private val monthMs = monthStart.timeInMillis

        fun groupOf(m: Long): DateGroup = when {
            m >= todayMs -> DateGroup.Today
            m >= yesterday -> DateGroup.Yesterday
            m >= weekMs -> DateGroup.EarlierThisWeek
            m >= lastWeekStart -> DateGroup.LastWeek
            m >= monthMs -> DateGroup.EarlierThisMonth
            m >= lastMonthStart -> DateGroup.LastMonth
            m >= yearStart -> DateGroup.EarlierThisYear
            else -> DateGroup.LongAgo
        }
    }

    fun groupOf(modifiedMillis: Long, now: Long, firstDayOfWeek: Int = Calendar.SUNDAY): DateGroup =
        GroupBounds(now, firstDayOfWeek).groupOf(modifiedMillis)

    fun format(modifiedMillis: Long): String =
        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.US).format(Date(modifiedMillis))

    fun toRow(item: StorageItem, now: Long, selected: Boolean): ExplorerItem =
        toRow(item, GroupBounds(now), selected)

    fun toRow(item: StorageItem, bounds: GroupBounds, selected: Boolean): ExplorerItem = ExplorerItem(
        name = item.name,
        kind = kindOf(item),
        modified = format(item.modifiedMillis),
        sizeKb = if (item.isDirectory) null else (item.sizeBytes + 1023) / 1024,
        group = bounds.groupOf(item.modifiedMillis),
        selected = selected,
        path = item.path,
        hidden = item.isHidden,
    )
}

/** A storage volume (internal storage, SD card, USB drive) shown under "This device". */
data class VolumeInfo(val label: String, val path: String, val removable: Boolean = false)

/** Virtual location listing all volumes, like "This PC" in Windows. */
const val THIS_DEVICE = "::this-device"
/** The virtual home screen: favorites, recent files, storage and tool shortcuts. */
const val HOME = "::home"

/** Virtual location listing the recycle bin. */
const val RECYCLE_BIN = "::recycle-bin"

/**
 * Navigation state of one Explorer tab: current folder, back/forward history, selection and sort.
 * Listing is done by the caller off the main thread via [load].
 */
class ExplorerController(
    private val provider: StorageProvider,
    val rootPath: String,
    startPath: String = rootPath,
    volumes: List<VolumeInfo> = listOf(VolumeInfo("", rootPath)),
    private val settings: ExplorerSettings = InMemorySettings(),
    private val sharedClipboard: ClipboardState = ClipboardState(),
    private val nameIndex: NameIndex? = null,
    private val bin: RecycleBin? = null,
) {
    private val deviceVolumes = volumes
    /** Saved network locations; each one behaves like a drive under "This device". */
    var networkVolumes by mutableStateOf<List<VolumeInfo>>(emptyList())
    val volumes: List<VolumeInfo> get() = deviceVolumes + networkVolumes

    // ---- Name index options (Folder Options > Search)
    /** The labels put on items; read fresh each time, so every tab and dialog sees the same ones. */
    private val tagStore get() = TagStore(settings)
    /** The labels as they are now, read once for a whole search; only when the search uses a `tag:` word. */
    private fun tagLookup(): (String) -> List<String> = if (query.contains("tag", true) || query.contains("תגית") || query.contains("label", true)) tagStore.snapshot().let { s -> { p -> s[p].orEmpty() } } else { _ -> emptyList() }
    var useIndex by mutableStateOf(settings.bool("useIndex", true)); private set
    fun changeUseIndex(value: Boolean) { useIndex = value; settings.putBool("useIndex", value) }
    private val index: NameIndex? get() = if (useIndex) nameIndex else null
    fun indexSize(): Long = nameIndex?.size() ?: 0
    fun indexCoverage(root: String = rootPath): IndexCoverage = nameIndex?.coverage(root) ?: IndexCoverage()
    fun clearIndex() { nameIndex?.clear() }
    fun clearRecentSearches() { recentSearches = emptyList(); settings.putList("recentSearches", recentSearches) }

    var currentPath by mutableStateOf(startPath); private set
    var items by mutableStateOf<List<StorageItem>>(emptyList()); private set
    var selection by mutableStateOf<Set<String>>(emptySet()); private set
    var error by mutableStateOf<String?>(null); private set
    /** Per-folder view and sort. A folder without its own entry uses the defaults (the older global settings). */
    private val folderViews = FolderViews(settings)
    private val defaultSort = SortOrder(
        runCatching { SortKey.valueOf(settings.text("sortKey").orEmpty()) }.getOrDefault(SortKey.NAME),
        settings.bool("sortAsc", true),
    )
    private val defaultViewMode = runCatching { ViewMode.valueOf(settings.text("viewMode").orEmpty()) }.getOrDefault(ViewMode.Details)
    var sort by mutableStateOf(folderViews.get(startPath)?.sort ?: defaultSort); private set
    var refreshTick by mutableStateOf(0); private set

    var clipboard: List<String>
        get() = sharedClipboard.paths
        private set(value) { sharedClipboard.paths = value }
    var clipboardIsCut: Boolean
        get() = sharedClipboard.isCut
        private set(value) { sharedClipboard.isCut = value }
    var revealPath by mutableStateOf<String?>(null); private set
    var viewMode by mutableStateOf(folderViews.get(startPath)?.viewMode ?: defaultViewMode); private set
    /** null = automatic: grouped by date in Downloads, ungrouped elsewhere, as in Windows. */
    var groupBy by mutableStateOf<GroupBy?>(runCatching { GroupBy.valueOf(settings.text("groupBy").orEmpty()) }.getOrNull()); private set
    var showHidden by mutableStateOf(settings.bool("showHidden", false)); private set
    /** Where a new window or tab opens: "internal" storage or "device" (the list of volumes), like Windows' "Open File Explorer to". */
    var startPage by mutableStateOf(settings.text("startPage") ?: "internal"); private set
    fun changeStartPage(value: String) { startPage = value; settings.putText("startPage", value) }
    /** True inside an archive: it can be browsed and copied from, but not changed. */
    val readOnlyHere: Boolean get() = currentPath == RECYCLE_BIN || currentPath == THIS_DEVICE || currentPath == HOME || SystemLocations.isSystemPath(currentPath) || provider.isReadOnly(currentPath)
    var showStatusBar by mutableStateOf(settings.bool("statusBar", true)); private set
    fun changeShowStatusBar(value: Boolean) { showStatusBar = value; settings.putBool("statusBar", value) }
    var query by mutableStateOf(""); private set
    /** The item whose name is being edited in place, as in Windows (F2 or right after New folder). */
    var renamingPath by mutableStateOf<String?>(null); private set

    private val back = ArrayDeque<String>()
    private val forward = ArrayDeque<String>()

    val canBack get() = back.isNotEmpty()
    val canForward get() = forward.isNotEmpty()
    val canUp get() = currentPath != THIS_DEVICE && currentPath != HOME && (isVolumeRoot(currentPath) || parentOf(currentPath) != null)

    /** The volume containing [path] (the most specific one), or null for the virtual "This device" page. */
    fun volumeFor(path: String): VolumeInfo? = volumes
        .filter { path == it.path || path.startsWith(it.path.trimEnd('/') + "/") }
        .maxByOrNull { it.path.length }

    private fun isVolumeRoot(path: String) = volumes.any { it.path.trimEnd('/') == path.trimEnd('/') }

    fun navigate(path: String) {
        query = ""
        if (path == currentPath) return
        noteFolder(path)
        back.addLast(currentPath)
        forward.clear()
        go(path)
    }

    /** Opens the folder that holds [path] (ending a search) and selects the item there. */
    fun showInFolder(path: String): Boolean {
        val parent = parentOf(path) ?: return false
        navigate(parent)
        selectAndReveal(listOf(path))
        return true
    }

    fun goBack() { back.removeLastOrNull()?.let { forward.addLast(currentPath); go(it) } }
    fun goForward() { forward.removeLastOrNull()?.let { back.addLast(currentPath); go(it) } }
    fun goUp() {
        when {
            !canUp -> Unit
            isVolumeRoot(currentPath) -> navigate(THIS_DEVICE)
            else -> parentOf(currentPath)?.let { navigate(it) }
        }
    }
    fun refresh() { refreshTick++ }

    fun toggleSelect(path: String) {
        selection = if (path in selection) selection - path else selection + path
    }

    fun changeSort(order: SortOrder) {
        sort = order
        folderViews.put(currentPath, FolderView(viewMode, order))
        items = Sorting.sort(items, order)
    }

    fun copySelection() { clipboard = selection.toList(); clipboardIsCut = false }
    fun cutSelection() { clipboard = selection.toList(); clipboardIsCut = true }

    /** Each operation returns null on success or the error message. Blocking: run off the main thread. */
    fun paste(): String? = attempt { pasteWith(object : TransferListener {}).getOrThrow() }

    /** Pastes the clipboard here with progress and conflict questions reported to [listener]. Blocking. */
    fun pasteWith(listener: TransferListener): Result<TransferResult> = runCatching {
        val sources = clipboard
        val moving = clipboardIsCut
        journal.begin(JournalEntry(sources, currentPath, moving))
        val result = try { provider.transfer(sources, currentPath, moving, listener) } finally { journal.clear() }
        if (result.created.isNotEmpty()) {
            if (!moving) recordUndo(UndoOp.Copied(result.created, sources, currentPath))
            else {
                // A moved item can be put back only if it kept its name; renamed ("keep both") ones are left alone.
                val pairs = result.created.mapNotNull { new ->
                    sources.firstOrNull { it.substringAfterLast('/') == new.substringAfterLast('/') }?.let { it to new }
                }
                if (pairs.isNotEmpty()) recordUndo(UndoOp.Moved(pairs))
            }
        }
        if (moving && !result.cancelled) clipboard = emptyList()
        result
    }

    val journal = TransferJournal(settings)

    /**
     * Continues an operation that was cut short: sources that are already gone (moved before the stop) are left out,
     * and a file that already arrived with the same size is skipped instead of asking.
     */
    fun resumeWith(entry: JournalEntry, listener: TransferListener): Result<TransferResult> = runCatching {
        val sources = entry.sources.filter { com.droidexplorer.storage.network.NetPath.isNet(it) || java.io.File(it).exists() }
        if (sources.isEmpty()) return@runCatching TransferResult(emptyList(), 0, false)
        val quietSkip = object : TransferListener by listener {
            override fun onConflict(conflict: Conflict): ConflictDecision? =
                if (!conflict.source.isDirectory && conflict.source.sizeBytes == conflict.existing.sizeBytes) ConflictDecision(ConflictChoice.SKIP)
                else listener.onConflict(conflict)
        }
        journal.begin(entry.copy(sources = sources))
        try { provider.transfer(sources, entry.target, entry.move, quietSkip) } finally { journal.clear() }
    }

    /** Select [paths] and scroll the first one into view once the listing has refreshed. */
    fun selectAndReveal(paths: List<String>) {
        selection = paths.toSet()
        revealPath = paths.firstOrNull()
    }

    fun revealed() { revealPath = null }

    fun startRename(path: String) { renamingPath = path }
    fun cancelRename() { renamingPath = null }

    fun createFolder(name: String): String? = attempt { provider.createFolder(currentPath, name) }

    fun renameSelected(newName: String): String? = attempt {
        val path = selection.singleOrNull() ?: error("Select exactly one item")
        val new = provider.rename(path, newName)
        runCatching { tagStore.moved(path, new.path) } // a renamed item keeps its labels
    }

    // ---- Recycle bin
    val inBin: Boolean get() = currentPath == RECYCLE_BIN
    private var binEntries: Map<String, TrashedItem> = emptyMap()

    /** True when deleting the selection can be undone from the bin (nothing selected inside the bin or an archive). */
    val canUseBin: Boolean
        get() = bin != null && !inBin && selection.isNotEmpty() && selection.all { bin.supports(it) }
    val hasBin: Boolean get() = bin != null
    fun originalFolderOf(path: String): String? = binEntries[path]?.originalPath?.substringBeforeLast('/')

    /** True when every one of [paths] can be moved to the recycle bin. */
    fun canBin(paths: List<String>): Boolean = bin != null && !inBin && paths.isNotEmpty() && paths.all { bin.supports(it) && !com.droidexplorer.storage.archive.Archives.isInside(it) }

    /** Moves the selection to the recycle bin, or deletes it for good when [permanent] or when no bin applies. */
    fun deleteSelected(permanent: Boolean = false): String? = deletePaths(selection.toList(), permanent)

    /** Like [deleteSelected] for any [paths] (used by the image viewer). */
    fun deletePaths(paths: List<String>, permanent: Boolean = false): String? = attempt {
        val b = bin
        if (inBin) {
            paths.forEach { path -> b?.deletePermanently(binEntries[path]?.id ?: error("Missing: $path")) }
        } else if (!permanent && canBin(paths) && b != null) {
            val ids = paths.map { b.moveToBin(it) }
            recordUndo(UndoOp.Deleted(ids, paths))
        } else {
            paths.forEach { provider.delete(it) }
        }
    }

    /** Puts the selected recycle-bin items back where they were. */
    fun restoreSelected(): String? = attempt {
        val b = bin ?: error("No recycle bin")
        selection.forEach { path -> b.restore(binEntries[path]?.id ?: error("Missing: $path")) }
    }

    fun emptyBin(): String? = attempt { bin?.empty() }

    /** "New folder", then "New folder (2)", "New folder (3)" as Windows does. */
    fun uniqueName(base: String): String {
        val taken = items.map { it.name }.toSet()
        if (base !in taken) return base
        var n = 2
        while ("$base ($n)" in taken) n++
        return "$base ($n)"
    }

    /** "base.ext", then "base (2).ext" and so on, until the name is free in this folder. */
    fun uniqueFileName(base: String, ext: String): String {
        val taken = items.map { it.name }.toSet()
        var name = "$base.$ext"; var n = 2
        while (name in taken) { name = "$base ($n).$ext"; n++ }
        return name
    }

    private fun attempt(block: () -> Unit): String? = try {
        block()
        null
    } catch (e: Exception) {
        e.message ?: "error"
    }

    fun clearSelection() { selection = emptySet() }

    fun selectAll() { selection = items.map { it.path }.toSet() }
    /** Paths in this folder that match [filter], written like a search (`*.jpg`, `kind:image`, `size:>10mb`). */
    fun matching(filter: String): List<String> {
        if (filter.isBlank()) return emptyList()
        val q = SearchQuery.parse(filter)
        return items.filter { q.matches(it) }.map { it.path }
    }
    /** Selects what matches [filter]: replaces the selection, or adds to it. Returns how many matched. */
    fun selectMatching(filter: String, add: Boolean): Int {
        val hits = matching(filter)
        selection = if (add) selection + hits else hits.toSet()
        return hits.size
    }
    fun invertSelection() { selection = items.map { it.path }.toSet() - selection }
    fun chooseViewMode(mode: ViewMode) { viewMode = mode; folderViews.put(currentPath, FolderView(mode, sort)) }
    fun chooseGroupBy(mode: GroupBy) { groupBy = mode; settings.putText("groupBy", mode.name) }
    fun changeShowHidden(value: Boolean) { showHidden = value; settings.putBool("showHidden", value) }

    /** Right-click or long-press on the column header: which Details columns are shown (Windows: Choose details). */
    var hiddenColumns by mutableStateOf(settings.text("hiddenCols").orEmpty().split(',').filter { it in OPTIONAL_COLUMNS }.toSet()); private set
    fun toggleColumn(id: String) {
        if (id !in OPTIONAL_COLUMNS) return
        hiddenColumns = if (id in hiddenColumns) hiddenColumns - id else hiddenColumns + id
        settings.putText("hiddenCols", hiddenColumns.sorted().joinToString(","))
    }

    /** View > Show > "Details pane" (wide screens only). */
    var showDetailsPane by mutableStateOf(settings.bool("detailsPane", false)); private set
    fun changeShowDetailsPane(value: Boolean) { showDetailsPane = value; settings.putBool("detailsPane", value) }

    /** View > Show > "Preview pane" (wide screens only). */
    var showPreviewPane by mutableStateOf(settings.bool("previewPane", false)); private set
    fun changeShowPreviewPane(value: Boolean) { showPreviewPane = value; settings.putBool("previewPane", value) }

    /** View > Show > "Item check boxes": a box on each row that selects it with one tap, as in Windows (and good for touch). */
    var showCheckboxes by mutableStateOf(settings.bool("checkboxes", false)); private set
    fun changeShowCheckboxes(value: Boolean) { showCheckboxes = value; settings.putBool("checkboxes", value) }

    /** Folder Options > View > "Hide extensions for known file types". */
    var hideExtensions by mutableStateOf(settings.bool("hideExt", false)); private set
    fun changeHideExtensions(value: Boolean) { hideExtensions = value; settings.putBool("hideExt", value) }

    /**
     * Renames many items as the preview showed. Names that would clash in the middle (a to b while b to c, or a swap)
     * go through temporary names first. If anything fails, what was already renamed is put back. Blocking.
     */
    private fun renameAll(moves: List<Pair<String, String>>) {
        val starting = moves.map { it.first }
        val needsTemp = moves.any { (from, name) -> from.substringBeforeLast('/') + "/" + name in starting }
        val current = starting.toMutableList()
        try {
            if (needsTemp) moves.forEachIndexed { i, _ -> current[i] = provider.rename(current[i], ".${current[i].substringAfterLast('/')}.bulk$i").path }
            moves.forEachIndexed { i, m -> current[i] = provider.rename(current[i], m.second).path }
        } catch (e: Exception) {
            for (i in moves.indices.reversed()) if (current[i] != starting[i]) runCatching { provider.rename(current[i], starting[i].substringAfterLast('/')) }
            throw e
        }
    }

    /** Applies a preview made by [BulkRename.plan]. Returns an error message or null; one Undo reverses the whole batch. */
    fun bulkRename(plans: List<RenamePlan>): String? {
        val todo = plans.filter { it.status == PlanStatus.OK }
        if (todo.isEmpty()) return null
        val error = attempt { renameAll(todo.map { it.item.path to it.newName }) }
        if (error == null) {
            recordUndo(UndoOp.BulkRenamed(todo.map { it.item.path to it.newPath }))
            selection = todo.map { it.newPath }.toSet()
        }
        return error
    }

    /** Rename [path] to [newName] right away (Properties window). Blocking; returns an error message or null. */
    fun renameTo(path: String, newName: String): String? {
        val name = newName.trim()
        if (name.isEmpty() || name == path.substringAfterLast('/')) return null
        var renamed: String? = null
        val error = attempt { renamed = provider.rename(path, name).path }
        renamed?.let { new ->
            recordUndo(UndoOp.Renamed(path, new))
            runCatching { tagStore.moved(path, new) }
            if (path in selection) selection = selection - path + new
        }
        return error
    }
    fun updateQuery(text: String) { query = text }

    // ---- Saved and recent searches (stored as "folder<TAB>query")
    var savedSearches by mutableStateOf(settings.list("savedSearches")); private set
    var recentSearches by mutableStateOf(settings.list("recentSearches")); private set
    private fun searchEntry() = "$currentPath\t${query.trim()}"
    val isCurrentSearchSaved: Boolean get() = query.isNotBlank() && searchEntry() in savedSearches

    fun toggleSavedSearch() {
        if (query.isBlank()) return
        val e = searchEntry()
        savedSearches = if (e in savedSearches) savedSearches - e else savedSearches + e
        settings.putList("savedSearches", savedSearches)
    }

    fun removeSavedSearch(entry: String) { savedSearches = savedSearches - entry; settings.putList("savedSearches", savedSearches) }

    /** Remembers the current search as a recent one (the screen calls this once typing has paused). */
    fun rememberSearch() {
        if (query.isBlank()) return
        val e = searchEntry()
        recentSearches = (listOf(e) + recentSearches.filter { it != e }).take(8)
        settings.putList("recentSearches", recentSearches)
    }

    /** Runs a stored "folder<TAB>query" entry: goes to its folder and puts the query in the search box. */
    fun applySearch(entry: String) {
        val folder = entry.substringBefore('\t')
        val q = entry.substringAfter('\t', "")
        navigate(folder)
        query = q
    }

    // ---- Undo (Windows "Undo": rename, new folder, copy, move)
    private val undoStack = mutableStateListOf<UndoOp>()
    val lastUndo: UndoOp? get() = undoStack.lastOrNull()
    /** The recorded actions that can still be undone, newest first. */
    val undoHistory: List<UndoOp> get() = undoStack.reversed()
    /** Undoes the [count] newest actions, newest first. Blocking; stops at the first error and returns it. */
    fun undoMany(count: Int): String? {
        repeat(count) { val e = undo(); if (e != null) return e }
        return null
    }
    private val redoStack = mutableStateListOf<UndoOp>()
    val lastRedo: UndoOp? get() = redoStack.lastOrNull()

    /** A new action makes the old "redo" history meaningless, as in Windows. */
    fun recordUndo(op: UndoOp) { undoStack.add(op); if (undoStack.size > 20) undoStack.removeAt(0); redoStack.clear() }

    /** Reverses the last recorded action. Blocking; returns an error message or null. */
    fun undo(): String? {
        val op = undoStack.removeLastOrNull() ?: return null
        return attempt {
            when (op) {
                is UndoOp.Renamed -> provider.rename(op.to, op.from.substringAfterLast('/'))
                is UndoOp.BulkRenamed -> renameAll(op.pairs.map { (orig, now) -> now to orig.substringAfterLast('/') })
                is UndoOp.CreatedFolder -> provider.delete(op.path)
                is UndoOp.Copied -> op.created.forEach { provider.delete(it) }
                is UndoOp.Moved -> op.pairs.forEach { (orig, now) ->
                    provider.transfer(listOf(now), orig.substringBeforeLast('/'), true, object : TransferListener {})
                }
                is UndoOp.Deleted -> op.ids.forEach { bin?.restore(it) }
            }
            redoStack.add(op)
            selection = emptySet()
        }
    }

    /** Does again what the last Undo reversed. Blocking; returns an error message or null. */
    fun redo(): String? {
        val op = redoStack.removeLastOrNull() ?: return null
        return attempt {
            val again: UndoOp? = when (op) {
                is UndoOp.Renamed -> { provider.rename(op.from, op.to.substringAfterLast('/')); op }
                is UndoOp.BulkRenamed -> { renameAll(op.pairs.map { (orig, now) -> orig to now.substringAfterLast('/') }); op }
                is UndoOp.CreatedFolder -> { provider.createFolder(op.path.substringBeforeLast('/'), op.path.substringAfterLast('/')); op }
                is UndoOp.Copied ->
                    if (op.sources.isEmpty()) null
                    else UndoOp.Copied(provider.transfer(op.sources, op.into, false, object : TransferListener {}).created, op.sources, op.into)
                is UndoOp.Moved -> {
                    op.pairs.forEach { (orig, now) -> provider.transfer(listOf(orig), now.substringBeforeLast('/'), true, object : TransferListener {}) }
                    op
                }
                is UndoOp.Deleted -> {
                    val b = bin
                    if (b == null || op.paths.isEmpty()) null else UndoOp.Deleted(op.paths.map { b.moveToBin(it) }, op.paths)
                }
            }
            if (again != null) { undoStack.add(again); if (undoStack.size > 20) undoStack.removeAt(0) }
            selection = emptySet()
        }
    }

    // ---- Recent files and hidden home sections
    var recents by mutableStateOf(settings.list("recents")); private set
    /** Remembers that [path] was opened, newest first, at most 30. */
    fun noteOpened(path: String) {
        recents = (listOf(path) + recents.filter { it != path }).take(30)
        settings.putList("recents", recents)
    }
    var recentFolders by mutableStateOf(settings.list("recentFolders")); private set
    /** Remembers a folder that was opened, newest first, at most 20; only real folders on the device count. */
    fun noteFolder(path: String) {
        if (!path.startsWith("/") || path == "/" || !java.io.File(path).isDirectory) return
        recentFolders = (listOf(path) + recentFolders.filter { it != path }).take(20)
        settings.putList("recentFolders", recentFolders)
    }
    fun removeRecent(path: String) { recents = recents.filter { it != path }; settings.putList("recents", recents) }
    fun clearRecents() { recents = emptyList(); settings.putList("recents", recents) }
    var homeOrder by mutableStateOf(HomeSections.normalize(settings.list("homeOrder"))); private set
    fun moveHomeSection(id: String, delta: Int) {
        // Hidden sections are skipped, so one press always changes what the person sees.
        val visibleOrder = homeOrder.filter { it !in homeHidden }
        val target = visibleOrder.getOrNull(visibleOrder.indexOf(id) + delta) ?: return
        homeOrder = HomeSections.moved(homeOrder, id, homeOrder.indexOf(target) - homeOrder.indexOf(id))
        settings.putList("homeOrder", homeOrder)
    }
    /** Width of the navigation pane in dp; dragged by the person and remembered. */
    var navWidth by mutableStateOf(NavWidth.clamp(settings.text("navWidth")?.toIntOrNull() ?: NavWidth.DEFAULT)); private set
    fun resizeNav(deltaDp: Float, rtl: Boolean) { navWidth = NavWidth.after(navWidth, deltaDp, rtl) }
    var navOrder by mutableStateOf(NavGroups.order(settings.list("navOrder"))); private set
    var navHidden by mutableStateOf(settings.list("navHidden").filter { it in NavGroups.all }.toSet()); private set
    fun moveNavGroup(id: String, delta: Int) { navOrder = NavGroups.move(navOrder, id, delta); settings.putList("navOrder", navOrder) }
    fun hideNavGroup(id: String) { navHidden = NavGroups.hide(navHidden, id, navOrder); settings.putList("navHidden", navHidden.toList()) }
    fun showNavGroup(id: String) { navHidden = NavGroups.show(navHidden, id); settings.putList("navHidden", navHidden.toList()) }
    fun saveNavWidth() { settings.putText("navWidth", navWidth.toString()) }
    var homeHidden by mutableStateOf(settings.list("homeHidden").toSet()); private set
    fun setHomeHidden(id: String, hidden: Boolean) {
        homeHidden = if (hidden) homeHidden + id else homeHidden - id
        settings.putList("homeHidden", homeHidden.toList())
    }

    // ---- Favorites (the "Add to favorites" star): folders shown under Quick access
    var favorites by mutableStateOf(settings.list("favorites")); private set
    fun isFavorite(path: String) = path in favorites
    fun toggleFavorite(path: String) {
        favorites = if (path in favorites) favorites - path else favorites + path
        settings.putList("favorites", favorites)
    }

    /** Breadcrumb paths from the containing volume's root to [currentPath] (empty on the "This device" page). */
    fun crumbPaths(): List<String> {
        if (currentPath == THIS_DEVICE || currentPath == RECYCLE_BIN || currentPath == HOME) return emptyList()
        val root = volumeFor(currentPath)?.path ?: rootPath
        val result = mutableListOf(root)
        val rest = currentPath.removePrefix(root).trim('/')
        if (rest.isNotEmpty()) {
            var acc = root.trimEnd('/')
            rest.split('/').forEach { part -> acc = "$acc/$part"; result += acc }
        }
        return result
    }

    /** Blocking; call from an IO dispatcher. [isActive] lets a long search stop when the query changes. */
    fun load(isActive: () -> Boolean = { true }) {
        val path = currentPath
        val parsed = SearchQuery.parse(query, tagsOf = tagLookup())
        if (path == RECYCLE_BIN) {
            val entries = bin?.list().orEmpty()
            binEntries = entries.associateBy { it.item.path }
            items = Sorting.sort(entries.map { it.item }, sort)
            error = null
            return
        }
        if (path == HOME) { items = emptyList(); error = null; return }
        if (!parsed.isEmpty && path != THIS_DEVICE) {
            // Show what the index already knows at once; the real scan below replaces it.
            val idx = index
            if (idx != null && !parsed.needsContent) {
                val quick = idx.search(path, parsed, SEARCH_LIMIT).filter { (showHidden || !it.isHidden) && java.io.File(it.path).exists() }
                if (quick.isNotEmpty() && isActive()) { items = Sorting.sort(quick, sort); error = null }
            }
            val found = search(path, parsed, isActive)
            if (isActive()) { items = Sorting.sort(found, sort); error = null }
            return
        }
        if (path == THIS_DEVICE) {
            items = volumes.map { StorageItem(it.path, it.label.ifEmpty { it.path }, true, 0, 0, false) }
            error = null
            return
        }
        try {
            val listed = Sorting.sort(provider.list(path, showHidden), sort)
            items = listed
            if (!com.droidexplorer.storage.archive.Archives.isInside(path) && !provider.isReadOnly(path) && !com.droidexplorer.storage.network.NetPath.isNet(path)) index?.replaceFolder(path, listed)
            error = null
        } catch (e: Exception) {
            items = emptyList()
            error = e.message ?: "error"
        }
    }

    /** Breadth-first search of [root] and everything below it for items matching [query] (see [SearchQuery]), at most 2000 hits. */
    /** Runs the current search synchronously (tests). */
    internal fun searchNow(): List<StorageItem> = search(currentPath, SearchQuery.parse(query, tagsOf = tagLookup())) { true }

    private fun search(root: String, query: SearchQuery, isActive: () -> Boolean): List<StorageItem> {
        val hits = mutableListOf<StorageItem>()
        val queue = ArrayDeque(listOf(root))
        while (queue.isNotEmpty() && hits.size < SEARCH_LIMIT && isActive()) {
            val folder = queue.removeFirst()
            val children = try { provider.list(folder, showHidden) } catch (_: Exception) { continue }
            if (!com.droidexplorer.storage.archive.Archives.isInside(folder) && !provider.isReadOnly(folder)) index?.replaceFolder(folder, children)
            for (child in children) {
                if (query.matches(child) && (!query.needsContent || ContentSearch.containsAll(child, query.contentTerms, isActive))) hits += child
                if (child.isDirectory) queue.addLast(child.path)
            }
        }
        return hits
    }

    private fun go(path: String) {
        currentPath = path
        selection = emptySet()
        val saved = folderViews.get(path)
        viewMode = saved?.viewMode ?: defaultViewMode
        val order = saved?.sort ?: defaultSort
        if (order != sort) { sort = order; items = Sorting.sort(items, order) }
    }

    private fun parentOf(path: String): String? = path.trimEnd('/').substringBeforeLast('/', "").ifEmpty { null }
}

/** A search stops after this many hits. */
const val SEARCH_LIMIT = 2000

/** The Details columns that can be switched off. */
val OPTIONAL_COLUMNS = setOf("modified", "type", "size")

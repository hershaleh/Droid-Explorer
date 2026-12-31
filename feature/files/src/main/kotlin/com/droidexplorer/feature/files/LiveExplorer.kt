package com.droidexplorer.feature.files

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.unit.dp
import com.droidexplorer.storage.api.RecycleBin
import com.droidexplorer.storage.archive.ARCHIVE_READ_ONLY
import com.droidexplorer.storage.archive.ArchiveError
import com.droidexplorer.storage.archive.ArchiveException
import com.droidexplorer.storage.archive.Archives
import com.droidexplorer.storage.archive.ZipArchive
import com.droidexplorer.storage.archive.ZipPassword
import com.droidexplorer.storage.archive.ArchiveFormat
import com.droidexplorer.storage.archive.ArchiveWriter
import com.droidexplorer.storage.api.Conflict
import com.droidexplorer.storage.api.ConflictChoice
import com.droidexplorer.storage.api.ErrorChoice
import com.droidexplorer.storage.api.ConflictDecision
import com.droidexplorer.storage.api.NameRules
import com.droidexplorer.storage.api.StorageItem
import com.droidexplorer.storage.api.SortOrder
import com.droidexplorer.storage.api.TransferListener
import com.droidexplorer.storage.api.TransferProgress
import com.droidexplorer.storage.api.TransferResult
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentCheckBox
import com.droidexplorer.ui.design.controls.FluentProgressBar
import java.io.File
import java.util.concurrent.CompletableFuture
import java.util.concurrent.atomic.AtomicBoolean
import com.droidexplorer.storage.api.StorageProvider
import com.droidexplorer.storage.network.CloudAuth
import com.droidexplorer.storage.network.DriveCredentials
import com.droidexplorer.storage.network.NetPath
import com.droidexplorer.storage.network.NetworkAwareProvider
import com.droidexplorer.storage.network.NetworkConnection
import com.droidexplorer.storage.network.NetworkProtocol
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.FluentContentDialog
import com.droidexplorer.ui.design.controls.FluentTextBox
import com.droidexplorer.ui.design.icons.FluentIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private sealed interface Dialog {
    /** [permanent]: the person chose to skip the recycle bin (Shift+Delete) or none applies here. */
    data class Delete(val permanent: Boolean) : Dialog
    data object EmptyBin : Dialog
    data class Shizuku(val status: ShizukuSupport.Status) : Dialog
    data object Tools : Dialog
    data object Settings : Dialog
    data class Viewer(val images: List<String>, val start: Int) : Dialog
    data class Editor(val path: String) : Dialog
    data class Player(val items: List<String>, val start: Int) : Dialog
    data object Music : Dialog
    data object WifiShare : Dialog
    data class ShareChoice(val paths: List<String>) : Dialog
    data class WifiShareFiles(val folder: String, val names: Set<String>) : Dialog
    data object Volumes : Dialog
    data class Pdf(val path: String) : Dialog
    data object Properties : Dialog
    data object Options : Dialog
    data class Network(val editId: String?) : Dialog
    data object GoogleDrive : Dialog
    data object Dropbox : Dialog
    data object OneDrive : Dialog
    data class Resume(val entry: JournalEntry) : Dialog
    data class RemoveNetwork(val id: String) : Dialog
    data class Duplicates(val roots: List<String>, val similar: Boolean = false) : Dialog
    object Tasks : Dialog
    object SystemFiles : Dialog
    object Lock : Dialog
    object Automations : Dialog
    object Backup : Dialog
    object UndoHistory : Dialog
    object Accent : Dialog
    data class CompressOptions(val defaultName: String) : Dialog
    data class Crypto(val path: String, val encrypting: Boolean) : Dialog
    data class ArchivePassword(val zip: String, val dest: String, val show: Boolean, val wrong: Boolean) : Dialog
    data class ArchiveTest(val path: String) : Dialog
    data class ImagePrivacy(val path: String) : Dialog
    data class ReadText(val path: String) : Dialog
    data class CheckFile(val path: String) : Dialog
    data object SelectPattern : Dialog
    data class Terminal(val start: String) : Dialog
    data class Tags(val targets: List<String>) : Dialog
    data class Font(val path: String?) : Dialog
    object Scheduled : Dialog
    object Activity : Dialog
    object Shortcuts : Dialog
    object ShortcutCheck : Dialog
    object UpdatesCenter : Dialog
    data class Analyze(val root: String) : Dialog
    data object Diagnostics : Dialog
    data class Apk(val path: String) : Dialog
    data object DeviceInfo : Dialog
    data object Downloads : Dialog
    data class Sync(val left: String, val right: String) : Dialog
    data object Apps : Dialog
    data class Split(val path: String) : Dialog
    data class Join(val path: String) : Dialog
    data class Cleanup(val root: String) : Dialog
    data class Compare(val left: String, val right: String) : Dialog
    data class BulkRename(val items: List<StorageItem>, val siblings: Map<String, Set<String>>) : Dialog
    /** Asks before switching root access on; [checking] while the superuser question is open. */
    data class Root(val checking: Boolean) : Dialog
    data class Extract(val zipPath: String) : Dialog
    /** About and updates; [initial] is the result of the automatic check, if that is what opened it. */
    data class Update(val initial: UpdateCheck?) : Dialog
    /** File operation problems: shown in the classic File Explorer style. */
    data class Error(val message: String) : Dialog
    /** Address bar problems: shown in the Windows 11 Settings style. */
    data class PathError(val message: String) : Dialog
    data class ConfirmExtension(val path: String, val newName: String) : Dialog
}

/** A running copy/move as shown in the progress dialog. */
/** What the progress window is describing. */
enum class OpKind { Copy, Compress, Extract }

data class TransferUi(
    val progress: TransferProgress,
    val moving: Boolean,
    val from: String,
    val to: String,
    /** Recent speeds (bytes/s), newest last, for the speed graph. */
    val speeds: List<Long> = emptyList(),
    val kind: OpKind = OpKind.Copy,
)

/** A failed item waiting for Try again / Skip / Cancel; the transfer thread blocks on [answer]. */
private data class PendingError(val item: StorageItem, val answer: CompletableFuture<ErrorChoice?>)

/** A conflict waiting for the user; the transfer thread blocks on [answer]. */
private data class PendingConflict(val conflict: Conflict, val answer: CompletableFuture<ConflictDecision?>)

/**
 * The Explorer connected to a real storage provider, starting at [rootPath].
 * [onOpenFile] and [onShare] are supplied by the app because they need Android intents.
 */
@Composable
fun LiveExplorerScreen(
    provider: StorageProvider,
    rootPath: String,
    volumes: List<VolumeInfo> = listOf(VolumeInfo("", rootPath)),
    onOpenFile: (String) -> Unit = {},
    onShare: (List<String>) -> Unit = {},
    onOpenWith: (String) -> Unit = {},
    /** Null when no terminal app is installed. */
    onOpenTerminal: ((String) -> Unit)? = null,
    /** Null when the build has no update source (previews, tests). */
    updater: AppUpdater? = null,
    accent: String? = null,
    onAccent: ((String?) -> Unit)? = null,
    /** Null when the build has no recycle bin (previews, tests); deleting is then permanent. */
    bin: RecycleBin? = null,
    /** Shared between the two panes so Copy in one and Paste in the other works. */
    clipboard: ClipboardState? = null,
    onToggleSplit: (() -> Unit)? = null,
    splitOn: Boolean = false,
    /** Present only in split view: lets selected files be dragged to the other pane. */
    bridge: PaneBridge? = null,
    paneId: String = "",
    /** Saved network locations; null in previews and tests that have none. */
    connections: ConnectionStore? = null,
) {
    val appContext = androidx.compose.ui.platform.LocalContext.current
    val settings = remember { PrefsSettings(appContext) }
    val SPLIT_TEMP = "split-join"
    remember { PdfText.init(appContext); true }
    remember { AppLog.file = File(appContext.filesDir, "logs/errors.log"); AppLog.installCrashHandler(); true }
    remember { com.droidexplorer.storage.network.SftpKnownHosts.file = File(appContext.filesDir, "sftp_known_hosts"); true }
    val sharedClipboard = clipboard ?: remember { ClipboardState() }
    val nameIndex = remember { runCatching { SqliteNameIndex(appContext) }.getOrNull() }
    fun newController() = ExplorerController(
        provider, rootPath,
        startPath = when (settings.text("startPage")) { "device" -> THIS_DEVICE; "home" -> HOME; else -> rootPath },
        volumes = volumes, settings = settings, sharedClipboard = sharedClipboard, nameIndex = nameIndex, bin = bin,
    ).also { c -> c.networkVolumes = connections?.connections.orEmpty().map { VolumeInfo(it.label, it.rootPath) } }
    val tabs = remember(provider, rootPath, volumes) { androidx.compose.runtime.mutableStateListOf(newController()) }
    var tabIndex by remember(tabs) { mutableStateOf(0) }
    val controller = tabs[tabIndex.coerceIn(0, tabs.lastIndex)]
    val rtlNow = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl
    var compactRows by remember { mutableStateOf(settings.bool("compactRows", false)) }
    var tabsRestored by remember(tabs) { mutableStateOf(false) }
    LaunchedEffect(tabs) {
        if (TabRestore.enabled(settings)) {
            val (saved, index) = TabRestore.load(settings) { p -> p == THIS_DEVICE || p == HOME || (!NetPath.isNet(p) && !Archives.isInside(p) && File(p).isDirectory) }
            if (saved.isNotEmpty()) {
                tabs[0].navigate(saved[0])
                saved.drop(1).forEach { p -> val c2 = newController(); tabs.add(c2); c2.navigate(p) }
                tabIndex = index.coerceAtMost(tabs.lastIndex)
            }
        }
        tabsRestored = true
    }
    val openTabPaths = tabs.map { it.currentPath }
    LaunchedEffect(openTabPaths, tabIndex, tabsRestored) {
        if (tabsRestored && TabRestore.enabled(settings)) TabRestore.save(settings, openTabPaths, tabIndex)
    }
    // Saved network locations behave like drives; every tab follows the saved list.
    val netVolumes = connections?.connections.orEmpty().map { VolumeInfo(it.label, it.rootPath) }
    LaunchedEffect(netVolumes, tabs.size) { tabs.forEach { it.networkVolumes = netVolumes } }
    val scope = rememberCoroutineScope()
    val activeController = androidx.compose.runtime.rememberUpdatedState(controller)
    val downloads = remember { DownloadQueue(scope, onFinished = { activeController.value.refresh() }).also { DownloadSettings.load(it, settings) } }
    val context = androidx.compose.ui.platform.LocalContext.current
    val tree = remember(provider) { NavTreeState(provider) }
    LaunchedEffect(controller.refreshTick) { tree.invalidate() }
    var dialog by remember { mutableStateOf<Dialog?>(null) }
    val updateHistory = remember(settings) { UpdateHistory(settings) }
    val fontCollection = remember { FontCollection(File(appContext.filesDir, "fonts")) }
    val scheduledStore = remember(settings) { ScheduledStore(settings) }
    val tagStore = remember(settings) { TagStore(settings) }
    val lockGate = LocalLockGate.current
    val lockTitle = stringResource(R.string.lk_prompt)
    // Hand the saved schedule to Android on every start, so it survives updates and restarts.
    LaunchedEffect(scheduledStore) { runCatching { TaskScheduler.sync(appContext, scheduledStore.all()) } }
    val activity = remember(settings) { ActivityLog(settings).also { it.recoverInterrupted() } }
    // Long work keeps the app alive in the background, with a notification. Android 13+ asks for permission once.
    val notifLauncher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) {}
    val busyText = KeepAlive.describe(
        appContext, activity.running(),
        downloads.items.count { it.state == DownloadState.RUNNING || it.state == DownloadState.QUEUED },
    )
    LaunchedEffect(busyText) {
        KeepAlive.update(appContext, busyText, notifyOnDone = settings.bool("notifyDone", true))
        if (busyText != null && !KeepAlive.canNotify(appContext) && settings.text("notifAsked") == null) {
            settings.putText("notifAsked", "1")
            runCatching { notifLauncher.launch("android.permission.POST_NOTIFICATIONS") }
        }
    }
    val acDetail = stringResource(R.string.ac_detail)
    val acFailedList = stringResource(R.string.ac_failed_list)
    LaunchedEffect(updater) { updater?.let { updateHistory.noteRun(it.currentVersionName) } }
    // A copy or move that was cut short by the app stopping is offered once, on the next start.
    LaunchedEffect(Unit) { controller.journal.take()?.let { dialog = Dialog.Resume(it) } }
    // Quiet automatic check, at most every 12 hours; a new version is announced only once.
    LaunchedEffect(updater) {
        val u = updater ?: return@LaunchedEffect
        val now = System.currentTimeMillis()
        val last = settings.text("updateChecked")?.toLongOrNull() ?: 0L
        if (now - last < 12 * 3600_000L) return@LaunchedEffect
        settings.putText("updateChecked", now.toString())
        val r = u.check()
        if (r is UpdateCheck.Available && settings.text("updateAnnounced") != r.info.versionCode.toString()) {
            settings.putText("updateAnnounced", r.info.versionCode.toString())
            if (dialog == null) dialog = Dialog.Update(r)
        }
    }

    LaunchedEffect(controller, controller.query) {
        if (controller.query.isNotBlank()) { delay(1500); controller.rememberSearch() }
    }
    LaunchedEffect(controller, controller.currentPath, controller.refreshTick, controller.query, controller.showHidden) {
        if (controller.query.isNotBlank()) delay(300) // let the person finish typing before walking the tree
        withContext(Dispatchers.IO) { controller.load { isActive } }
    }
    BackHandler(enabled = controller.selection.isNotEmpty()) { controller.clearSelection() }
    BackHandler(enabled = controller.selection.isEmpty() && controller.canBack) { controller.goBack() }

    // Grouping boundaries and rows are computed once per listing, not on every recomposition.
    val atDevice = controller.currentPath == THIS_DEVICE || controller.currentPath == HOME
    val inBin = controller.inBin
    val searching = controller.query.isNotBlank() && !atDevice && !inBin
    val baseRows = remember(controller.items, atDevice, searching, inBin) {
        val bounds = ItemMapping.GroupBounds(System.currentTimeMillis())
        controller.items.map {
            val row = ItemMapping.toRow(it, bounds, selected = false)
            when {
                atDevice -> row.copy(modified = "")
                inBin -> row.copy(location = controller.originalFolderOf(it.path))
                searching -> row.copy(location = it.path.removePrefix(controller.currentPath).removeSuffix("/" + it.name).trim('/').ifEmpty { null })
                else -> row
            }
        }
    }
    val selection = controller.selection
    val rows = remember(baseRows, selection) {
        if (selection.isEmpty()) baseRows else baseRows.map { if (it.path in selection) it.copy(selected = true) else it }
    }
    val internal = stringResource(R.string.addr_internal)
    val device = stringResource(R.string.addr_this_device)
    val paths = remember(controller.currentPath) { controller.crumbPaths() }
    val volumeLabel = controller.volumeFor(controller.currentPath)?.label?.ifEmpty { internal } ?: internal
    val binLabel = stringResource(R.string.nav_recycle_bin)
    val homeLabel = stringResource(R.string.home)
    val crumbs = remember(paths, volumeLabel, device, inBin, binLabel, controller.currentPath == HOME) {
        if (controller.currentPath == HOME) listOf(homeLabel) else if (inBin) listOf(device, binLabel) else listOf(device) + paths.mapIndexed { i, p -> if (i == 0) volumeLabel else p.substringAfterLast('/') }
    }
    val isDownloads = !atDevice && controller.currentPath.substringAfterLast('/') == "Download"
    val effectiveGroup = controller.groupBy ?: if (isDownloads && !searching) GroupBy.Date else GroupBy.None
    val searchHint = stringResource(R.string.search_in, crumbs.last())
    val searchEmpty = stringResource(R.string.search_empty)
    val notFound = stringResource(R.string.path_not_found)
    val quick = listOf(
        QuickEntry(stringResource(R.string.nav_downloads), FluentIcons.Download, "Download"),
        QuickEntry(stringResource(R.string.nav_documents), FluentIcons.Document, "Documents"),
        QuickEntry(stringResource(R.string.nav_pictures), FluentIcons.Picture, "Pictures"),
        QuickEntry(stringResource(R.string.nav_music), FluentIcons.Music, "Music"),
        QuickEntry(stringResource(R.string.nav_videos), FluentIcons.Video, "Movies"),
    ).map { it.copy(path = rootPath.trimEnd('/') + "/" + it.path) } +
        (if (bin != null) listOf(QuickEntry(binLabel, FluentIcons.Delete, RECYCLE_BIN)) else emptyList())
    val newFolderName = stringResource(R.string.new_folder_name)
    val newFileBase = stringResource(R.string.new_file_name)
    val readOnlyFailed = stringResource(R.string.props_readonly_failed)
    val undoRename = stringResource(R.string.undo_rename)
    val undoNewFolder = stringResource(R.string.undo_new_folder)
    val undoCopy = stringResource(R.string.undo_copy)
    val redoLabels = listOf(R.string.redo_rename, R.string.redo_new_folder, R.string.redo_copy, R.string.redo_move, R.string.redo_delete).map { stringResource(it) }
    val undoMove = stringResource(R.string.undo_move)
    val undoDelete = stringResource(R.string.undo_delete)

    fun runOp(op: () -> String?) {
        scope.launch {
            val error = withContext(Dispatchers.IO) { op() }
            controller.clearSelection()
            controller.refresh()
            if (error != null) dialog = Dialog.Error(error)
        }
    }

    var transferUi by remember { mutableStateOf<TransferUi?>(null) }
    var pending by remember { mutableStateOf<PendingConflict?>(null) }
    var pendingError by remember { mutableStateOf<PendingError?>(null) }
    val cancelFlag = remember { AtomicBoolean(false) }
    val pauseFlag = remember { AtomicBoolean(false) }
    var paused by remember { mutableStateOf(false) }
    var transferMinimized by remember { mutableStateOf(false) }

    val archUnsafe = stringResource(R.string.arch_err_unsafe)
    val archTooMany = stringResource(R.string.arch_err_too_many)
    val archTooLarge = stringResource(R.string.arch_err_too_large)
    val archBomb = stringResource(R.string.arch_err_bomb)
    val archNoSpace = stringResource(R.string.arch_err_no_space)
    val archCorrupt = stringResource(R.string.arch_err_corrupt)
    val archUnreadable = stringResource(R.string.arch_err_unreadable)
    val archReadOnly = stringResource(R.string.arch_err_readonly)
    val rootLabel = stringResource(R.string.root_label)
    val shizukuLabel = stringResource(R.string.shz_label)
    androidx.compose.runtime.LaunchedEffect(Unit) { com.droidexplorer.storage.network.ShellBridge.shizuku = ShizukuSupport.launcher }
    val rootDenied = stringResource(R.string.root_denied)
    val archEncrypted = stringResource(R.string.arch_err_encrypted)
    val archWrongPassword = stringResource(R.string.arch_err_wrong_password)
    val archUnsupported = stringResource(R.string.arch_err_unsupported)
    fun archiveText(e: Throwable): String = if (e.message == ARCHIVE_READ_ONLY) archReadOnly else if (e is ArchiveException) {
        when (e.error) {
            ArchiveError.UNSAFE_PATH -> archUnsafe
            ArchiveError.TOO_MANY_ENTRIES -> archTooMany
            ArchiveError.TOO_LARGE -> archTooLarge
            ArchiveError.BOMB -> archBomb
            ArchiveError.NO_SPACE -> archNoSpace
            ArchiveError.CORRUPT -> archCorrupt
            ArchiveError.ENCRYPTED -> archEncrypted
            ArchiveError.WRONG_PASSWORD -> archWrongPassword
            ArchiveError.UNSUPPORTED -> archUnsupported
            ArchiveError.UNREADABLE, ArchiveError.MISSING_SOURCE, ArchiveError.TARGET_EXISTS -> archUnreadable
        }
    } else e.message ?: "error"

    /** Runs a long operation with the Windows-style progress window (shown only when it is not instant). */
    fun startOp(
        kind: OpKind,
        moving: Boolean,
        from: String,
        to: String,
        work: (TransferListener) -> Result<TransferResult>,
        after: (TransferResult?) -> Unit,
    ) {
        if (transferUi != null) return
        val activityId = activity.begin(if (kind == OpKind.Copy) (if (moving) "move" else "copy") else kind.name.lowercase(), "$from → $to")
        cancelFlag.set(false)
        pauseFlag.set(false)
        paused = false
        val startedAt = System.nanoTime()
        val listener = object : TransferListener {
            override fun onProgress(progress: TransferProgress) {
                // Like Windows, show the progress window only when the operation is not instant.
                val slow = System.nanoTime() - startedAt > 700_000_000L
                if (slow || transferUi != null) {
                    val old = transferUi?.speeds.orEmpty()
                    transferUi = TransferUi(progress, moving, from, to, (old + progress.bytesPerSecond).takeLast(60), kind)
                }
            }
            override fun onConflict(conflict: Conflict): ConflictDecision? {
                val future = CompletableFuture<ConflictDecision?>()
                pending = PendingConflict(conflict, future)
                return future.get()
            }
            override fun onError(item: StorageItem, message: String): ErrorChoice? {
                val future = CompletableFuture<ErrorChoice?>()
                pendingError = PendingError(item, future)
                return future.get()
            }
            override fun isCancelled() = cancelFlag.get()
            override fun isPaused() = pauseFlag.get()
        }
        scope.launch {
            val outcome = withContext(Dispatchers.IO) { work(listener) }
            transferUi = null
            transferMinimized = false
            pending = null
            pendingError = null
            outcome.getOrNull().let { r ->
                val failedPaths = r?.outcomes?.filter { it.state == com.droidexplorer.storage.api.ItemState.FAILED }?.map { it.path }.orEmpty()
                val detail = r?.let { acDetail.format(it.created.size, it.skipped, failedPaths.size) + if (failedPaths.isNotEmpty()) "\n" + acFailedList + "\n" + failedPaths.take(5).joinToString("\n") else "" }
                    ?: outcome.exceptionOrNull()?.let { archiveText(it) }.orEmpty()
                activity.finish(
                    activityId,
                    when { r == null -> ActivityStatus.FAILED; r.cancelled -> ActivityStatus.CANCELLED; failedPaths.isNotEmpty() || r.skipped > 0 -> ActivityStatus.PARTIAL; else -> ActivityStatus.DONE },
                    detail,
                )
            }
            after(outcome.getOrNull())
            controller.refresh()
            outcome.exceptionOrNull()?.let { dialog = Dialog.Error(archiveText(it)) }
        }
    }

    fun startPaste() {
        if (controller.clipboard.isEmpty() || transferUi != null) return
        val moving = controller.clipboardIsCut
        val from = File(controller.clipboard.first()).parentFile?.name.orEmpty()
        val to = File(controller.currentPath).name
        startOp(OpKind.Copy, moving, from, to, { controller.pasteWith(it) }) { result ->
            if (result != null && result.created.isNotEmpty()) controller.selectAndReveal(result.created)
            else controller.clearSelection()
        }
    }

    fun startCompress(chosenName: String? = null, level: Int = -1, password: String? = null, format: ArchiveFormat = ArchiveFormat.ZIP) {
        val sources = controller.selection.map { File(it) }
        if (sources.isEmpty() || transferUi != null) return
        val first = sources.first()
        val base = if (first.isDirectory) first.name else first.nameWithoutExtension.ifEmpty { first.name }
        val taken = controller.items.map { it.name }.toSet()
        val stem = chosenName?.trim()?.takeIf { it.isNotEmpty() }?.let { if (Archives.isArchive(it)) Archives.baseName(it) else it } ?: base
        var name = stem + format.extension
        var n = 2
        while (name in taken) name = "$stem ($n)${format.extension}".also { n++ }
        val target = File(controller.currentPath, name)
        startOp(OpKind.Compress, false, File(controller.currentPath).name, name, { l -> runCatching { if (format != ArchiveFormat.ZIP) ArchiveWriter.create(sources, target, format, if (level < 0) 5 else level, l, password) else if (!password.isNullOrEmpty()) ZipPassword.create(sources, target, password, if (level < 0) 5 else level, l) else ZipArchive.create(sources, target, level = level, listener = l) } }) { result ->
            if (result != null && !result.cancelled) {
                // Like Windows: the new archive is selected with its name open for editing.
                controller.refresh()
                controller.selectAndReveal(listOf(target.path))
                controller.startRename(target.path)
            } else controller.clearSelection()
        }
    }

    val extractConnector = remember { ServiceExtractConnector(appContext) }

    fun runExtract(zip: File, destination: File, showFiles: Boolean, password: String?) {
        val temp = zip.parentFile?.name == SPLIT_TEMP
        startOp(OpKind.Extract, false, zip.name, destination.name, { l -> runCatching { RemoteExtract.extract(extractConnector, zip, destination, l, password) } }) { result ->
            if (temp) zip.delete()
            if (result != null && !result.cancelled && showFiles) controller.navigate(destination.path)
            else controller.clearSelection()
        }
    }

    val sessionPasswords = remember { SessionPasswords() }

    /** Extracts [zip]; a password-protected one first asks for the password (asking again when it was wrong). */
    fun startExtract(zip: File, destination: File, showFiles: Boolean, password: String? = null) {
        if (transferUi != null) return
        if (FileSplit.isSplitArchive(zip)) {
            scope.launch {
                val joined = withContext(Dispatchers.IO) { FileSplit.assemble(zip, File(appContext.cacheDir, SPLIT_TEMP)) }
                if (joined == null) dialog = Dialog.Error(archUnreadable) else startExtract(joined, destination, showFiles, password)
            }
            return
        }
        scope.launch {
            val needs = withContext(Dispatchers.IO) { Archives.isEncrypted(zip) }
            var pw = password
            if (needs) {
                if (pw == null) pw = sessionPasswords.get(zip.path)
                val fits = pw != null && withContext(Dispatchers.IO) { Archives.passwordFits(zip, pw) }
                if (!fits) {
                    sessionPasswords.forget(zip.path)
                    dialog = Dialog.ArchivePassword(zip.path, destination.path, showFiles, wrong = password != null); return@launch
                }
                sessionPasswords.put(zip.path, pw!!)
            }
            runExtract(zip, destination, showFiles, pw)
        }
    }

    /** Downloaded copies of server files being edited: local path -> (server path, time of the download). */
    val remoteCopies = remember { mutableMapOf<String, Pair<String, Long>>() }

    /** After an edit of a downloaded copy, puts the changed file back on the server. */
    fun uploadBack(local: String) {
        val (remote, downloaded) = remoteCopies.remove(local) ?: return
        if (File(local).lastModified() <= downloaded) return
        scope.launch {
            val failure = withContext(Dispatchers.IO) {
                runCatching {
                    provider.transfer(listOf(local), remote.substringBeforeLast('/').ifEmpty { "/" }, false, object : TransferListener {
                        override fun onConflict(conflict: Conflict): ConflictDecision = ConflictDecision(ConflictChoice.REPLACE)
                    })
                }.exceptionOrNull()
            }
            failure?.let { dialog = Dialog.Error(it.message.orEmpty()) }
            controller.refresh()
        }
    }

    /** Opens a file: a .zip opens like a folder; a file inside an archive is extracted to a temporary place first. */
    fun openFile(path: String) {
        if (!Archives.isInside(path) && !NetPath.isNet(path)) controller.noteOpened(path)
        when {
            Archives.isInside(path) -> {
                val tmp = File(System.getProperty("java.io.tmpdir") ?: ".", "archive-open")
                tmp.deleteRecursively(); tmp.mkdirs()
                startOp(OpKind.Extract, false, File(controller.currentPath).name, tmp.name, { l -> runCatching { provider.transfer(listOf(path), tmp.path, false, l) } }) { r ->
                    r?.created?.firstOrNull()?.let(onOpenFile)
                }
            }
            com.droidexplorer.storage.network.NetPath.isNet(path) -> {
                // A file on a server is downloaded to a temporary place first, then opened like a local one.
                val tmp = File(appContext.cacheDir, "net-open").apply { deleteRecursively(); mkdirs() }
                startOp(OpKind.Copy, false, path.substringBeforeLast('/'), tmp.name, { l -> runCatching { provider.transfer(listOf(path), tmp.path, false, l) } }) { r ->
                    r?.created?.firstOrNull()?.let { local ->
                        if (File(local).isFile) {
                            remoteCopies[local] = path to File(local).lastModified()
                            openFile(local)
                        }
                    }
                }
            }
            Archives.isArchive(path) && File(path).isFile -> controller.navigate(path)
            ImageLoading.isViewable(path) && File(path).isFile -> {
                // The built-in viewer shows every picture of this folder, starting from the one opened.
                val pics = controller.items.filter { !it.isDirectory && ImageLoading.isViewable(it.name) }.map { it.path }
                if (path in pics) dialog = Dialog.Viewer(pics, pics.indexOf(path)) else dialog = Dialog.Viewer(listOf(path), 0)
            }
            M3u.isPlaylist(path) && File(path).isFile -> {
                val f = File(path)
                val list = M3u.parse(runCatching { f.readText() }.getOrDefault(""), f.parentFile ?: f).filter { MediaKinds.isPlayable(it) && File(it).isFile }
                if (list.isEmpty()) onOpenFile(path) else dialog = Dialog.Player(list, 0)
            }
            FontInfo.isFont(path) && File(path).isFile -> dialog = Dialog.Font(path)
            TextFile.canEdit(File(path)) -> dialog = Dialog.Editor(path)
            path.endsWith(".pdf", ignoreCase = true) && File(path).isFile -> dialog = Dialog.Pdf(path)
            MediaKinds.isPlayable(path) && File(path).isFile -> {
                val media = controller.items.filter { !it.isDirectory && MediaKinds.isPlayable(it.name) }.map { it.path }
                dialog = if (path in media) Dialog.Player(media, media.indexOf(path)) else Dialog.Player(listOf(path), 0)
            }
            else -> onOpenFile(path)
        }
    }

    val errEmpty = stringResource(R.string.rename_err_empty)
    val errInvalid = stringResource(R.string.rename_err_invalid)
    val errExists = stringResource(R.string.rename_err_exists)

    fun doRename(path: String, name: String) {
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { provider.rename(path, name) } }
            controller.cancelRename()
            result.onSuccess {
                controller.recordUndo(UndoOp.Renamed(path, it.path))
                controller.refresh(); controller.selectAndReveal(listOf(it.path))
            }
            result.exceptionOrNull()?.let { e ->
                dialog = Dialog.Error(if (e.message.orEmpty().startsWith("Already exists")) errExists else if (e.message == ARCHIVE_READ_ONLY) archReadOnly else e.message ?: errInvalid)
            }
        }
    }

    fun commitRename(path: String, typed: String) {
        val old = File(path).name
        val name = typed.trim()
        when {
            name == old -> controller.cancelRename()
            name.isEmpty() -> { controller.cancelRename(); dialog = Dialog.Error(errEmpty) }
            NameRules.validate(name) != null -> { controller.cancelRename(); dialog = Dialog.Error(errInvalid) }
            // Windows warns before a file's extension is changed or removed.
            !File(path).isDirectory && old.substringAfterLast('.', "") != name.substringAfterLast('.', "") &&
                old.contains('.') -> dialog = Dialog.ConfirmExtension(path, name)
            else -> doRename(path, name)
        }
    }

    val actions = ExplorerActions(
        canBack = controller.canBack,
        canForward = controller.canForward,
        canUp = controller.canUp,
        onBack = controller::goBack,
        onForward = controller::goForward,
        onUp = controller::goUp,
        onRefresh = controller::refresh,
        onOpen = { row ->
            when {
                inBin -> {} // like Windows: items in the Recycle Bin are restored first, not opened
                controller.selection.isNotEmpty() -> controller.toggleSelect(row.path)
                row.kind == ItemKind.Folder -> controller.navigate(row.path)
                else -> openFile(row.path)
            }
        },
        onToggleSelect = { controller.toggleSelect(it.path) },
        // index 0 is the "This device" crumb, which is not a folder.
        onCrumb = { i ->
            if (i == 0) controller.navigate(THIS_DEVICE) else paths.getOrNull(i - 1)?.let(controller::navigate)
        },
        editablePath = if (atDevice || inBin) null else controller.currentPath,
        onPathSubmit = { text ->
            scope.launch {
                val target = text.trimEnd('/').ifEmpty { "/" }
                val ok = withContext(Dispatchers.IO) { runCatching { provider.list(target) }.isSuccess }
                if (ok) controller.navigate(target) else dialog = Dialog.PathError(notFound)
            }
        },
        canPaste = controller.clipboard.isNotEmpty() && !controller.readOnlyHere,
        sortKey = controller.sort.key,
        sortAscending = controller.sort.ascending,
        onNewFolder = {
            // Like Windows: the folder appears at once with its name selected for typing, no dialog.
            scope.launch {
                val name = controller.uniqueName(newFolderName)
                val created = withContext(Dispatchers.IO) { runCatching { provider.createFolder(controller.currentPath, name) } }
                created.onSuccess {
                    controller.recordUndo(UndoOp.CreatedFolder(it.path))
                    controller.refresh()
                    controller.selectAndReveal(listOf(it.path))
                    controller.startRename(it.path)
                }
                created.exceptionOrNull()?.let { e -> dialog = Dialog.Error(archiveText(e)) }
            }
        },
        onNewFile = if (controller.readOnlyHere || controller.inBin || controller.currentPath == THIS_DEVICE || NetPath.isNet(controller.currentPath) || Archives.isInside(controller.currentPath)) null else { kind ->
            scope.launch {
                val name = controller.uniqueFileName(newFileBase, kind)
                val made = withContext(Dispatchers.IO) { runCatching { File(controller.currentPath, name).also { check(it.createNewFile()) } } }
                made.onSuccess {
                    controller.refresh()
                    controller.selectAndReveal(listOf(it.path))
                    controller.startRename(it.path)
                }
                made.exceptionOrNull()?.let { e -> dialog = Dialog.Error(archiveText(e)) }
            }
        },
        // Leaving selection mode after Cut/Copy lets a tap open folders again, so the person can go and paste.
        onCut = { controller.cutSelection(); controller.clearSelection() },
        onCopy = { controller.copySelection(); controller.clearSelection() },
        onPaste = ::startPaste,
        onRename = { controller.selection.singleOrNull()?.let(controller::startRename) },
        onShare = {
            val picked = controller.selection.toList()
            val here = controller.currentPath
            val sameRealFolder = picked.isNotEmpty() && !controller.inBin && here != THIS_DEVICE && !NetPath.isNet(here) && !Archives.isInside(here) &&
                File(here).isDirectory && picked.all { File(it).parent == here }
            if (sameRealFolder) dialog = Dialog.ShareChoice(picked) else onShare(picked)
        },
        onOpenSelected = {
            controller.selection.singleOrNull()?.let { p ->
                val item = controller.items.firstOrNull { it.path == p }
                if (item?.isDirectory == true) controller.navigate(p) else openFile(p)
            }
        },
        onOpenWith = { controller.selection.singleOrNull()?.let(onOpenWith) },
        onCopyPath = {
            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val text = controller.selection.ifEmpty { setOf(controller.currentPath) }.joinToString("\n") { "\"" + it + "\"" }
            cm.setPrimaryClip(android.content.ClipData.newPlainText("path", text))
        },
        onShowInFolder = if (searching && controller.selection.size == 1) ({ controller.selection.singleOrNull()?.let { controller.showInFolder(it) }; Unit }) else null,
        onCopyName = {
            val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            cm.setPrimaryClip(android.content.ClipData.newPlainText("name", copyNamesText(controller.selection.ifEmpty { setOf(controller.currentPath) })))
        },
        onProperties = { dialog = Dialog.Properties },
        onOpenTerminal = onOpenTerminal?.let { open -> { open(controller.currentPath) } },
        onShowShortcuts = { dialog = Dialog.Shortcuts },
        onDelete = {
            // To the recycle bin at once (Undo or Restore brings it back); a confirmation only when it would be for good.
            if (controller.canUseBin) runOp { controller.deleteSelected() } else dialog = Dialog.Delete(permanent = true)
        },
        onToggleSplit = onToggleSplit,
        splitOn = splitOn,
        onDeletePermanent = { if (!controller.readOnlyHere || inBin) dialog = Dialog.Delete(permanent = true) },
        inBin = inBin,
        onRestore = { runOp(controller::restoreSelected) },
        onEmptyBin = { dialog = Dialog.EmptyBin },
        onSort = { key, asc -> controller.changeSort(SortOrder(key, asc)) },
        viewMode = controller.viewMode,
        onViewMode = controller::chooseViewMode,
        groupBy = effectiveGroup,
        onGroupBy = controller::chooseGroupBy,
        showHidden = controller.showHidden,
        onShowHidden = controller::changeShowHidden,
        hiddenColumns = controller.hiddenColumns,
        onToggleColumn = controller::toggleColumn,
        onCompare = run {
            val picked = controller.items.filter { it.path in controller.selection }
            val real = !controller.inBin && controller.currentPath != THIS_DEVICE && !NetPath.isNet(controller.currentPath) && !Archives.isInside(controller.currentPath)
            if (!real || picked.size != 2 || picked[0].isDirectory != picked[1].isDirectory) null
            else ({ dialog = Dialog.Compare(picked[0].path, picked[1].path) })
        },
        onCleanup = run {
            val here = controller.currentPath
            val real = !controller.inBin && here != THIS_DEVICE && !NetPath.isNet(here) && !Archives.isInside(here) && File(here).isDirectory
            if (!real) null else ({
                val folder = controller.items.filter { it.path in controller.selection && it.isDirectory }.map { it.path }.singleOrNull()
                dialog = Dialog.Cleanup(folder ?: here)
            })
        },
        onSplit = run {
            val one = controller.items.filter { it.path in controller.selection }.singleOrNull()
            val real = !controller.inBin && controller.currentPath != THIS_DEVICE && !NetPath.isNet(controller.currentPath) && !Archives.isInside(controller.currentPath) && !controller.readOnlyHere
            if (!real || one == null || one.isDirectory || File(one.path).length() < 2L * 1024 * 1024) null
            else ({ dialog = Dialog.Split(one.path) })
        },
        onJoin = run {
            val one = controller.items.filter { it.path in controller.selection }.singleOrNull()
            val real = !controller.inBin && controller.currentPath != THIS_DEVICE && !NetPath.isNet(controller.currentPath) && !Archives.isInside(controller.currentPath) && !controller.readOnlyHere
            if (!real || one == null || one.isDirectory || FileSplit.baseOf(File(one.path)) == null) null
            else ({ dialog = Dialog.Join(one.path) })
        },
        onApps = { dialog = Dialog.Apps },
        onTasks = { dialog = Dialog.Tasks },
        onSystemFiles = { LockPolicy.guard(settings, lockGate, lockTitle) { dialog = Dialog.SystemFiles } },
        onLock = { dialog = Dialog.Lock },
        onAutomations = { dialog = Dialog.Automations },
        onBackup = { dialog = Dialog.Backup },
        onUndoHistory = { dialog = Dialog.UndoHistory },
        onAccent = onAccent?.let { { dialog = Dialog.Accent } },
        onMusic = { dialog = Dialog.Music },
        onTerminal = { dialog = Dialog.Terminal(controller.currentPath.takeIf { p -> File(p).isDirectory } ?: rootPath) },
        onTags = { dialog = Dialog.Tags(controller.selection.toList()) },
        onFonts = { dialog = Dialog.Font(null) },
        onScheduled = { dialog = Dialog.Scheduled },
        onActivity = { dialog = Dialog.Activity },
        activityUnread = activity.unread(),
        onUpdatesCenter = { dialog = Dialog.UpdatesCenter },
        home = if (controller.currentPath != HOME) null else HomeModel(
            favorites = controller.favorites,
            onRemoveFavorite = { controller.toggleFavorite(it) },
            recents = HomeSections.existingRecents(settings.list("recents")),
            volumes = controller.volumes,
            tools = listOf(
                HomeTool(stringResource(R.string.dl_menu)) { dialog = Dialog.Downloads },
                HomeTool(stringResource(R.string.apps_menu)) { dialog = Dialog.Apps },
                HomeTool(stringResource(R.string.wifi_menu)) { dialog = Dialog.WifiShare },
                HomeTool(stringResource(R.string.sd_title)) { dialog = Dialog.Volumes },
                HomeTool(stringResource(R.string.tm_menu)) { dialog = Dialog.Tasks },
                HomeTool(stringResource(R.string.sch_menu)) { dialog = Dialog.Scheduled },
                HomeTool(stringResource(R.string.ac_menu)) { dialog = Dialog.Activity },
                HomeTool(stringResource(R.string.kb_menu)) { dialog = Dialog.Shortcuts },
                HomeTool(stringResource(R.string.sck_menu)) { dialog = Dialog.ShortcutCheck },
                HomeTool(stringResource(R.string.di_menu)) { dialog = Dialog.DeviceInfo },
                HomeTool(stringResource(R.string.nav_recycle_bin)) { controller.navigate(RECYCLE_BIN) },
            ) + (if (MusicService.isRunning) listOf(HomeTool(stringResource(R.string.music_stop_tool)) { MusicService.stop(context) }) else emptyList()),
            hidden = controller.homeHidden,
            order = controller.homeOrder,
            onMove = controller::moveHomeSection,
            onOpenFolder = controller::navigate,
            onOpenFile = ::openFile,
            onSetHidden = controller::setHomeHidden,
            onClearRecents = controller::clearRecents,
            onRemoveRecent = controller::removeRecent,
            recentFolders = controller.recentFolders,
        ),
        onSync = run {
            val picked = controller.items.filter { it.path in controller.selection }
            val real = !controller.inBin && controller.currentPath != THIS_DEVICE && !NetPath.isNet(controller.currentPath) && !Archives.isInside(controller.currentPath)
            if (!real || picked.size != 2 || picked.any { !it.isDirectory }) null
            else ({ dialog = Dialog.Sync(picked[0].path, picked[1].path) })
        },
        onDownloads = { dialog = Dialog.Downloads },
        onDeviceInfo = { dialog = Dialog.DeviceInfo },
        onApkInfo = run {
            val one = controller.items.filter { it.path in controller.selection }.singleOrNull()
            val real = !controller.inBin && controller.currentPath != THIS_DEVICE && !NetPath.isNet(controller.currentPath) && !Archives.isInside(controller.currentPath)
            if (!real || one == null || one.isDirectory || !ApkInfo.supports(File(one.path))) null
            else ({ dialog = Dialog.Apk(one.path) })
        },
        onDiagnostics = { dialog = Dialog.Diagnostics },
        onAnalyze = run {
            val here = controller.currentPath
            val real = !controller.inBin && here != THIS_DEVICE && !NetPath.isNet(here) && !Archives.isInside(here) && File(here).isDirectory
            if (!real) null else ({
                val folder = controller.items.filter { it.path in controller.selection && it.isDirectory }.map { it.path }.singleOrNull()
                dialog = Dialog.Analyze(folder ?: here)
            })
        },
        onFindSimilar = run {
            val here = controller.currentPath
            val real = !controller.inBin && here != THIS_DEVICE && !NetPath.isNet(here) && !Archives.isInside(here) && File(here).isDirectory
            if (!real) null else ({
                val folders = controller.items.filter { it.path in controller.selection && it.isDirectory }.map { it.path }
                dialog = Dialog.Duplicates(folders.ifEmpty { listOf(here) }, similar = true)
            })
        },
        onFindDuplicates = run {
            val here = controller.currentPath
            val real = !controller.inBin && here != THIS_DEVICE && !NetPath.isNet(here) && !Archives.isInside(here) && File(here).isDirectory
            if (!real) null else ({
                val folders = controller.items.filter { it.path in controller.selection && it.isDirectory }.map { it.path }
                dialog = Dialog.Duplicates(folders.ifEmpty { listOf(here) })
            })
        },
        onBulkRename = if (controller.selection.size >= 2 && !controller.readOnlyHere && !controller.inBin) ({
            scope.launch {
                val chosen = controller.items.filter { it.path in controller.selection }
                val siblings = withContext(Dispatchers.IO) {
                    chosen.map { it.path.substringBeforeLast('/') }.distinct().associateWith { parent ->
                        runCatching { provider.list(parent, true).map { it.name }.toSet() }.getOrDefault(emptySet())
                    }
                }
                dialog = Dialog.BulkRename(chosen, siblings)
            }
        }) else null,
        onAddNetwork = if (connections != null && atDevice) ({ dialog = Dialog.Network(null) }) else null,
        onAddShizuku = if (connections != null && atDevice && connections.get(NetworkConnection.SHIZUKU_ID) == null) ({ dialog = Dialog.Shizuku(ShizukuSupport.status()) }) else null,
        onAddRoot = if (connections != null && atDevice && connections.get(NetworkConnection.ROOT_ID) == null) ({ dialog = Dialog.Root(false) }) else null,
        selectedNetworkId = if (atDevice) controller.selection.singleOrNull()?.let { p -> connections?.connections?.firstOrNull { it.rootPath.trimEnd('/') == p.trimEnd('/') }?.id } else null,
        onEditNetwork = { controller.selection.singleOrNull()?.let { p -> connections?.connections?.firstOrNull { it.rootPath.trimEnd('/') == p.trimEnd('/') }?.id }?.takeIf { it != NetworkConnection.ROOT_ID && it != NetworkConnection.SHIZUKU_ID && connections?.get(it)?.protocol !in setOf(NetworkProtocol.GDRIVE, NetworkProtocol.DROPBOX, NetworkProtocol.ONEDRIVE) }?.let { dialog = Dialog.Network(it) } },
        onRemoveNetwork = { controller.selection.singleOrNull()?.let { p -> connections?.connections?.firstOrNull { it.rootPath.trimEnd('/') == p.trimEnd('/') }?.id }?.let { dialog = Dialog.RemoveNetwork(it) } },
        showDetailsPane = controller.showDetailsPane,
        onShowDetailsPane = controller::changeShowDetailsPane,
        showPreviewPane = controller.showPreviewPane,
        onShowPreviewPane = controller::changeShowPreviewPane,
        showCheckboxes = controller.showCheckboxes,
        onShowCheckboxes = controller::changeShowCheckboxes,
        hideExtensions = controller.hideExtensions,
        onHideExtensions = controller::changeHideExtensions,
        onOptions = { dialog = Dialog.Options },
        showStatusBar = controller.showStatusBar,
        searchLimited = controller.query.isNotBlank() && controller.items.size >= SEARCH_LIMIT,
        readOnly = controller.readOnlyHere,
        onCompress = { startCompress() },
        onCrypto = { controller.selection.firstOrNull()?.let { f -> if (File(f).isFile) dialog = Dialog.Crypto(f, !FileCrypto.isEncrypted(f)) } },
        cryptoDecrypts = controller.selection.singleOrNull()?.let { FileCrypto.isEncrypted(it) } == true,
        onCompressOptions = { controller.selection.firstOrNull()?.let { f -> File(f).let { dialog = Dialog.CompressOptions(if (it.isDirectory) it.name else it.nameWithoutExtension.ifEmpty { it.name }) } } },
        canExtract = controller.selection.singleOrNull()?.let { (Archives.isArchive(it) || FileSplit.isSplitArchive(File(it))) && File(it).isFile } == true,
        onExtract = { controller.selection.singleOrNull()?.let { dialog = Dialog.Extract(it) } },
        onExtractQuick = { here ->
            controller.selection.singleOrNull()?.let { path ->
                val zip = File(path)
                val parent = zip.parentFile
                if (parent != null) startExtract(zip, if (here) parent else File(parent, Archives.baseName(FileSplit.baseOf(zip) ?: zip.name)), false)
            }
        },
        onTestArchive = { controller.selection.singleOrNull()?.let { dialog = Dialog.ArchiveTest(it) } },
        onPinShortcut = controller.selection.singleOrNull()?.takeIf { p -> !NetPath.isNet(p) && !Archives.isInside(p) && File(p).exists() && Shortcuts.supported(appContext) }?.let { p ->
            {
                val ok = Shortcuts.pin(appContext, p)
                android.widget.Toast.makeText(appContext, appContext.getString(if (ok) R.string.sc_asked else R.string.sc_failed), android.widget.Toast.LENGTH_SHORT).show()
            }
        },
        onCheckFile = controller.selection.singleOrNull()?.takeIf { File(it).isFile }?.let { p -> { dialog = Dialog.CheckFile(p) } },
        onReadText = controller.selection.singleOrNull()?.takeIf { MediaTags.isImage(File(it)) && File(it).isFile }?.let { p -> { dialog = Dialog.ReadText(p) } },
        onImagePrivacy = controller.selection.singleOrNull()?.takeIf { com.droidexplorer.feature.files.ImagePrivacy.isJpeg(it) && File(it).isFile }?.let { p -> { dialog = Dialog.ImagePrivacy(p) } },
        onTools = { dialog = Dialog.Tools },
        onSettings = { dialog = Dialog.Settings },
        onAbout = updater?.let { { dialog = Dialog.Update(null) } },
        tabTitles = tabs.map { t ->
            when {
                t.currentPath == THIS_DEVICE -> device
                t.currentPath == HOME -> homeLabel
                t.currentPath == RECYCLE_BIN -> binLabel
                t.crumbPaths().size <= 1 -> t.volumeFor(t.currentPath)?.label?.ifEmpty { internal } ?: internal
                else -> t.currentPath.substringAfterLast('/')
            }
        },
        selectedTab = tabs.indexOf(controller),
        onSelectTab = { tabIndex = it },
        onNewTab = { tabs.add(newController()); tabIndex = tabs.lastIndex },
        onOpenInNewTab = {
            controller.selection.singleOrNull()?.takeIf { p -> controller.items.firstOrNull { it.path == p }?.isDirectory == true }?.let { p ->
                val c2 = newController(); tabs.add(c2); tabIndex = tabs.lastIndex; c2.navigate(p)
            }
        },
        onDuplicateTab = { i ->
            val copy = newController()
            copy.navigate(tabs[i].currentPath)
            tabs.add(i + 1, copy)
            tabIndex = i + 1
        },
        onCloseOtherTabs = { i ->
            val keep = tabs[i]
            tabs.retainAll { it === keep }
            tabIndex = 0
        },
        onCloseTabsToRight = { i ->
            val current = tabs[tabIndex.coerceIn(0, tabs.lastIndex)]
            while (tabs.lastIndex > i) tabs.removeAt(tabs.lastIndex)
            tabIndex = tabs.indexOf(current).takeIf { it >= 0 } ?: i
        },
        onCloseTab = { i ->
            if (tabs.size > 1) {
                tabs.removeAt(i)
                tabIndex = if (i < tabIndex) tabIndex - 1 else tabIndex.coerceAtMost(tabs.lastIndex)
            }
        },
        undoLabel = controller.lastUndo?.let {
            when (it) {
                is UndoOp.Renamed, is UndoOp.BulkRenamed -> undoRename
                is UndoOp.CreatedFolder -> undoNewFolder
                is UndoOp.Copied -> undoCopy
                is UndoOp.Moved -> undoMove
                is UndoOp.Deleted -> undoDelete
            }
        },
        redoLabel = controller.lastRedo?.let {
            redoLabels[when (it) {
                is UndoOp.Renamed, is UndoOp.BulkRenamed -> 0
                is UndoOp.CreatedFolder -> 1
                is UndoOp.Copied -> 2
                is UndoOp.Moved -> 3
                is UndoOp.Deleted -> 4
            }]
        },
        onRedo = {
            scope.launch {
                val error = withContext(Dispatchers.IO) { controller.redo() }
                controller.refresh()
                if (error != null) dialog = Dialog.Error(error)
            }
        },
        onUndo = {
            scope.launch {
                val error = withContext(Dispatchers.IO) { controller.undo() }
                controller.refresh()
                if (error != null) dialog = Dialog.Error(error)
            }
        },
        selectedIsFavorite = controller.selection.singleOrNull()
            ?.takeIf { p -> controller.items.firstOrNull { it.path == p }?.isDirectory == true }
            ?.let { controller.isFavorite(it) },
        onToggleFavorite = { controller.selection.singleOrNull()?.let(controller::toggleFavorite) },
        onSelectAll = controller::selectAll,
        onSelectNone = controller::clearSelection,
        onInvertSelection = controller::invertSelection,
        onSelectPattern = { dialog = Dialog.SelectPattern },
        query = controller.query,
        onQuery = controller::updateQuery,
        searchHint = searchHint,
        savedSearches = controller.savedSearches,
        recentSearches = controller.recentSearches,
        searchSaved = controller.isCurrentSearchSaved,
        onToggleSaveSearch = controller::toggleSavedSearch,
        onApplySearch = controller::applySearch,
        onRemoveSavedSearch = controller::removeSavedSearch,
        renamingPath = controller.renamingPath,
        onRenameCommit = ::commitRename,
        onRenameCancel = controller::cancelRename,
    )
    androidx.compose.runtime.CompositionLocalProvider(LocalCompactRows provides compactRows) {
    androidx.compose.runtime.DisposableEffect(bridge, paneId) {
        bridge?.onDrop?.put(paneId) { paths -> sharedClipboard.paths = paths; sharedClipboard.isCut = false; startPaste() }
        onDispose { bridge?.onDrop?.remove(paneId) }
    }
    androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) {
    ExplorerScreen(
        items = rows,
        actions = actions,
        crumbs = crumbs,
        title = crumbs.last(),
        revealPath = controller.revealPath,
        onRevealed = controller::revealed,
        nav = NavPaneModel(
            tree = tree,
            quick = quick,
            favorites = controller.favorites,
            volumes = controller.volumes,
            currentPath = controller.currentPath,
            volumeFor = controller::volumeFor,
            onNavigate = controller::navigate,
            width = controller.navWidth,
            onResize = { dp -> controller.resizeNav(dp, rtlNow) },
            onResizeDone = controller::saveNavWidth,
            groupOrder = controller.navOrder,
            hiddenGroups = controller.navHidden,
            onMoveGroup = controller::moveNavGroup,
            onHideGroup = controller::hideNavGroup,
            onShowGroup = controller::showNavGroup,
        ),
        emptyText = controller.error?.let { stringResource(R.string.folder_error) }
            ?: if (searching) searchEmpty else stringResource(R.string.folder_empty),
    )
    if (bridge != null && controller.selection.isNotEmpty()) {
        PaneDragChip(
            count = controller.selection.size,
            modifier = Modifier.align(androidx.compose.ui.Alignment.BottomCenter),
            onDropAt = { point -> bridge.drop(controller.selection.toList(), point, paneId) },
        )
    }
    }
    }

    transferUi?.let { ui ->
        if (transferMinimized && pending == null && pendingError == null) TransferChip(transferPercent(ui.progress), paused) { transferMinimized = false }
        else TransferProgressDialog(
            ui, paused,
            onTogglePause = { paused = !paused; pauseFlag.set(paused) },
            onCancel = { cancelFlag.set(true); pauseFlag.set(false) },
            onMinimize = { transferMinimized = true },
        )
    }
    pending?.let { pc ->
        ConflictDialogs(pc.conflict, pc.conflict.totalItems, controller.clipboardIsCut) { answer ->
            pending = null
            pc.answer.complete(answer?.let { ConflictDecision(it.choice, it.applyToAll, it.skipIdentical) })
        }
    }

    pendingError?.let { pe ->
        ExplorerDialog(
            title = stringResource(R.string.dlg_error_title),
            onDismissRequest = { pendingError = null; pe.answer.complete(ErrorChoice.CANCEL) },
            buttons = {
                ExplorerDialogButton(stringResource(R.string.dlg_try_again), { pendingError = null; pe.answer.complete(ErrorChoice.TRY_AGAIN) }, isDefault = true)
                ExplorerDialogButton(stringResource(R.string.dlg_skip), { pendingError = null; pe.answer.complete(ErrorChoice.SKIP) })
                ExplorerDialogButton(stringResource(R.string.dlg_cancel), { pendingError = null; pe.answer.complete(ErrorChoice.CANCEL) })
            },
        ) {
            Text(stringResource(R.string.transfer_error_body, pe.item.name), style = FluentTheme.typography.body, color = FluentTheme.colors.textPrimary)
        }
    }

    // A local composable of its own: one function holding every dialog would exceed the JVM's 64 KB method limit.
    @Composable fun DialogHost() {
    when (val d = dialog) {
        Dialog.Properties -> PropertiesDialog(
            provider, controller.selection.toList(), controller.currentPath,
            onApply = { path, newName, readOnly ->
                scope.launch {
                    val error = withContext(Dispatchers.IO) {
                        // Android may refuse (system folders, some storage); say so instead of pretending it worked.
                        val roFailed = readOnly?.let { ro ->
                            File(path).setWritable(!ro)
                            File(path).canWrite() == ro
                        } ?: false
                        newName?.let { controller.renameTo(path, it) } ?: if (roFailed) readOnlyFailed else null
                    }
                    controller.refresh()
                    if (error != null) dialog = Dialog.Error(error)
                }
            },
            onClose = { dialog = null },
        )
        Dialog.Options -> FolderOptionsDialog(
            current = FolderOptions(controller.startPage, controller.showHidden, controller.hideExtensions, controller.showStatusBar, controller.useIndex, TabRestore.enabled(settings), compactRows),
            indexCount = remember { controller.indexSize() },
            indexCoverage = remember { controller.indexCoverage() },
            onClearIndex = controller::clearIndex,
            onClearHistory = controller::clearRecentSearches,
            onApply = { o ->
                controller.changeStartPage(o.startPage); controller.changeShowHidden(o.showHidden)
                controller.changeHideExtensions(o.hideExtensions); controller.changeShowStatusBar(o.showStatusBar)
                controller.changeUseIndex(o.useIndex)
                settings.putBool(TabRestore.ENABLED, o.restoreTabs)
                compactRows = o.compactRows; settings.putBool("compactRows", o.compactRows)
                if (o.restoreTabs) TabRestore.save(settings, tabs.map { it.currentPath }, tabIndex)
            },
            onClose = { dialog = null },
        )
        is Dialog.ArchivePassword -> ArchivePasswordDialog(
            name = File(d.zip).name, wrong = d.wrong,
            onOk = { pw -> dialog = null; startExtract(File(d.zip), File(d.dest), d.show, pw) },
            onClose = { dialog = null },
        )
        is Dialog.CompressOptions -> CompressOptionsDialog(
            defaultName = d.defaultName,
            onOk = { name, level, pw, format -> dialog = null; startCompress(name, level, pw, format) },
            onClose = { dialog = null },
        )
        is Dialog.Crypto -> {
            val wrongText = stringResource(R.string.fc_wrong)
            FileCryptoDialog(
                name = File(d.path).name,
                encrypting = d.encrypting,
                onOk = { pw ->
                    dialog = null
                    scope.launch {
                        val r = withContext(Dispatchers.IO) {
                            try { Result.success(if (d.encrypting) FileCrypto.encrypt(File(d.path), pw) else FileCrypto.decrypt(File(d.path), pw)) } catch (e: WrongPasswordException) { Result.failure(e) } catch (e: Exception) { Result.failure(e) }
                        }
                        controller.refresh()
                        r.onFailure { dialog = Dialog.Error(if (it is WrongPasswordException) wrongText else (it.message ?: wrongText)) }
                    }
                },
                onClose = { dialog = null },
            )
        }
        is Dialog.Extract -> ExtractDialog(
            zipName = File(d.zipPath).name,
            defaultDestination = File(File(d.zipPath).parentFile, Archives.baseName(FileSplit.baseOf(File(d.zipPath)) ?: File(d.zipPath).name)).path,
            onExtract = { dest, show ->
                dialog = null
                val destination = File(dest.trim())
                if (!destination.isAbsolute) dialog = Dialog.Error(archUnreadable)
                else startExtract(File(d.zipPath), destination, show)
            },
            onClose = { dialog = null },
        )
        is Dialog.Resume -> ClassicQuestionDialog(
            stringResource(R.string.resume_title),
            stringResource(if (d.entry.move) R.string.resume_q_move else R.string.resume_q_copy, d.entry.sources.size, d.entry.target.substringAfterLast('/').ifEmpty { d.entry.target }),
            {
                dialog = null
                startOp(OpKind.Copy, d.entry.move, d.entry.sources.first().substringBeforeLast('/'), d.entry.target, { l -> controller.resumeWith(d.entry, l) }) { controller.refresh() }
            },
            { dialog = null },
        )
        is Dialog.Network -> connections?.let { store ->
            NetworkDialog(
                initial = d.editId?.let(store::get),
                newId = store::newId,
                onSave = { saved ->
                    val isNew = store.get(saved.id) == null
                    (provider as? NetworkAwareProvider)?.disconnect(saved.id)
                    store.save(saved)
                    dialog = null
                    if (isNew) controller.navigate(saved.rootPath.trimEnd('/') + saved.startPath.let { if (it == "/") "" else it })
                    controller.refresh()
                },
                onClose = { dialog = null },
                onGoogleDrive = { dialog = Dialog.GoogleDrive },
                onDropbox = { dialog = Dialog.Dropbox },
                onOneDrive = { dialog = Dialog.OneDrive },
            )
        }
        is Dialog.GoogleDrive -> connections?.let { store ->
            GoogleDriveDialog(
                openUrl = { url -> appContext.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) },
                onConnected = { label, id, secret, refresh ->
                    val saved = NetworkConnection(store.newId(), label, NetworkProtocol.GDRIVE, id, 443, "", DriveCredentials.encode(secret, refresh))
                    store.save(saved)
                    dialog = null
                    controller.navigate(saved.rootPath)
                    controller.refresh()
                },
                onClose = { dialog = null },
            )
        }
        is Dialog.Dropbox -> connections?.let { store ->
            GoogleDriveDialog(
                openUrl = { url -> appContext.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) },
                onConnected = { label, id, _, refresh ->
                    val saved = NetworkConnection(store.newId(), label, NetworkProtocol.DROPBOX, id, 443, "", DriveCredentials.encode("", refresh))
                    store.save(saved); dialog = null; controller.navigate(saved.rootPath); controller.refresh()
                },
                onClose = { dialog = null },
                signIn = { id, _, open -> CloudAuth.dropbox(id.trim()).signIn(open = open) },
                title = R.string.db_title, steps = R.string.db_steps, defaultLabel = "Dropbox", withSecret = false,
            )
        }
        is Dialog.OneDrive -> connections?.let { store ->
            GoogleDriveDialog(
                openUrl = { url -> appContext.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) },
                onConnected = { label, id, _, refresh ->
                    val saved = NetworkConnection(store.newId(), label, NetworkProtocol.ONEDRIVE, id, 443, "", DriveCredentials.encode("", refresh))
                    store.save(saved); dialog = null; controller.navigate(saved.rootPath); controller.refresh()
                },
                onClose = { dialog = null },
                signIn = { id, _, open -> CloudAuth.oneDrive(id.trim()).signIn(open = open) },
                title = R.string.od_title, steps = R.string.od_steps, defaultLabel = "OneDrive", withSecret = false,
            )
        }
        is Dialog.Shizuku -> when (d.status) {
            ShizukuSupport.Status.READY -> ClassicQuestionDialog(
                stringResource(R.string.shz_title), stringResource(R.string.shz_ready),
                { connections?.save(NetworkConnection.shizuku(shizukuLabel)); dialog = null; controller.refresh() }, { dialog = null },
            )
            ShizukuSupport.Status.NEEDS_PERMISSION -> ClassicQuestionDialog(
                stringResource(R.string.shz_title), stringResource(R.string.shz_needs),
                { ShizukuSupport.request { dialog = Dialog.Shizuku(ShizukuSupport.status()) } }, { dialog = null },
            )
            ShizukuSupport.Status.DENIED -> ClassicMessageDialog(stringResource(R.string.shz_title), stringResource(R.string.shz_denied)) { dialog = null }
            ShizukuSupport.Status.OLD_VERSION -> ClassicMessageDialog(stringResource(R.string.shz_title), stringResource(R.string.shz_old)) { dialog = null }
            ShizukuSupport.Status.NOT_RUNNING -> ClassicMessageDialog(stringResource(R.string.shz_title), stringResource(R.string.shz_not_running)) { dialog = null }
        }
        is Dialog.Root -> if (d.checking) {
            ClassicMessageDialog(stringResource(R.string.root_title), stringResource(R.string.root_checking)) { dialog = null }
        } else ClassicQuestionDialog(
            stringResource(R.string.root_title), stringResource(R.string.root_warning),
            {
                dialog = Dialog.Root(true)
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { com.droidexplorer.storage.network.RootRemoteClient.isAvailable() }
                    if (ok) {
                        connections?.save(NetworkConnection.root(rootLabel))
                        dialog = null
                        controller.refresh()
                    } else {
                        dialog = Dialog.Error(rootDenied)
                    }
                }
            }, { dialog = null },
        )
        is Dialog.BulkRename -> BulkRenameDialog(
            items = d.items, siblings = d.siblings,
            onApply = { plans ->
                dialog = null
                scope.launch {
                    val error = withContext(Dispatchers.IO) { controller.bulkRename(plans) }
                    if (error != null) dialog = Dialog.Error(error)
                    controller.refresh()
                }
            },
            onClose = { dialog = null },
        )
        is Dialog.Compare -> CompareDialog(
            left = d.left, right = d.right,
            onReveal = { path -> dialog = null; controller.selectAndReveal(listOf(path)) },
            onClose = { dialog = null },
        )
        is Dialog.Cleanup -> CleanupDialog(
            root = d.root,
            toBin = controller.canBin(listOf(d.root)),
            onDelete = { paths -> controller.deletePaths(paths).also { controller.refresh() } },
            onClose = { dialog = null },
            ignored = settings.list("cleanupIgnore").toSet(),
            onIgnore = { paths -> settings.putList("cleanupIgnore", (settings.list("cleanupIgnore") + paths).distinct()) },
            onClearIgnored = { settings.putList("cleanupIgnore", emptyList()) },
        )
        is Dialog.Split -> SplitDialog(d.path, onDone = { controller.refresh() }, onClose = { dialog = null })
        is Dialog.Join -> JoinDialog(d.path, onDone = { controller.refresh() }, onClose = { dialog = null })
        is Dialog.Tasks -> TasksDialog(onClose = { dialog = null })
        Dialog.Music -> MusicLibraryDialog(
            settings = settings,
            loader = { MusicLibrary.load(appContext.contentResolver) },
            saveInto = controller.currentPath.takeIf { p -> !controller.inBin && p != THIS_DEVICE && p != HOME && !NetPath.isNet(p) && !Archives.isInside(p) && !controller.readOnlyHere && File(p).isDirectory },
            onPlay = { items, start -> dialog = Dialog.Player(items, start) },
            onSaved = { controller.refresh() },
            onClose = { dialog = null },
        )
        is Dialog.Terminal -> TerminalDialog(remember(d.start) { TerminalSession(d.start, tagStore, AutomationStore(settings), bin, ::openFile) }) { dialog = null }
        is Dialog.Automations -> AutomationsDialog(
            store = remember(settings) { AutomationStore(settings) }, tags = tagStore, currentFolder = controller.currentPath,
            downloads = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).path,
            pictures = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_PICTURES).path,
            onRan = { title, ok, detail -> activity.note("automation", if (ok) ActivityStatus.DONE else ActivityStatus.PARTIAL, title, detail); controller.refresh() },
            onClose = { dialog = null },
        )
        is Dialog.SelectPattern -> SelectPatternDialog(count = { controller.matching(it).size }, onSelect = { f, add -> controller.selectMatching(f, add) }, onClose = { dialog = null })
        is Dialog.CheckFile -> FileSecurityDialog(d.path, onClose = { dialog = null })
        is Dialog.ReadText -> ReadTextDialog(d.path, TextReader.default, alternate = TextReader.hebrew(java.io.File(appContext.filesDir, "ocr")), onCopy = { text -> (appContext.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager).setPrimaryClip(android.content.ClipData.newPlainText("text", text)) }, onClose = { dialog = null })
        is Dialog.ImagePrivacy -> ImagePrivacyDialog(d.path, onDone = { controller.refresh() }, onClose = { dialog = null })
        is Dialog.ArchiveTest -> ArchiveTestDialog(d.path, ::archiveText, { dialog = null })
        is Dialog.Accent -> AccentDialog(accent, onPick = { onAccent?.invoke(it) }, onClose = { dialog = null })
        is Dialog.UndoHistory -> UndoHistoryDialog(
            ops = controller.undoHistory,
            onUndo = { n ->
                dialog = null
                scope.launch {
                    val error = withContext(Dispatchers.IO) { controller.undoMany(n) }
                    controller.refresh()
                    if (error != null) dialog = Dialog.Error(error)
                }
            },
            onClose = { dialog = null },
        )
        is Dialog.Backup -> {
            DeviceBackupDialog(
                defaultTarget = android.os.Environment.getExternalStorageDirectory().path,
                candidates = listOf(android.os.Environment.DIRECTORY_DCIM, android.os.Environment.DIRECTORY_PICTURES, android.os.Environment.DIRECTORY_DOCUMENTS, android.os.Environment.DIRECTORY_DOWNLOADS, android.os.Environment.DIRECTORY_MUSIC, android.os.Environment.DIRECTORY_MOVIES).map { android.os.Environment.getExternalStoragePublicDirectory(it) },
                loadApps = { AppInventory.list(appContext.packageManager, false) },
                onInstall = { p -> dialog = null; onOpenFile(p) },
                onDone = { title, ok, detail -> activity.note("backup", if (ok) ActivityStatus.DONE else ActivityStatus.PARTIAL, title, detail); controller.refresh() },
                onClose = { dialog = null },
            )
        }
        is Dialog.Lock -> LockDialog(settings, lockGate) { dialog = null }
        is Dialog.Tags -> TagsDialog(tagStore, d.targets, onShow = { p ->
            dialog = null
            File(p).parent?.let { parent -> controller.navigate(parent); controller.selectAndReveal(listOf(p)) }
        }, onClose = { dialog = null })
        is Dialog.SystemFiles -> SystemFilesDialog(
            hasRoot = connections?.get(NetworkConnection.ROOT_ID) != null,
            onOpen = { dialog = null; controller.navigate(it) },
            onOpenWithRoot = { dialog = null; controller.navigate(com.droidexplorer.storage.network.NetPath.make(NetworkConnection.ROOT_ID, it)) },
            onClose = { dialog = null },
        )
        is Dialog.Font -> FontDialog(d.path, fontCollection, onOpen = { dialog = Dialog.Font(it) }) { dialog = null }
        is Dialog.Scheduled -> ScheduledDialog(
            store = scheduledStore,
            rules = remember(settings) { AutomationStore(settings) }, tags = tagStore,
            startFolder = controller.currentPath.takeIf { p -> !controller.inBin && p != THIS_DEVICE && p != HOME && !NetPath.isNet(p) && !Archives.isInside(p) && File(p).isDirectory },
            onChanged = { list, before -> runCatching { TaskScheduler.sync(appContext, list, before) } },
            onClose = { dialog = null },
        )
        is Dialog.Activity -> ActivityDialog(activity, settings) { dialog = null }
        is Dialog.Shortcuts -> ShortcutsDialog { dialog = null }
        is Dialog.ShortcutCheck -> {
            val pinned = remember { Shortcuts.pinned(appContext) }
            val gone = Shortcuts.broken(pinned) { File(it).isDirectory }
            val note = stringResource(R.string.sck_gone_message)
            ShortcutCheckDialog(pinned.size, gone.map { pinned.getValue(it) }, onDisable = { Shortcuts.disable(appContext, gone, note); dialog = null }, onClose = { dialog = null })
        }
        is Dialog.UpdatesCenter -> UpdatesCenterDialog(
            history = updateHistory, settings = settings, version = updater?.currentVersionName ?: "",
            saveInto = controller.currentPath.takeIf { p -> !controller.inBin && p != THIS_DEVICE && p != HOME && !NetPath.isNet(p) && !Archives.isInside(p) && File(p).isDirectory },
            onCheck = updater?.let { { dialog = Dialog.Update(null) } }, onSaved = { controller.refresh() }, onClose = { dialog = null },
        )
        is Dialog.Volumes -> StorageDevicesDialog(volumes, onOpen = { controller.navigate(it) }) { dialog = null }
        is Dialog.ShareChoice -> ExplorerDialog(
            title = stringResource(R.string.share_choice_title),
            onDismissRequest = { dialog = null },
            buttons = {
                Box(Modifier.testTag("share-android")) { ExplorerDialogButton(stringResource(R.string.share_with_android), { dialog = null; onShare(d.paths) }, isDefault = true) }
                Box(Modifier.testTag("share-droid")) { ExplorerDialogButton(stringResource(R.string.share_with_droid), { dialog = Dialog.WifiShareFiles(controller.currentPath, d.paths.map { File(it).name }.toSet()) }) }
            },
        ) { Text(stringResource(R.string.share_choice_text, d.paths.size)) }
        is Dialog.WifiShareFiles -> WifiShareDialog(folder = d.folder, onlyNames = d.names) { dialog = null }
        is Dialog.WifiShare -> WifiShareDialog(
            folder = controller.currentPath.takeIf { p -> !controller.inBin && p != THIS_DEVICE && !NetPath.isNet(p) && !Archives.isInside(p) && File(p).isDirectory },
        ) { dialog = null }
        is Dialog.Apps -> AppsDialog(
            saveInto = controller.currentPath.takeIf { p -> !controller.inBin && p != THIS_DEVICE && !NetPath.isNet(p) && !Archives.isInside(p) && !controller.readOnlyHere && File(p).isDirectory },
            onExtracted = { controller.refresh() },
            onClose = { dialog = null },
        )
        is Dialog.Sync -> SyncDialog(d.left, d.right, onDone = { controller.refresh() }, onClose = { dialog = null })
        is Dialog.Downloads -> DownloadsDialog(
            queue = downloads,
            settings = settings,
            saveInto = controller.currentPath.takeIf { p -> !controller.inBin && p != THIS_DEVICE && !NetPath.isNet(p) && !Archives.isInside(p) && !controller.readOnlyHere && File(p).isDirectory },
            onClose = { dialog = null },
        )
        Dialog.Settings -> SettingsDialog(settingsItems(actions), onClose = { dialog = null })
        Dialog.Tools -> ToolsDialog(
            entries = toolEntries(actions),
            recents = settings.list("toolRecents"),
            onUsed = { id -> settings.putList("toolRecents", pushRecentTool(settings.list("toolRecents"), id)) },
            onClose = { dialog = null },
        )
        is Dialog.DeviceInfo -> DeviceInfoDialog(
            saveInto = controller.currentPath.takeIf { p -> !controller.inBin && p != THIS_DEVICE && !NetPath.isNet(p) && !Archives.isInside(p) && !controller.readOnlyHere && File(p).isDirectory },
            onSaved = { controller.refresh() },
            onClose = { dialog = null },
        )
        is Dialog.Apk -> ApkDialog(d.path, onInstall = { p -> onOpenFile(p) }, onInstallBundle = { p ->
            val r = BundleInstall.install(appContext, File(p)) { res -> android.os.Handler(android.os.Looper.getMainLooper()).post { android.widget.Toast.makeText(appContext, if (res == "done") appContext.getString(R.string.apk_bundle_done) else appContext.getString(R.string.apk_bundle_failed, res), android.widget.Toast.LENGTH_LONG).show() } }
            if (r != "started" && r != "needs-permission") android.widget.Toast.makeText(appContext, appContext.getString(R.string.apk_bundle_failed, r), android.widget.Toast.LENGTH_LONG).show()
        }, onClose = { dialog = null })
        is Dialog.Analyze -> AnalysisDialog(
            root = d.root,
            history = remember(settings) { UsageHistory(settings) },
            onOpenFolder = { dialog = null; controller.navigate(it) },
            onReveal = { path ->
                dialog = null
                controller.navigate(path.substringBeforeLast('/'))
                controller.selectAndReveal(listOf(path))
            },
            onClose = { dialog = null },
        )
        is Dialog.Duplicates -> DuplicatesDialog(
            roots = d.roots,
            toBin = controller.canBin(d.roots.take(1)),
            onDelete = { paths -> controller.deletePaths(paths).also { controller.refresh() } },
            onClose = { dialog = null },
            similar = d.similar,
        )
        is Dialog.RemoveNetwork -> ClassicQuestionDialog(
            stringResource(R.string.net_remove), stringResource(R.string.net_remove_q, connections?.get(d.id)?.label.orEmpty()),
            {
                dialog = null
                (provider as? NetworkAwareProvider)?.disconnect(d.id)
                connections?.remove(d.id)
                controller.clearSelection(); controller.refresh()
            }, { dialog = null },
        )
        is Dialog.Update -> updater?.let { UpdateDialog(it, d.initial, updateHistory) { dialog = null } }
        is Dialog.Delete -> DeleteConfirmDialog(
            items = controller.items.filter { it.path in controller.selection },
            onYes = { dialog = null; runOp { controller.deleteSelected(permanent = true) } },
            onNo = { dialog = null },
        )
        Dialog.EmptyBin -> ClassicQuestionDialog(
            stringResource(R.string.empty_bin_title), stringResource(R.string.empty_bin_q),
            { dialog = null; runOp(controller::emptyBin) }, { dialog = null },
        )
        is Dialog.Viewer -> ImageViewer(
            images = d.images,
            startIndex = d.start,
            canDelete = controller.canBin(d.images.take(1)),
            onDelete = { p -> scope.launch { withContext(Dispatchers.IO) { controller.deletePaths(listOf(p)) }; controller.refresh() } },
            onClose = { dialog = null },
            onShare = { p -> onShare(listOf(p)) },
        )
        is Dialog.Player -> MediaPlayerDialog(d.items, d.start, settings) { dialog = null }
        is Dialog.Pdf -> PdfViewer(d.path, settings) { dialog = null }
        is Dialog.Editor -> TextEditor(d.path) { dialog = null; uploadBack(d.path); controller.refresh() }
        is Dialog.Error -> {
            androidx.compose.runtime.LaunchedEffect(d) { AppLog.error("ui", d.message) }
            ClassicMessageDialog(stringResource(R.string.dlg_error_title), d.message) { dialog = null }
        }
        is Dialog.Diagnostics -> DiagnosticsDialog(
            versionName = updater?.currentVersionName ?: "",
            saveInto = controller.currentPath.takeIf { p -> !controller.inBin && p != THIS_DEVICE && !NetPath.isNet(p) && !Archives.isInside(p) && !controller.readOnlyHere && File(p).isDirectory },
            onSaved = { controller.refresh() },
            onClose = { dialog = null },
        )
        is Dialog.PathError -> FluentContentDialog(
            title = stringResource(R.string.dlg_error_title),
            onDismissRequest = { dialog = null },
            primaryText = stringResource(R.string.dlg_ok),
            onPrimary = { dialog = null },
        ) {
            Text(d.message, style = FluentTheme.typography.body, color = FluentTheme.colors.textPrimary)
        }
        is Dialog.ConfirmExtension -> ClassicQuestionDialog(
            title = stringResource(R.string.cmd_rename),
            question = stringResource(R.string.rename_ext_body),
            onYes = { dialog = null; doRename(d.path, d.newName) },
            onNo = { dialog = null; controller.cancelRename() },
        )
        null -> Unit
    }
    }
    DialogHost()
}

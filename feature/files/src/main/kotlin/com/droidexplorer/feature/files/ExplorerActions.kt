package com.droidexplorer.feature.files

/** Everything the Explorer screen can ask its host to do. Defaults make the screen usable as a static preview. */
data class ExplorerActions(
    val canBack: Boolean = false,
    val canForward: Boolean = false,
    val canUp: Boolean = false,
    val onBack: () -> Unit = {},
    val onForward: () -> Unit = {},
    val onUp: () -> Unit = {},
    val onRefresh: () -> Unit = {},
    val onOpen: (ExplorerItem) -> Unit = {},
    val onToggleSelect: (ExplorerItem) -> Unit = {},
    val onCrumb: (Int) -> Unit = {},
    val editablePath: String? = null,
    val onPathSubmit: (String) -> Unit = {},
    val onMenu: (() -> Unit)? = null,
    val canPaste: Boolean = false,
    val sortKey: com.droidexplorer.storage.api.SortKey = com.droidexplorer.storage.api.SortKey.NAME,
    val sortAscending: Boolean = true,
    val onNewFolder: () -> Unit = {},
    /** Creates an empty file of the given kind ("txt", "md" or "json") here; null where files cannot be created (network, archives, bin). */
    val onNewFile: ((String) -> Unit)? = null,
    val onCut: () -> Unit = {},
    val onCopy: () -> Unit = {},
    val onPaste: () -> Unit = {},
    val onRename: () -> Unit = {},
    /** Non-null in a normal folder on the device: looks for identical files in it (or in the selected folders). */
    val onFindDuplicates: (() -> Unit)? = null,
    val onFindSimilar: (() -> Unit)? = null,
    /** Non-null in a normal folder on the device: shows what takes the space in it. */
    val onAnalyze: (() -> Unit)? = null,
    /** Set while the home screen is shown; it replaces the file list. */
    val home: HomeModel? = null,
    /** Always available: self-tests, error history and the support report. */
    val onDiagnostics: (() -> Unit)? = null,
    /** Non-null when one local APK (or APK bundle) is selected: shows what it is and offers to install it. */
    val onApkInfo: (() -> Unit)? = null,
    /** Always available: facts about this device. */
    val onDeviceInfo: (() -> Unit)? = null,
    /** Always available: the download manager. */
    val onDownloads: (() -> Unit)? = null,
    /** Non-null when exactly two local folders are selected: backs up or syncs the first into the second. */
    val onSync: (() -> Unit)? = null,
    /** Always available: the installed-apps manager. */
    val onApps: (() -> Unit)? = null,
    val onTasks: (() -> Unit)? = null,
    val onSystemFiles: (() -> Unit)? = null,
    val onTags: (() -> Unit)? = null,
    val onLock: (() -> Unit)? = null,
    val onAutomations: (() -> Unit)? = null,
    val onBackup: (() -> Unit)? = null,
    val onUndoHistory: (() -> Unit)? = null,
    val onAccent: (() -> Unit)? = null,
    val onTerminal: (() -> Unit)? = null,
    val onMusic: (() -> Unit)? = null,
    val onFonts: (() -> Unit)? = null,
    val onScheduled: (() -> Unit)? = null,
    val onActivity: (() -> Unit)? = null,
    val activityUnread: Int = 0,
    val onUpdatesCenter: (() -> Unit)? = null,
    /** Non-null when one local file is selected: cuts it into parts. */
    val onSplit: (() -> Unit)? = null,
    /** Non-null when a local "name.ext.001" style part is selected: joins the parts. */
    val onJoin: (() -> Unit)? = null,
    /** Non-null in a normal folder on the device: finds empty folders, empty files and leftovers to clear. */
    val onCleanup: (() -> Unit)? = null,
    /** Non-null when exactly two local files or two local folders are selected. */
    val onCompare: (() -> Unit)? = null,
    /** Non-null when two or more items are selected and can be renamed together. */
    val onBulkRename: (() -> Unit)? = null,
    val onShare: () -> Unit = {},
    val onDelete: () -> Unit = {},
    /** Null when this screen cannot split; otherwise toggles the second pane. */
    val onToggleSplit: (() -> Unit)? = null,
    val splitOn: Boolean = false,
    /** Shift+Delete: delete for good, skipping the recycle bin. */
    val onDeletePermanent: () -> Unit = {},
    /** True while the Recycle Bin itself is open: the command bar then offers Restore and Empty. */
    val inBin: Boolean = false,
    val onRestore: () -> Unit = {},
    val onEmptyBin: () -> Unit = {},
    val onSort: (com.droidexplorer.storage.api.SortKey, Boolean) -> Unit = { _, _ -> },
    val viewMode: ViewMode = ViewMode.Details,
    val onViewMode: (ViewMode) -> Unit = {},
    val groupBy: GroupBy = GroupBy.Date,
    val onGroupBy: (GroupBy) -> Unit = {},
    val showHidden: Boolean = false,
    val onShowHidden: (Boolean) -> Unit = {},
    /** Details columns the person switched off ("modified", "type", "size"); the Name column is always shown. */
    val hiddenColumns: Set<String> = emptySet(),
    val onToggleColumn: (String) -> Unit = {},
    /** Non-null on pages where a network location can be added ("This device"). */
    val onAddNetwork: (() -> Unit)? = null,
    /** Non-null on "This device" when the phone may have root access and it is not switched on yet. */
    val onAddRoot: (() -> Unit)? = null,
    /** Non-null: offers connecting the whole file system through the Shizuku app. */
    val onAddShizuku: (() -> Unit)? = null,
    /** Set when exactly one saved network location is selected. */
    val selectedNetworkId: String? = null,
    val onEditNetwork: () -> Unit = {},
    val onRemoveNetwork: () -> Unit = {},
    val showDetailsPane: Boolean = false,
    val onShowDetailsPane: (Boolean) -> Unit = {},
    val showPreviewPane: Boolean = false,
    val onShowPreviewPane: (Boolean) -> Unit = {},
    val showCheckboxes: Boolean = false,
    val onShowCheckboxes: (Boolean) -> Unit = {},
    val hideExtensions: Boolean = false,
    val onHideExtensions: (Boolean) -> Unit = {},
    val onOptions: () -> Unit = {},
    /** The current folder cannot be changed (inside an archive): editing commands are greyed out. */
    val readOnly: Boolean = false,
    val onCompress: () -> Unit = {},
    val onCompressOptions: (() -> Unit)? = null,
    /** Encrypt or decrypt the single selected file; the label tells which. */
    val onCrypto: (() -> Unit)? = null,
    val cryptoDecrypts: Boolean = false,
    /** True when the single selected file is a .zip, which can be extracted. */
    val canExtract: Boolean = false,
    val onExtract: () -> Unit = {},
    /** Extracts the selected archive at once, without the dialog: into a folder named after it, or (true) straight into this folder. */
    val onExtractQuick: ((here: Boolean) -> Unit)? = null,
    val onTestArchive: (() -> Unit)? = null,
    /** Set when the one selected file is a JPEG: opens "remove private info". */
    val onImagePrivacy: (() -> Unit)? = null,
    /** Non-null when one picture is selected: reads the text in it. */
    val onReadText: (() -> Unit)? = null,
    val onCheckFile: (() -> Unit)? = null,
    val onPinShortcut: (() -> Unit)? = null,
    val showStatusBar: Boolean = true,
    /** The shown list is a search that hit its 2000-result limit. */
    val searchLimited: Boolean = false,
    /** Opens "About and updates"; null hides the menu item (previews). */
    val onAbout: (() -> Unit)? = null,
    /** Non-null: shows the Tools button on the command bar and opens the Tools screen. */
    val onTools: (() -> Unit)? = null,
    /** Non-null: shows "Settings" in the More menu and opens the Settings page. */
    val onSettings: (() -> Unit)? = null,
    /** Tab titles of the window; null shows a single static tab (previews). */
    val tabTitles: List<String>? = null,
    val selectedTab: Int = 0,
    val onSelectTab: (Int) -> Unit = {},
    val onCloseTab: (Int) -> Unit = {},
    val onNewTab: () -> Unit = {},
    val onDuplicateTab: (Int) -> Unit = {},
    val onCloseOtherTabs: (Int) -> Unit = {},
    val onCloseTabsToRight: (Int) -> Unit = {},
    /** Text of the Undo command ("Undo Rename"), or null when there is nothing to undo. */
    val undoLabel: String? = null,
    val onUndo: () -> Unit = {},
    /** Text of the Redo command ("Redo Rename"), or null when there is nothing to redo. */
    val redoLabel: String? = null,
    val onRedo: () -> Unit = {},
    /** Whether the single selected folder is a favorite; null when the selection is not a single folder. */
    val selectedIsFavorite: Boolean? = null,
    val onToggleFavorite: () -> Unit = {},
    val onSelectAll: () -> Unit = {},
    val onSelectNone: () -> Unit = {},
    val onInvertSelection: () -> Unit = {},
    val onSelectPattern: (() -> Unit)? = null,
    val query: String = "",
    val onQuery: (String) -> Unit = {},
    val searchHint: String? = null,
    val savedSearches: List<String> = emptyList(),
    val recentSearches: List<String> = emptyList(),
    val searchSaved: Boolean = false,
    val onToggleSaveSearch: () -> Unit = {},
    val onApplySearch: (String) -> Unit = {},
    val onRemoveSavedSearch: (String) -> Unit = {},
    val renamingPath: String? = null,
    val onRenameCommit: (String, String) -> Unit = { _, _ -> },
    val onRenameCancel: () -> Unit = {},
    /** Filled in by the screen from the item list. */
    val selectedCount: Int = 0,
    val singleIsFolder: Boolean = false,
    val onOpenWith: () -> Unit = {},
    val onCopyPath: () -> Unit = {},
    val onCopyName: () -> Unit = {},
    /** Set while searching with one item selected: opens the folder that holds it. */
    val onShowInFolder: (() -> Unit)? = null,
    val onProperties: () -> Unit = {},
    val onOpenSelected: () -> Unit = {},
    /** Null when no terminal app (Termux) is installed. */
    val onOpenTerminal: (() -> Unit)? = null,
    val onShowShortcuts: () -> Unit = {},
    /** "Open in new tab" for a single selected folder; null when tabs are not available. */
    val onOpenInNewTab: (() -> Unit)? = null,
)

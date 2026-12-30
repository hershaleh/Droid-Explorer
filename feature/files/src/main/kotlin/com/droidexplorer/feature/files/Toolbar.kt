package com.droidexplorer.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.storage.api.SortKey
import com.droidexplorer.ui.design.FluentShapes
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ButtonStyle
import com.droidexplorer.ui.design.controls.FluentButton
import com.droidexplorer.ui.design.controls.FluentDropdownMenu
import com.droidexplorer.ui.design.controls.FluentMenuDivider
import com.droidexplorer.ui.design.controls.FluentMenuHeader
import com.droidexplorer.ui.design.controls.FluentMenuItem
import com.droidexplorer.ui.design.controls.FluentTextBox
import com.droidexplorer.ui.design.icons.FluentIcon
import com.droidexplorer.ui.design.icons.FluentIcons

@Composable
private fun ToolbarIconButton(icon: FluentIcons, enabled: Boolean = true, label: String? = null, onClick: () -> Unit = {}) {
    FluentButton(
        onClick = onClick,
        style = ButtonStyle.Subtle,
        enabled = enabled,
        contentPadding = PaddingValues(8.dp),
        modifier = Modifier.size(32.dp).then(
            if (label != null) Modifier.semantics { contentDescription = label } else Modifier,
        ),
    ) {
        FluentIcon(icon, size = 16.dp)
    }
}

/** Back, forward, up and refresh buttons, the breadcrumb address bar and the search box. */
@Composable
fun ExplorerToolbar(
    showSearchBox: Boolean,
    modifier: Modifier = Modifier,
    actions: ExplorerActions = ExplorerActions(),
    crumbs: List<String>? = null,
) {
    var searchOpen by remember { mutableStateOf(false) }
    val hint = actions.searchHint ?: stringResource(R.string.search_hint)
    if (searchOpen && !showSearchBox) {
        // Phone: the search box takes over the whole row until it is closed.
        val focus = remember { FocusRequester() }
        LaunchedEffect(Unit) { focus.requestFocus() }
        Row(
            modifier = modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ToolbarIconButton(FluentIcons.Close, true, stringResource(R.string.close)) {
                searchOpen = false
                actions.onQuery("")
            }
            FluentTextBox(
                value = actions.query,
                onValueChange = actions.onQuery,
                placeholder = hint,
                modifier = Modifier.weight(1f).focusRequester(focus).testTag("search-input"),
                trailing = { SearchOptionsButton(actions) },
            )
        }
        return
    }
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        actions.onMenu?.let { ToolbarIconButton(FluentIcons.Menu, true, stringResource(R.string.menu), it) }
        ToolbarIconButton(FluentIcons.Back, actions.canBack, stringResource(R.string.back), actions.onBack)
        ToolbarIconButton(FluentIcons.Forward, actions.canForward, stringResource(R.string.forward), actions.onForward)
        ToolbarIconButton(FluentIcons.Up, actions.canUp, stringResource(R.string.up), actions.onUp)
        ToolbarIconButton(FluentIcons.Refresh, true, stringResource(R.string.refresh), actions.onRefresh)
        Spacer(Modifier.width(4.dp))
        AddressBar(Modifier.weight(1f), crumbs, actions.onCrumb, actions.editablePath, actions.onPathSubmit)
        Spacer(Modifier.width(6.dp))
        if (showSearchBox) {
            FluentTextBox(
                value = actions.query,
                onValueChange = actions.onQuery,
                placeholder = hint,
                modifier = Modifier.width(280.dp).testTag("search-input"),
                trailing = { SearchOptionsButton(actions) },
            )
        } else {
            ToolbarIconButton(FluentIcons.Search, true, stringResource(R.string.search)) { searchOpen = true }
        }
    }
}

/**
 * Windows 11 address bar: folder glyph, breadcrumb segments separated by chevrons, history chevron.
 * Tapping the chevron (or the empty space) switches to a text box with the full path, as in Windows.
 */
@Composable
fun AddressBar(
    modifier: Modifier = Modifier,
    crumbs: List<String>? = null,
    onCrumb: (Int) -> Unit = {},
    editablePath: String? = null,
    onPathSubmit: (String) -> Unit = {},
) {
    val c = FluentTheme.colors
    val segments = crumbs ?: listOf(
        stringResource(R.string.addr_this_device),
        stringResource(R.string.addr_internal),
        stringResource(R.string.nav_downloads),
    )
    var editing by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val context = androidx.compose.ui.platform.LocalContext.current
    val canEdit = editablePath != null
    if (editing && editablePath != null) {
        // The whole path starts selected (blue) so Delete or typing replaces it; a second tap edits normally.
        var text by remember(editablePath) { mutableStateOf(TextFieldValue(editablePath, TextRange(0, editablePath.length))) }
        val focus = remember { FocusRequester() }
        var hadFocus by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) { focus.requestFocus() }
        FluentTextBox(
            value = text,
            onValueChange = { text = it },
            modifier = modifier
                .focusRequester(focus)
                .onFocusChanged { st ->
                    if (st.isFocused) hadFocus = true else if (hadFocus) editing = false
                }
                .testTag("address-input"),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go, keyboardType = KeyboardType.Uri),
            keyboardActions = KeyboardActions(onGo = { editing = false; onPathSubmit(text.text.trim()) }),
            leading = { FolderGlyph() },
        )
        return
    }
    Row(
        modifier = modifier
            .height(32.dp)
            .clip(FluentShapes.control)
            .background(c.controlFillInput, FluentShapes.control)
            .border(1.dp, c.controlStroke, FluentShapes.control)
            .then(
                if (canEdit) {
                    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
                    Modifier.combinedClickable(
                        indication = null,
                        interactionSource = remember { MutableInteractionSource() },
                        onLongClick = { menu = true },
                        onClick = { editing = true },
                    )
                } else Modifier,
            )
            .padding(horizontal = 8.dp)
            .testTag("address-bar"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FolderGlyph()
        Spacer(Modifier.width(4.dp))
        val crumbScroll = rememberScrollState()
        // Keep the current folder (the last crumb) visible, as Windows does when the path is long.
        LaunchedEffect(crumbScroll.maxValue) { crumbScroll.scrollTo(crumbScroll.maxValue) }
        Row(
            Modifier.weight(1f).horizontalScroll(crumbScroll),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            segments.forEachIndexed { i, label ->
                if (i > 0) FluentIcon(FluentIcons.ChevronRight, tint = c.textSecondary, size = 10.dp)
                Box(
                    Modifier.clip(FluentShapes.control)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = androidx.compose.material3.ripple(color = c.textPrimary),
                        ) { onCrumb(i) }
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                        .testTag("crumb-$i"),
                ) {
                    Text(label, style = FluentTheme.typography.body, color = c.textPrimary, maxLines = 1)
                }
            }
        }
        val editLabel = stringResource(R.string.address_edit)
        Box(
            Modifier
                .size(width = 28.dp, height = 32.dp)
                .clickable(enabled = canEdit) { editing = true }
                .semantics { contentDescription = editLabel }
                .testTag("address-edit"),
            contentAlignment = Alignment.Center,
        ) {
            FluentIcon(FluentIcons.ChevronDown, tint = c.textSecondary, size = 10.dp)
        }
        // Windows' address-bar menu (right-click): edit the address, or copy it as text.
        com.droidexplorer.ui.design.controls.FluentDropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            com.droidexplorer.ui.design.controls.FluentMenuItem(stringResource(R.string.address_edit_address), { menu = false; editing = true })
            com.droidexplorer.ui.design.controls.FluentMenuItem(stringResource(R.string.address_copy), {
                menu = false
                editablePath?.let {
                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("path", it))
                }
            })
        }
    }
}

@Composable
private fun CommandDivider() {
    Box(
        Modifier
            .padding(horizontal = 6.dp)
            .width(1.dp)
            .height(20.dp)
            .background(FluentTheme.colors.controlStrokeSecondary),
    )
}

@Composable
private fun CommandIcon(icon: FluentIcons, enabled: Boolean = true, label: String? = null, onClick: () -> Unit = {}) {
    ToolbarIconButton(icon, enabled, label, onClick)
}

@Composable
private fun CommandLabeled(
    icon: FluentIcons,
    label: String,
    showLabel: Boolean,
    chevron: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit = {},
) {
    FluentButton(
        onClick = onClick,
        enabled = enabled,
        style = ButtonStyle.Subtle,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 5.dp),
    ) {
        FluentIcon(icon, size = 16.dp)
        if (showLabel) Text(label, style = FluentTheme.typography.body)
        if (chevron) FluentIcon(FluentIcons.ChevronDown, size = 10.dp)
    }
}

@Composable
private fun NewMenu(actions: ExplorerActions, enabled: Boolean) {
    var open by remember { mutableStateOf(false) }
    val onFile = actions.onNewFile
    Box {
        CommandLabeled(FluentIcons.Add, stringResource(R.string.cmd_new), showLabel = true, chevron = onFile != null, enabled = enabled, onClick = { if (onFile == null) actions.onNewFolder() else open = true })
        if (onFile != null) FluentDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            FluentMenuItem(stringResource(R.string.new_folder_item), { open = false; actions.onNewFolder() }, icon = FluentIcons.Add)
            FluentMenuDivider()
            FluentMenuItem(stringResource(R.string.new_text_item), { open = false; onFile("txt") })
            FluentMenuItem(stringResource(R.string.new_md_item), { open = false; onFile("md") })
            FluentMenuItem(stringResource(R.string.new_json_item), { open = false; onFile("json") })
        }
    }
}

@Composable
private fun SortMenu(actions: ExplorerActions, showLabel: Boolean) {
    var open by remember { mutableStateOf(false) }
    Box {
        CommandLabeled(FluentIcons.Sort, stringResource(R.string.cmd_sort), showLabel, chevron = true) { open = true }
        FluentDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            FluentMenuHeader(stringResource(R.string.menu_sort_by))
            val keys = listOf(
                SortKey.NAME to R.string.col_name,
                SortKey.MODIFIED to R.string.col_modified,
                SortKey.TYPE to R.string.col_type,
                SortKey.SIZE to R.string.col_size,
            )
            keys.forEach { (key, label) ->
                FluentMenuItem(
                    text = stringResource(label),
                    checked = actions.sortKey == key,
                    onClick = { open = false; actions.onSort(key, actions.sortAscending) },
                )
            }
            FluentMenuDivider()
            FluentMenuItem(stringResource(R.string.sort_asc), { open = false; actions.onSort(actions.sortKey, true) }, checked = actions.sortAscending)
            FluentMenuItem(stringResource(R.string.sort_desc), { open = false; actions.onSort(actions.sortKey, false) }, checked = !actions.sortAscending)
            FluentMenuDivider()
            FluentMenuHeader(stringResource(R.string.menu_group_by))
            FluentMenuItem(stringResource(R.string.group_none), { open = false; actions.onGroupBy(GroupBy.None) }, checked = actions.groupBy == GroupBy.None)
            FluentMenuItem(stringResource(R.string.col_modified), { open = false; actions.onGroupBy(GroupBy.Date) }, checked = actions.groupBy == GroupBy.Date)
            FluentMenuItem(stringResource(R.string.col_type), { open = false; actions.onGroupBy(GroupBy.Type) }, checked = actions.groupBy == GroupBy.Type)
            FluentMenuItem(stringResource(R.string.col_size), { open = false; actions.onGroupBy(GroupBy.Size) }, checked = actions.groupBy == GroupBy.Size)
            FluentMenuItem(stringResource(R.string.col_name), { open = false; actions.onGroupBy(GroupBy.Name) }, checked = actions.groupBy == GroupBy.Name)
        }
    }
}

@Composable
private fun ViewMenu(actions: ExplorerActions, showLabel: Boolean) {
    var open by remember { mutableStateOf(false) }
    Box {
        CommandLabeled(FluentIcons.View, stringResource(R.string.cmd_view), showLabel, chevron = true) { open = true }
        FluentDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            listOf(
                ViewMode.Icons to R.string.view_icons,
                ViewMode.List to R.string.view_list,
                ViewMode.Details to R.string.view_details,
                ViewMode.Tiles to R.string.view_tiles,
                ViewMode.Content to R.string.view_content,
                ViewMode.Gallery to R.string.view_gallery,
            ).forEach { (mode, label) ->
                FluentMenuItem(stringResource(label), { open = false; actions.onViewMode(mode) }, checked = actions.viewMode == mode)
            }
            FluentMenuDivider()
            FluentMenuItem(
                stringResource(R.string.show_hidden),
                { open = false; actions.onShowHidden(!actions.showHidden) },
                checked = actions.showHidden,
            )
            FluentMenuItem(
                stringResource(R.string.show_details_pane),
                { open = false; actions.onShowDetailsPane(!actions.showDetailsPane) },
                checked = actions.showDetailsPane,
            )
            FluentMenuItem(
                stringResource(R.string.show_preview_pane),
                { open = false; actions.onShowPreviewPane(!actions.showPreviewPane) },
                checked = actions.showPreviewPane,
            )
            FluentMenuItem(
                stringResource(R.string.show_checkboxes),
                { open = false; actions.onShowCheckboxes(!actions.showCheckboxes) },
                checked = actions.showCheckboxes,
            )
            actions.onToggleSplit?.let { toggle ->
                FluentMenuItem(stringResource(R.string.split_view), { open = false; toggle() }, checked = actions.splitOn)
            }
        }
    }
}

@Composable
private fun MoreMenu(actions: ExplorerActions) {
    var open by remember { mutableStateOf(false) }
    val label = stringResource(R.string.cmd_more)
    Box {
        ToolbarIconButton(FluentIcons.More, true, label) { open = true }
        ExplorerContextMenu(ContextKind.More, open, { open = false }, actions)
    }
}

/**
 * Windows 11 command bar: "New" with label, icon-only Cut/Copy/Paste/Rename/Share/Delete,
 * then Sort and View, then "See more". Selection-dependent commands are disabled with no selection.
 * View and See-more stay disabled until their menus exist.
 */
@Composable
fun ExplorerCommandBar(
    hasSelection: Boolean,
    compact: Boolean,
    modifier: Modifier = Modifier,
    actions: ExplorerActions = ExplorerActions(),
    singleSelection: Boolean = hasSelection,
    interactive: Boolean = true,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (actions.inBin) {
            // The Recycle Bin: only what makes sense there, as in Windows (Restore, Empty, delete for good).
            CommandLabeled(FluentIcons.Undo, stringResource(R.string.cmd_restore), showLabel = true, chevron = false, enabled = hasSelection, onClick = actions.onRestore)
            CommandLabeled(FluentIcons.Delete, stringResource(R.string.cmd_empty_bin), showLabel = true, chevron = false, onClick = actions.onEmptyBin)
            CommandDivider()
            CommandIcon(FluentIcons.Delete, hasSelection, stringResource(R.string.cmd_delete), actions.onDelete)
            CommandDivider()
            SortMenu(actions, showLabel = !compact)
            ViewMenu(actions, showLabel = !compact)
            return@Row
        }
        NewMenu(actions, enabled = interactive && !actions.readOnly)
        CommandDivider()
        CommandIcon(FluentIcons.Cut, hasSelection && !actions.readOnly, stringResource(R.string.cmd_cut), actions.onCut)
        CommandIcon(FluentIcons.Copy, hasSelection, stringResource(R.string.cmd_copy), actions.onCopy)
        CommandIcon(FluentIcons.Paste, actions.canPaste, stringResource(R.string.cmd_paste), actions.onPaste)
        CommandIcon(FluentIcons.Rename, singleSelection && hasSelection && !actions.readOnly, stringResource(R.string.cmd_rename), actions.onRename)
        CommandIcon(FluentIcons.Share, hasSelection, stringResource(R.string.cmd_share), actions.onShare)
        CommandIcon(FluentIcons.Delete, hasSelection && !actions.readOnly, stringResource(R.string.cmd_delete), actions.onDelete)
        CommandDivider()
        SortMenu(actions, showLabel = !compact)
        ViewMenu(actions, showLabel = !compact)
        CommandDivider()
        actions.onTools?.let { CommandLabeled(FluentIcons.List, stringResource(R.string.menu_tools), showLabel = !compact, chevron = false, onClick = it) }
        MoreMenu(actions)
    }
}

/**
 * "Search options" like Windows: a drop-down inside the search box that adds kind, date and size filters
 * (written into the box as `kind:image`, `modified:today`, `size:>10mb`, which can also be typed by hand).
 */
@Composable
private fun SearchOptionsButton(actions: ExplorerActions) {
    val query = actions.query
    val onQuery = actions.onQuery
    var open by remember { mutableStateOf(false) }
    val c = FluentTheme.colors
    val label = stringResource(R.string.search_options)
    // Suggestions from earlier searches appear under the box while typing; picking one runs it.
    var dismissedFor by remember { mutableStateOf<String?>(null) }
    val suggestions = remember(query, actions.savedSearches, actions.recentSearches) {
        SearchQuery.suggestions(query, actions.savedSearches + actions.recentSearches)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Box {
            if (suggestions.isNotEmpty() && dismissedFor != query && !open) {
                androidx.compose.ui.window.Popup(
                    alignment = Alignment.BottomEnd,
                    onDismissRequest = { dismissedFor = query },
                    properties = androidx.compose.ui.window.PopupProperties(focusable = false),
                ) {
                    androidx.compose.foundation.layout.Column(
                        Modifier.width(260.dp).padding(top = 8.dp)
                            .background(c.layer, FluentShapes.overlay)
                            .border(1.dp, c.cardStroke, FluentShapes.overlay)
                            .testTag("search-suggestions"),
                    ) {
                        suggestions.forEach { e ->
                            Text(
                                searchLabel(e),
                                color = c.textPrimary,
                                maxLines = 1,
                                modifier = Modifier.fillMaxWidth()
                                    .clickable { dismissedFor = e.substringAfter('\t', ""); actions.onApplySearch(e) }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
            androidx.compose.foundation.layout.Box(
                Modifier.size(24.dp)
                    .clickable { open = true }
                    .semantics { contentDescription = label }
                    .testTag("search-options"),
                contentAlignment = Alignment.Center,
            ) { FluentIcon(FluentIcons.ChevronDown, size = 10.dp, tint = c.textSecondary) }
            FluentDropdownMenu(open, { open = false }) {
                @Composable
                fun filter(text: String, key: String, value: String) {
                    val on = SearchQuery.hasFilter(query, key, value)
                    FluentMenuItem(text, { onQuery(SearchQuery.withFilter(query, key, if (on) null else value)); open = false }, checked = on)
                }
                filter(stringResource(R.string.sf_kind_folder), "kind", "folder")
                filter(stringResource(R.string.sf_kind_image), "kind", "image")
                filter(stringResource(R.string.sf_kind_video), "kind", "video")
                filter(stringResource(R.string.sf_kind_audio), "kind", "audio")
                filter(stringResource(R.string.sf_kind_document), "kind", "document")
                filter(stringResource(R.string.sf_kind_text), "kind", "text")
                filter(stringResource(R.string.sf_kind_archive), "kind", "archive")
                filter(stringResource(R.string.sf_kind_app), "kind", "app")
                FluentMenuDivider()
                filter(stringResource(R.string.sf_date_today), "modified", "today")
                filter(stringResource(R.string.sf_date_week), "modified", "thisweek")
                filter(stringResource(R.string.sf_date_month), "modified", "thismonth")
                filter(stringResource(R.string.sf_date_year), "modified", "thisyear")
                FluentMenuDivider()
                filter(stringResource(R.string.sf_size_small), "size", "<1mb")
                filter(stringResource(R.string.sf_size_big), "size", ">10mb")
                filter(stringResource(R.string.sf_size_huge), "size", ">100mb")
                FluentMenuDivider()
                FluentMenuItem(stringResource(R.string.sf_in_contents), {
                    onQuery(SearchQuery.asContentSearch(query)); open = false
                })
                if (query.isNotBlank()) {
                    FluentMenuItem(
                        stringResource(if (actions.searchSaved) R.string.sf_unsave else R.string.sf_save),
                        { actions.onToggleSaveSearch(); open = false },
                    )
                }
                if (actions.savedSearches.isNotEmpty()) {
                    FluentMenuDivider()
                    actions.savedSearches.forEach { e ->
                        FluentMenuItem(searchLabel(e), { actions.onApplySearch(e); open = false })
                    }
                }
                if (actions.recentSearches.isNotEmpty()) {
                    FluentMenuDivider()
                    actions.recentSearches.forEach { e ->
                        FluentMenuItem(searchLabel(e), { actions.onApplySearch(e); open = false })
                    }
                }
                FluentMenuDivider()
                FluentMenuItem(stringResource(R.string.sf_clear), {
                    onQuery(listOf("kind", "modified", "size", "ext", "content").fold(query) { q, k -> SearchQuery.withFilter(q, k, null) })
                    open = false
                })
            }
        }
        FluentIcon(FluentIcons.Search, tint = c.textSecondary)
    }
}

/** "folder<TAB>query" shown as `query  —  folder name`. */
private fun searchLabel(entry: String): String {
    val folder = entry.substringBefore('\t').trimEnd('/').substringAfterLast('/')
    return entry.substringAfter('\t', "") + (if (folder.isNotEmpty()) "  —  $folder" else "")
}

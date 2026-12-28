package com.droidexplorer.feature.files

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import com.droidexplorer.storage.api.SortKey
import com.droidexplorer.ui.design.controls.FluentDropdownMenu
import com.droidexplorer.ui.design.controls.FluentMenuDivider
import com.droidexplorer.ui.design.controls.FluentMenuItem
import com.droidexplorer.ui.design.icons.FluentIcons

enum class ContextKind { EmptyArea, Item, More }

private enum class Page { Main, View, Sort, Group, Tools }

/**
 * The File Explorer right-click menus, reached on touch by a long press: on empty space ([ContextKind.EmptyArea]),
 * or a second long press on a selected item ([ContextKind.Item]). [ContextKind.More] is the "..." button: the
 * parts of both menus that are not already on the command bar. Only commands that work on Android are shown.
 */
@Composable
fun ExplorerContextMenu(kind: ContextKind, expanded: Boolean, onDismiss: () -> Unit, actions: ExplorerActions) {
    var page by remember(expanded) { mutableStateOf(Page.Main) }
    val hasSel = actions.selectedCount > 0
    val single = actions.selectedCount == 1
    fun run(block: () -> Unit): () -> Unit = { onDismiss(); block() }

    FluentDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        when (page) {
            Page.View -> {
                SubHeader(R.string.cmd_view) { page = Page.Main }
                listOf(
                    ViewMode.Icons to R.string.view_icons, ViewMode.List to R.string.view_list,
                    ViewMode.Details to R.string.view_details, ViewMode.Tiles to R.string.view_tiles,
                    ViewMode.Content to R.string.view_content, ViewMode.Gallery to R.string.view_gallery,
                ).forEach { (m, label) ->
                    FluentMenuItem(stringResource(label), run { actions.onViewMode(m) }, checked = actions.viewMode == m)
                }
            }
            Page.Sort -> {
                SubHeader(R.string.menu_sort_by) { page = Page.Main }
                listOf(SortKey.NAME to R.string.col_name, SortKey.MODIFIED to R.string.col_modified, SortKey.TYPE to R.string.col_type, SortKey.SIZE to R.string.col_size)
                    .forEach { (k, label) -> FluentMenuItem(stringResource(label), run { actions.onSort(k, actions.sortAscending) }, checked = actions.sortKey == k) }
                FluentMenuDivider()
                FluentMenuItem(stringResource(R.string.sort_asc), run { actions.onSort(actions.sortKey, true) }, checked = actions.sortAscending)
                FluentMenuItem(stringResource(R.string.sort_desc), run { actions.onSort(actions.sortKey, false) }, checked = !actions.sortAscending)
            }
            Page.Group -> {
                SubHeader(R.string.menu_group_by) { page = Page.Main }
                FluentMenuItem(stringResource(R.string.group_none), run { actions.onGroupBy(GroupBy.None) }, checked = actions.groupBy == GroupBy.None)
                FluentMenuItem(stringResource(R.string.col_modified), run { actions.onGroupBy(GroupBy.Date) }, checked = actions.groupBy == GroupBy.Date)
                FluentMenuItem(stringResource(R.string.col_type), run { actions.onGroupBy(GroupBy.Type) }, checked = actions.groupBy == GroupBy.Type)
                FluentMenuItem(stringResource(R.string.col_size), run { actions.onGroupBy(GroupBy.Size) }, checked = actions.groupBy == GroupBy.Size)
                FluentMenuItem(stringResource(R.string.col_name), run { actions.onGroupBy(GroupBy.Name) }, checked = actions.groupBy == GroupBy.Name)
            }
            Page.Tools -> {
                SubHeader(R.string.menu_tools) { page = Page.Main }
                    actions.onFindDuplicates?.let { FluentMenuItem(stringResource(R.string.dup_menu), run(it)) }
                    actions.onFindSimilar?.let { FluentMenuItem(stringResource(R.string.sim_menu), run(it)) }
                    actions.onCompare?.let { FluentMenuItem(stringResource(R.string.cmp_menu), run(it)) }
                    actions.onCleanup?.let { FluentMenuItem(stringResource(R.string.cl_menu), run(it)) }
                    actions.onSplit?.let { FluentMenuItem(stringResource(R.string.sp_menu), run(it)) }
                    actions.onJoin?.let { FluentMenuItem(stringResource(R.string.sp_join_menu), run(it)) }
                    actions.onUpdatesCenter?.let { FluentMenuItem(stringResource(R.string.uc_menu), run(it)) }
                    actions.onActivity?.let { FluentMenuItem(if (actions.activityUnread > 0) stringResource(R.string.ac_menu_n, actions.activityUnread) else stringResource(R.string.ac_menu), run(it)) }
                    actions.onScheduled?.let { FluentMenuItem(stringResource(R.string.sch_menu), run(it)) }
                    actions.onFonts?.let { FluentMenuItem(stringResource(R.string.ft_menu), run(it)) }
                    actions.onTerminal?.let { FluentMenuItem(stringResource(R.string.term_menu), run(it)) }
                    actions.onMusic?.let { FluentMenuItem(stringResource(R.string.mus_menu), run(it)) }
                    actions.onAccent?.let { FluentMenuItem(stringResource(R.string.acc_menu), run(it)) }
                    actions.onUndoHistory?.let { FluentMenuItem(stringResource(R.string.uh_menu), run(it)) }
                    actions.onBackup?.let { FluentMenuItem(stringResource(R.string.bk_menu), run(it)) }
                    actions.onAutomations?.let { FluentMenuItem(stringResource(R.string.au_menu), run(it)) }
                    actions.onLock?.let { FluentMenuItem(stringResource(R.string.lk_menu), run(it)) }
                    actions.onTags?.let { FluentMenuItem(stringResource(R.string.tg_menu), run(it)) }
                    actions.onSystemFiles?.let { FluentMenuItem(stringResource(R.string.sf_menu), run(it)) }
                    actions.onTasks?.let { FluentMenuItem(stringResource(R.string.tm_menu), run(it)) }
                    actions.onApps?.let { FluentMenuItem(stringResource(R.string.apps_menu), run(it)) }
                    actions.onSync?.let { FluentMenuItem(stringResource(R.string.sy_menu), run(it)) }
                    actions.onDownloads?.let { FluentMenuItem(stringResource(R.string.dl_menu), run(it)) }
                    actions.onDeviceInfo?.let { FluentMenuItem(stringResource(R.string.di_menu), run(it)) }
                    actions.onApkInfo?.let { FluentMenuItem(stringResource(R.string.apk_menu), run(it)) }
                    actions.onDiagnostics?.let { FluentMenuItem(stringResource(R.string.dg_menu), run(it)) }
                    actions.onAnalyze?.let { FluentMenuItem(stringResource(R.string.an_menu), run(it)) }
            }
            Page.Main -> when (kind) {
                ContextKind.EmptyArea -> {
                    FluentMenuItem(stringResource(R.string.cmd_view), { page = Page.View }, chevron = true)
                    FluentMenuItem(stringResource(R.string.menu_sort_by), { page = Page.Sort }, chevron = true)
                    FluentMenuItem(stringResource(R.string.menu_group_by), { page = Page.Group }, chevron = true)
                    FluentMenuItem(stringResource(R.string.refresh), run(actions.onRefresh))
                    FluentMenuDivider()
                    FluentMenuItem(stringResource(R.string.cmd_paste), run(actions.onPaste), enabled = actions.canPaste, icon = FluentIcons.Paste)
                    FluentMenuItem(actions.undoLabel ?: stringResource(R.string.undo), run(actions.onUndo), enabled = actions.undoLabel != null, icon = FluentIcons.Undo)
                    FluentMenuItem(actions.redoLabel ?: stringResource(R.string.redo), run(actions.onRedo), enabled = actions.redoLabel != null)
                    FluentMenuItem(stringResource(R.string.select_all), run(actions.onSelectAll))
                    actions.onOpenTerminal?.let { FluentMenuItem(stringResource(R.string.ctx_terminal), run(it)) }
                    FluentMenuDivider()
                    FluentMenuItem(stringResource(R.string.dlg_new_folder), run(actions.onNewFolder), enabled = !actions.readOnly, icon = FluentIcons.Add)
                    actions.onNewFile?.let { nf -> FluentMenuItem(stringResource(R.string.new_text_item), run { nf("txt") }, enabled = !actions.readOnly); FluentMenuItem(stringResource(R.string.new_md_item), run { nf("md") }, enabled = !actions.readOnly); FluentMenuItem(stringResource(R.string.new_json_item), run { nf("json") }, enabled = !actions.readOnly) }
                    actions.onAddNetwork?.let { FluentMenuItem(stringResource(R.string.net_add), run(it), icon = FluentIcons.Add) }
                    actions.onAddRoot?.let { FluentMenuItem(stringResource(R.string.root_add), run(it), icon = FluentIcons.Add) }
                    FluentMenuDivider()
                    FluentMenuItem(stringResource(R.string.ctx_properties), run(actions.onProperties))
                }
                ContextKind.Item -> {
                    if (actions.selectedNetworkId != null) {
                        FluentMenuItem(stringResource(R.string.net_edit), run(actions.onEditNetwork))
                        FluentMenuItem(stringResource(R.string.net_remove), run(actions.onRemoveNetwork), icon = FluentIcons.Delete)
                        FluentMenuDivider()
                    }
                    if (single) FluentMenuItem(stringResource(R.string.ctx_open), run(actions.onOpenSelected), bold = true)
                    if (single && !actions.singleIsFolder) FluentMenuItem(stringResource(R.string.ctx_open_with), run(actions.onOpenWith))
                    if (single && actions.singleIsFolder) actions.onOpenInNewTab?.let { FluentMenuItem(stringResource(R.string.ctx_open_new_tab), run(it)) }
                    FluentMenuItem(stringResource(R.string.ctx_copy_path), run(actions.onCopyPath))
                    FluentMenuItem(stringResource(R.string.ctx_copy_name), run(actions.onCopyName))
                    actions.onShowInFolder?.let { FluentMenuItem(stringResource(R.string.ctx_show_in_folder), run(it)) }
                    actions.selectedIsFavorite?.let {
                        FluentMenuItem(stringResource(if (it) R.string.fav_remove else R.string.fav_add), run(actions.onToggleFavorite))
                    }
                    FluentMenuItem(stringResource(R.string.cmd_compress), run(actions.onCompress), enabled = !actions.readOnly)
                    if (single && !actions.singleIsFolder) actions.onCrypto?.let {
                        FluentMenuItem(stringResource(if (actions.cryptoDecrypts) R.string.fc_menu_decrypt else R.string.fc_menu_encrypt), run(it), enabled = !actions.readOnly)
                    }
                    actions.onCompressOptions?.let { FluentMenuItem(stringResource(R.string.zp_menu), run(it), enabled = !actions.readOnly) }
                    if (actions.canExtract) FluentMenuItem(stringResource(R.string.cmd_extract), run(actions.onExtract))
                    if (actions.canExtract) actions.onExtractQuick?.let { q -> FluentMenuItem(stringResource(R.string.xq_here), run { q(true) }, enabled = !actions.readOnly); FluentMenuItem(stringResource(R.string.xq_folder), run { q(false) }, enabled = !actions.readOnly) }
                    if (actions.canExtract) actions.onTestArchive?.let { FluentMenuItem(stringResource(R.string.ach_menu), run(it)) }
                    actions.onImagePrivacy?.let { FluentMenuItem(stringResource(R.string.ip_menu), run(it)) }
                    actions.onCheckFile?.let { FluentMenuItem(stringResource(R.string.fsec_menu), run(it)) }
                    actions.onPinShortcut?.let { FluentMenuItem(stringResource(R.string.sc_menu), run(it)) }
                    FluentMenuItem(stringResource(R.string.cmd_share), run(actions.onShare), icon = FluentIcons.Share, enabled = !actions.singleIsFolder || !single)
                    FluentMenuDivider()
                    FluentMenuItem(stringResource(R.string.cmd_cut), run(actions.onCut), enabled = !actions.readOnly, icon = FluentIcons.Cut)
                    FluentMenuItem(stringResource(R.string.cmd_copy), run(actions.onCopy), icon = FluentIcons.Copy)
                    FluentMenuDivider()
                    FluentMenuItem(stringResource(R.string.cmd_delete), run(actions.onDelete), enabled = !actions.readOnly, icon = FluentIcons.Delete)
                    if (single) FluentMenuItem(stringResource(R.string.cmd_rename), run(actions.onRename), enabled = !actions.readOnly, icon = FluentIcons.Rename)
                    actions.onBulkRename?.let { FluentMenuItem(stringResource(R.string.cmd_rename_many), run(it), icon = FluentIcons.Rename) }
                    FluentMenuDivider()
                    FluentMenuItem(stringResource(R.string.ctx_properties), run(actions.onProperties))
                }
                ContextKind.More -> {
                    FluentMenuItem(actions.undoLabel ?: stringResource(R.string.undo), run(actions.onUndo), enabled = actions.undoLabel != null, icon = FluentIcons.Undo)
                    FluentMenuItem(actions.redoLabel ?: stringResource(R.string.redo), run(actions.onRedo), enabled = actions.redoLabel != null)
                    FluentMenuDivider()
                    if (hasSel) {
                        actions.selectedIsFavorite?.let {
                            FluentMenuItem(stringResource(if (it) R.string.fav_remove else R.string.fav_add), run(actions.onToggleFavorite))
                        }
                        if (single && !actions.singleIsFolder) FluentMenuItem(stringResource(R.string.ctx_open_with), run(actions.onOpenWith))
                        FluentMenuItem(stringResource(R.string.cmd_compress), run(actions.onCompress), enabled = !actions.readOnly)
                    actions.onCompressOptions?.let { FluentMenuItem(stringResource(R.string.zp_menu), run(it), enabled = !actions.readOnly) }
                        actions.onBulkRename?.let { FluentMenuItem(stringResource(R.string.cmd_rename_many), run(it), icon = FluentIcons.Rename) }
                        if (actions.canExtract) FluentMenuItem(stringResource(R.string.cmd_extract), run(actions.onExtract))
                        if (actions.canExtract) actions.onExtractQuick?.let { q -> FluentMenuItem(stringResource(R.string.xq_here), run { q(true) }, enabled = !actions.readOnly); FluentMenuItem(stringResource(R.string.xq_folder), run { q(false) }, enabled = !actions.readOnly) }
                        FluentMenuItem(stringResource(R.string.ctx_copy_path), run(actions.onCopyPath))
                        FluentMenuItem(stringResource(R.string.ctx_copy_name), run(actions.onCopyName))
                        actions.onShowInFolder?.let { FluentMenuItem(stringResource(R.string.ctx_show_in_folder), run(it)) }
                        FluentMenuDivider()
                    } else {
                        FluentMenuItem(stringResource(R.string.refresh), run(actions.onRefresh))
                        actions.onOpenTerminal?.let { FluentMenuItem(stringResource(R.string.ctx_terminal), run(it)) }
                        FluentMenuItem(stringResource(R.string.dlg_new_folder), run(actions.onNewFolder), enabled = !actions.readOnly, icon = FluentIcons.Add)
                        actions.onNewFile?.let { nf -> FluentMenuItem(stringResource(R.string.new_text_item), run { nf("txt") }, enabled = !actions.readOnly); FluentMenuItem(stringResource(R.string.new_md_item), run { nf("md") }, enabled = !actions.readOnly); FluentMenuItem(stringResource(R.string.new_json_item), run { nf("json") }, enabled = !actions.readOnly) }
                        actions.onAddNetwork?.let { FluentMenuItem(stringResource(R.string.net_add), run(it), icon = FluentIcons.Add) }
                        actions.onAddRoot?.let { FluentMenuItem(stringResource(R.string.root_add), run(it), icon = FluentIcons.Add) }
                        FluentMenuDivider()
                    }
                    FluentMenuItem(stringResource(R.string.select_all), run(actions.onSelectAll), icon = FluentIcons.Check)
                    FluentMenuItem(stringResource(R.string.select_none), run(actions.onSelectNone))
                    FluentMenuItem(stringResource(R.string.select_invert), run(actions.onInvertSelection))
                    actions.onSelectPattern?.let { FluentMenuItem(stringResource(R.string.selpat_menu), run(it)) }
                    FluentMenuDivider()
                    FluentMenuItem(stringResource(R.string.menu_tools), { page = Page.Tools }, chevron = true)
                    FluentMenuItem(stringResource(R.string.ctx_properties), run(actions.onProperties))
                    FluentMenuItem(stringResource(R.string.ctx_options), run(actions.onOptions), icon = FluentIcons.Settings)
                    actions.onAbout?.let { FluentMenuItem(stringResource(R.string.update_title), run(it)) }
                }
            }
        }
    }
}

@Composable
private fun SubHeader(title: Int, back: () -> Unit) {
    FluentMenuItem(stringResource(title), back, icon = FluentIcons.Back, bold = true)
    FluentMenuDivider()
}

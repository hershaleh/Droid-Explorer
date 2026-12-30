package com.droidexplorer.feature.files

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentTextBox

/** The groups on the Tools screen, in the order they are shown. */
enum class ToolCategory(val title: Int) {
    FILES(R.string.tools_cat_files),
    MEDIA(R.string.tools_cat_media),
    SYSTEM(R.string.tools_cat_system),
    AUTOMATION(R.string.tools_cat_automation),
    NETWORK(R.string.tools_cat_network),
}

/** One tool on the Tools screen. [id] is stable (it is what "recent" remembers). */
data class ToolEntry(val id: String, val label: Int, val category: ToolCategory, val run: () -> Unit)

/** The tools that are available right now, built from what the host offers. */
fun toolEntries(a: ExplorerActions): List<ToolEntry> = buildList {
    fun add(id: String, label: Int, cat: ToolCategory, f: (() -> Unit)?) { if (f != null) add(ToolEntry(id, label, cat, f)) }
    add("dup", R.string.dup_menu, ToolCategory.FILES, a.onFindDuplicates)
    add("sim", R.string.sim_menu, ToolCategory.FILES, a.onFindSimilar)
    add("cmp", R.string.cmp_menu, ToolCategory.FILES, a.onCompare)
    add("analyze", R.string.an_menu, ToolCategory.FILES, a.onAnalyze)
    add("cleanup", R.string.cl_menu, ToolCategory.FILES, a.onCleanup)
    add("split", R.string.sp_menu, ToolCategory.FILES, a.onSplit)
    add("join", R.string.sp_join_menu, ToolCategory.FILES, a.onJoin)
    add("tags", R.string.tg_menu, ToolCategory.FILES, a.onTags)
    add("sysfiles", R.string.sf_menu, ToolCategory.FILES, a.onSystemFiles)
    add("undo", R.string.uh_menu, ToolCategory.FILES, a.onUndoHistory)
    add("music", R.string.mus_menu, ToolCategory.MEDIA, a.onMusic)
    add("fonts", R.string.ft_menu, ToolCategory.MEDIA, a.onFonts)
    add("apps", R.string.apps_menu, ToolCategory.SYSTEM, a.onApps)
    add("tasks", R.string.tm_menu, ToolCategory.SYSTEM, a.onTasks)
    add("device", R.string.di_menu, ToolCategory.SYSTEM, a.onDeviceInfo)
    add("apk", R.string.apk_menu, ToolCategory.SYSTEM, a.onApkInfo)
    add("diag", R.string.dg_menu, ToolCategory.SYSTEM, a.onDiagnostics)
    add("terminal", R.string.term_menu, ToolCategory.SYSTEM, a.onTerminal)
    add("accent", R.string.acc_menu, ToolCategory.SYSTEM, a.onAccent)
    add("lock", R.string.lk_menu, ToolCategory.SYSTEM, a.onLock)
    add("updates", R.string.uc_menu, ToolCategory.SYSTEM, a.onUpdatesCenter)
    add("auto", R.string.au_menu, ToolCategory.AUTOMATION, a.onAutomations)
    add("scheduled", R.string.sch_menu, ToolCategory.AUTOMATION, a.onScheduled)
    add("backup", R.string.bk_menu, ToolCategory.AUTOMATION, a.onBackup)
    add("activity", R.string.ac_menu, ToolCategory.AUTOMATION, a.onActivity)
    add("downloads", R.string.dl_menu, ToolCategory.NETWORK, a.onDownloads)
    add("sync", R.string.sy_menu, ToolCategory.NETWORK, a.onSync)
}

/** Keeps the most recently used tool ids first, without repeats, at most [max]. */
fun pushRecentTool(recents: List<String>, id: String, max: Int = 4): List<String> = (listOf(id) + recents.filter { it != id }).take(max)

/**
 * The Tools screen: every tool in one place, grouped by category, with a search box and a "recent" row.
 * [recents] are tool ids; [onUsed] is told which tool was opened so the host can remember it.
 */
@Composable
fun ToolsDialog(entries: List<ToolEntry>, recents: List<String>, onUsed: (String) -> Unit, onClose: () -> Unit) {
    val c = FluentTheme.colors
    var query by remember { mutableStateOf("") }
    val names = entries.associate { it.id to stringResource(it.label) }
    val shown = entries.filter { query.isBlank() || names.getValue(it.id).contains(query.trim(), ignoreCase = true) }
    val recent = if (query.isBlank()) recents.mapNotNull { id -> entries.firstOrNull { it.id == id } } else emptyList()
    ExplorerDialog(
        title = stringResource(R.string.menu_tools),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.zp_cancel), onClose) },
    ) {
        FluentTextBox(query, { query = it }, Modifier.fillMaxWidth().testTag("tools-search"))
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            @Composable
            fun row(e: ToolEntry, prefix: String) {
                Text(
                    names.getValue(e.id), color = c.textPrimary,
                    modifier = Modifier.fillMaxWidth().testTag("$prefix-${e.id}").clickable { onUsed(e.id); onClose(); e.run() }.padding(vertical = 8.dp, horizontal = 4.dp),
                )
            }
            if (recent.isNotEmpty()) {
                Text(stringResource(R.string.tools_recent), color = c.textSecondary, modifier = Modifier.padding(top = 8.dp))
                recent.forEach { row(it, "tool-recent") }
            }
            ToolCategory.entries.forEach { cat ->
                val items = shown.filter { it.category == cat }
                if (items.isNotEmpty()) {
                    Text(stringResource(cat.title), color = c.textSecondary, modifier = Modifier.padding(top = 12.dp).testTag("tools-cat-${cat.name}"))
                    items.forEach { row(it, "tool") }
                }
            }
            if (shown.isEmpty()) Text(stringResource(R.string.tools_none), color = c.textSecondary, modifier = Modifier.testTag("tools-none"))
        }
    }
}

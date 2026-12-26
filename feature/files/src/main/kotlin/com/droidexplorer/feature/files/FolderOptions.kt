package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.testTag
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerComboBox
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.ExplorerRadioButton
import com.droidexplorer.ui.design.controls.ExplorerTabs
import com.droidexplorer.ui.design.controls.FluentCheckBox

/** Everything Folder Options can change. [startPage] is "internal" or "device". */
data class FolderOptions(
    val startPage: String = "internal",
    val showHidden: Boolean = false,
    val hideExtensions: Boolean = false,
    val showStatusBar: Boolean = true,
    val useIndex: Boolean = true,
    val restoreTabs: Boolean = false,
    val compactRows: Boolean = false,
)

/**
 * Folder Options as in Windows: General and View tabs holding the settings this app really has.
 * Windows also lists many more (per-folder views, search indexing, privacy history); those are added when the
 * features behind them exist, and the Search tab with them (see docs/windows-explorer-dialogs.md).
 * OK and Apply write the settings; Cancel drops them; Restore Defaults resets the current tab.
 */
@Composable
fun FolderOptionsDialog(
    current: FolderOptions,
    onApply: (FolderOptions) -> Unit,
    onClose: () -> Unit,
    indexCount: Long = 0,
    indexCoverage: IndexCoverage = IndexCoverage(),
    onClearIndex: () -> Unit = {},
    onClearHistory: () -> Unit = {},
) {
    var remembered by remember { mutableStateOf(indexCount) }
    var historyCleared by remember { mutableStateOf(false) }
    var o by remember { mutableStateOf(current) }
    var applied by remember { mutableStateOf(current) }
    var tab by remember { mutableStateOf(0) }
    val dirty = o != applied
    fun apply() { onApply(o); applied = o }
    val c = FluentTheme.colors
    ExplorerDialog(
        title = stringResource(R.string.options_title),
        modifier = Modifier.fillMaxWidth(),
        onDismissRequest = onClose,
        buttons = {
            ExplorerDialogButton(stringResource(R.string.dlg_ok), { apply(); onClose() }, isDefault = true)
            ExplorerDialogButton(stringResource(R.string.dlg_cancel), onClose)
            ExplorerDialogButton(stringResource(R.string.props_apply), { apply() }, enabled = dirty)
        },
    ) {
        ExplorerTabs(
            listOf(stringResource(R.string.options_general), stringResource(R.string.options_view), stringResource(R.string.options_search)),
            tab, { tab = it }, minPanelHeight = 250.dp,
        ) {
            if (tab == 0) {
                Text(stringResource(R.string.options_open_to), style = FluentTheme.typography.body, color = c.textPrimary)
                val choices = listOf(stringResource(R.string.options_open_internal), stringResource(R.string.options_open_device), stringResource(R.string.options_open_home))
                ExplorerComboBox(
                    value = choices[when (o.startPage) { "device" -> 1; "home" -> 2; else -> 0 }],
                    options = choices,
                    onSelect = { o = o.copy(startPage = when (it) { 1 -> "device"; 2 -> "home"; else -> "internal" }) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(stringResource(R.string.options_open_to_note), style = FluentTheme.typography.caption, color = c.textSecondary)
                FluentCheckBox(o.restoreTabs, { o = o.copy(restoreTabs = it) }, label = stringResource(R.string.options_restore_tabs), modifier = Modifier.padding(top = 8.dp).testTag("options-restore-tabs"))
            } else if (tab == 2) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FluentCheckBox(o.useIndex, { o = o.copy(useIndex = it) }, label = stringResource(R.string.options_use_index))
                    Text(stringResource(R.string.options_index_note), style = FluentTheme.typography.caption, color = c.textSecondary)
                    Text(stringResource(R.string.options_index_count, remembered), style = FluentTheme.typography.body, color = c.textPrimary)
                    if (remembered > 0 && indexCoverage.folders > 0) {
                        val now = System.currentTimeMillis()
                        fun ago(t: Long) = android.text.format.DateUtils.getRelativeTimeSpanString(t, now, android.text.format.DateUtils.MINUTE_IN_MILLIS).toString()
                        Text(
                            stringResource(R.string.options_index_coverage, indexCoverage.folders, ago(indexCoverage.newestScanMillis), ago(indexCoverage.oldestScanMillis)),
                            style = FluentTheme.typography.caption, color = c.textSecondary,
                        )
                    }
                    ExplorerDialogButton(stringResource(R.string.options_clear_index), { onClearIndex(); remembered = 0 }, enabled = remembered > 0)
                    ExplorerDialogButton(stringResource(R.string.options_clear_history), { onClearHistory(); historyCleared = true }, enabled = !historyCleared)
                }
            } else {
                Text(stringResource(R.string.options_settings), style = FluentTheme.typography.body, color = c.textPrimary)
                Column(Modifier.padding(start = 4.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(stringResource(R.string.options_group_files), style = FluentTheme.typography.bodyStrong, color = c.textPrimary)
                    ExplorerRadioButton(!o.showHidden, { o = o.copy(showHidden = false) }, stringResource(R.string.options_hidden_no))
                    ExplorerRadioButton(o.showHidden, { o = o.copy(showHidden = true) }, stringResource(R.string.options_hidden_yes))
                    FluentCheckBox(o.hideExtensions, { o = o.copy(hideExtensions = it) }, label = stringResource(R.string.options_hide_ext))
                    Text(stringResource(R.string.options_group_window), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.padding(top = 8.dp))
                    FluentCheckBox(o.showStatusBar, { o = o.copy(showStatusBar = it) }, label = stringResource(R.string.options_status_bar))
                    FluentCheckBox(o.compactRows, { o = o.copy(compactRows = it) }, label = stringResource(R.string.options_compact), modifier = Modifier.testTag("options-compact"))
                }
            }
        }
        ExplorerDialogButton(
            stringResource(R.string.options_restore),
            {
                o = if (tab == 0) o.copy(startPage = "internal", restoreTabs = false)
                else if (tab == 2) o.copy(useIndex = true)
                else o.copy(showHidden = false, hideExtensions = false, showStatusBar = true, compactRows = false)
            },
        )
    }
}

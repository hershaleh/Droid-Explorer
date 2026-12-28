package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton

/** The keyboard shortcuts the file list answers to (tablets, desktops, Bluetooth keyboards): the keys and what they do. */
object ShortcutList {
    data class Entry(val keys: String, val label: Int)

    val explorer = listOf(
        Entry("F1", R.string.sc_help), Entry("F2", R.string.sc_rename), Entry("F5", R.string.sc_refresh),
        Entry("Delete / Shift+Delete", R.string.sc_delete), Entry("Ctrl+C / X / V", R.string.sc_copy_cut_paste),
        Entry("Ctrl+Z / Ctrl+Y", R.string.sc_undo_redo), Entry("Ctrl+A", R.string.sc_select_all),
        Entry("Ctrl+T / Ctrl+W", R.string.sc_tabs), Entry("Alt+← / → / ↑", R.string.sc_navigate),
        Entry("A–Z, 0–9", R.string.sc_type_select), Entry("Ctrl+Shift+N", R.string.sc_new_folder), Entry("Alt+Enter", R.string.sc_props), Entry("Ctrl+Tab", R.string.sc_next_tab), Entry("Ctrl+Shift+1…6", R.string.sc_views), Entry("Menu / Shift+F10", R.string.sc_context_menu),
    )
    val editor = listOf(
        Entry("Ctrl+S", R.string.sc_ed_save), Entry("Ctrl+F", R.string.sc_ed_find), Entry("Ctrl+G", R.string.sc_ed_goto),
        Entry("Ctrl+Z / Ctrl+Shift+Z", R.string.sc_ed_undo), Entry("Ctrl+D", R.string.sc_ed_dup), Entry("Ctrl+Shift+K", R.string.sc_ed_del), Entry("Ctrl+/", R.string.sc_ed_comment), Entry("Ctrl+L", R.string.sc_ed_selline), Entry("Ctrl+B", R.string.sc_ed_bracket), Entry("Alt+↑ / ↓", R.string.sc_ed_move),
    )
    val player = listOf(
        Entry("Space / K", R.string.sc_pl_toggle), Entry("← / →", R.string.sc_pl_seek), Entry("Shift+← / → , P / N", R.string.sc_pl_track),
        Entry("Page Up / Down", R.string.sc_pdf_pages), Entry("Ctrl+Home / End", R.string.sc_pdf_ends),
    )
    val all: List<Entry> get() = explorer + editor + player
}

@Composable
fun ShortcutsDialog(onClose: () -> Unit) {
    val c = FluentTheme.colors
    ExplorerDialog(
        title = stringResource(R.string.sc_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true) },
    ) {
        androidx.compose.foundation.layout.Column(Modifier.verticalScroll(rememberScrollState()).testTag("shortcuts-list")) {
            ShortcutList.all.forEach { e ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(e.keys, color = c.accent, modifier = Modifier.width(170.dp).testTag("shortcut-keys"))
                    Text(stringResource(e.label), color = c.textPrimary)
                }
            }
        }
    }
}

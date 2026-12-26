package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton

/** Lists home-screen shortcuts whose folder no longer exists and offers to switch them off. */
@Composable
fun ShortcutCheckDialog(total: Int, brokenFolders: List<String>, onDisable: () -> Unit, onClose: () -> Unit) {
    val c = FluentTheme.colors
    ExplorerDialog(
        title = stringResource(R.string.sck_title),
        onDismissRequest = onClose,
        buttons = {
            if (brokenFolders.isNotEmpty()) ExplorerDialogButton(stringResource(R.string.sck_disable), onDisable)
            ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true)
        },
    ) {
        when {
            total == 0 -> Text(stringResource(R.string.sck_none), color = c.textPrimary, modifier = Modifier.testTag("sck-none"))
            brokenFolders.isEmpty() -> Text(stringResource(R.string.sck_all_ok, total), color = c.textPrimary, modifier = Modifier.testTag("sck-ok"))
            else -> Column {
                Text(stringResource(R.string.sck_broken, brokenFolders.size, total), color = c.textPrimary, modifier = Modifier.testTag("sck-broken"))
                brokenFolders.forEach { Text(it, color = c.textSecondary, modifier = Modifier.padding(top = 4.dp).testTag("sck-row")) }
            }
        }
    }
}

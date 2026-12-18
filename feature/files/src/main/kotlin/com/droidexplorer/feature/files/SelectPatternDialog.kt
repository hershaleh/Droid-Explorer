package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentTextBox

/** "Select by filter": the filter is written like a search, and the count shows what it would pick in this folder. */
@Composable
fun SelectPatternDialog(count: (String) -> Int, onSelect: (String, Boolean) -> Unit, onClose: () -> Unit) {
    val c = FluentTheme.colors
    var text by remember { mutableStateOf("") }
    val n = if (text.isBlank()) 0 else count(text)
    ExplorerDialog(
        title = stringResource(R.string.selpat_title),
        onDismissRequest = onClose,
        buttons = {
            Box(Modifier.testTag("sp-select")) { ExplorerDialogButton(stringResource(R.string.selpat_select), { onSelect(text, false); onClose() }, isDefault = true, enabled = n > 0) }
            Box(Modifier.testTag("sp-add")) { ExplorerDialogButton(stringResource(R.string.selpat_add), { onSelect(text, true); onClose() }, enabled = n > 0) }
            ExplorerDialogButton(stringResource(R.string.dlg_cancel), onClose)
        },
    ) {
        Text(stringResource(R.string.selpat_hint), color = c.textSecondary)
        FluentTextBox(text, { text = it }, Modifier.testTag("sp-input"), placeholder = "*.jpg   kind:image   size:>10mb")
        Text(stringResource(R.string.selpat_count, n), color = c.textPrimary, modifier = Modifier.testTag("sp-count"))
    }
}

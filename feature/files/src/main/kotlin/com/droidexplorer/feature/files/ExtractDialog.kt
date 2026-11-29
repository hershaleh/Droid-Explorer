package com.droidexplorer.feature.files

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
import com.droidexplorer.ui.design.controls.ExplorerDialogHeading
import com.droidexplorer.ui.design.controls.FluentCheckBox
import com.droidexplorer.ui.design.controls.FluentTextBox

/** "Extract Compressed (Zipped) Folders": choose the destination and whether to show the files afterwards. */
@Composable
fun ExtractDialog(
    zipName: String,
    defaultDestination: String,
    onExtract: (destination: String, showFiles: Boolean) -> Unit,
    onClose: () -> Unit,
) {
    var destination by remember { mutableStateOf(defaultDestination) }
    var show by remember { mutableStateOf(true) }
    val c = FluentTheme.colors
    ExplorerDialog(
        title = stringResource(R.string.extract_title),
        onDismissRequest = onClose,
        buttons = {
            ExplorerDialogButton(stringResource(R.string.extract_button), { onExtract(destination, show) }, isDefault = true, enabled = destination.isNotBlank())
            ExplorerDialogButton(stringResource(R.string.dlg_cancel), onClose)
        },
    ) {
        ExplorerDialogHeading(stringResource(R.string.extract_heading))
        Text(stringResource(R.string.extract_to, zipName), style = FluentTheme.typography.body, color = c.textPrimary)
        FluentTextBox(destination, { destination = it }, Modifier.testTag("extract-destination"))
        FluentCheckBox(show, { show = it }, label = stringResource(R.string.extract_show))
    }
}

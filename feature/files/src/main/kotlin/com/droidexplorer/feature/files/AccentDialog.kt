package com.droidexplorer.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.AccentPalette
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton

/** Choosing the colour of buttons, selections and links. The choice applies at once and is remembered. */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AccentDialog(current: String?, onPick: (String?) -> Unit, onClose: () -> Unit) {
    val c = FluentTheme.colors
    ExplorerDialog(
        title = stringResource(R.string.acc_title),
        onDismissRequest = onClose,
        buttons = {
            ExplorerDialogButton(stringResource(R.string.acc_default), { onPick(null) })
            ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true)
        },
    ) {
        Text(stringResource(R.string.acc_note), color = c.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            AccentPalette.colors.forEach { (key, color) ->
                Box(
                    Modifier.size(40.dp).background(color, RoundedCornerShape(6.dp))
                        .border(if (key == current) 3.dp else 1.dp, if (key == current) c.textPrimary else c.surfaceStroke, RoundedCornerShape(6.dp))
                        .clickable { onPick(key) }.testTag("accent-$key"),
                )
            }
        }
    }
}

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
import com.droidexplorer.ui.design.controls.FluentCheckBox

/** Lock: use the phone's own fingerprint, face, PIN or pattern to open the app and the protected places. */
@Composable
fun LockDialog(settings: ExplorerSettings, gate: LockGate?, onClose: () -> Unit) {
    val c = FluentTheme.colors
    val can = gate?.available == true
    var app by remember { mutableStateOf(settings.bool(LockPolicy.APP_KEY, false)) }
    var prot by remember { mutableStateOf(settings.bool(LockPolicy.PROTECTED_KEY, false)) }
    ExplorerDialog(
        title = stringResource(R.string.lk_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true) },
    ) {
        Text(stringResource(if (can) R.string.lk_note else R.string.lk_none), color = c.textSecondary, modifier = Modifier.testTag("lk-note"))
        FluentCheckBox(app, { app = it; settings.putBool(LockPolicy.APP_KEY, it) }, Modifier.testTag("lk-app"), enabled = can, label = stringResource(R.string.lk_app))
        FluentCheckBox(prot, { prot = it; settings.putBool(LockPolicy.PROTECTED_KEY, it) }, Modifier.testTag("lk-protected"), enabled = can, label = stringResource(R.string.lk_protected))
        Text(stringResource(R.string.lk_grace), color = c.textSecondary, style = FluentTheme.typography.caption)
    }
}

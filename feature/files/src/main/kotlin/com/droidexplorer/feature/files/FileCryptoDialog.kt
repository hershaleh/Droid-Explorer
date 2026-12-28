package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentTextBox

/** Asks for the password to encrypt or decrypt one file. When encrypting it must be typed twice. */
@Composable
fun FileCryptoDialog(name: String, encrypting: Boolean, onOk: (String) -> Unit, onClose: () -> Unit) {
    val c = FluentTheme.colors
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    val mismatch = encrypting && pw != pw2
    ExplorerDialog(
        title = stringResource(if (encrypting) R.string.fc_title_encrypt else R.string.fc_title_decrypt),
        onDismissRequest = onClose,
        buttons = {
            Box(Modifier.testTag("fc-ok")) {
                ExplorerDialogButton(stringResource(R.string.zp_ok), { if (pw.isNotEmpty() && !mismatch) onOk(pw) }, isDefault = true)
            }
            ExplorerDialogButton(stringResource(R.string.zp_cancel), onClose)
        },
    ) {
        Text(stringResource(if (encrypting) R.string.fc_ask_encrypt else R.string.fc_ask_decrypt, name), color = c.textPrimary)
        FluentTextBox(pw, { pw = it }, Modifier.fillMaxWidth().testTag("fc-password"), visualTransformation = PasswordVisualTransformation())
        if (encrypting) {
            FluentTextBox(pw2, { pw2 = it }, Modifier.fillMaxWidth().testTag("fc-password2"), visualTransformation = PasswordVisualTransformation())
            if (mismatch && pw2.isNotEmpty()) Text(stringResource(R.string.fc_mismatch), color = c.textPrimary, modifier = Modifier.testTag("fc-mismatch"))
            Text(stringResource(R.string.fc_warning), color = c.textSecondary)
        }
    }
}

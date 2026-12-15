package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.droidexplorer.storage.archive.ArchiveFormat
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerComboBox
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentTextBox

/** Asks for the password of an encrypted archive ([wrong] after a failed try). */
@Composable
fun ArchivePasswordDialog(name: String, wrong: Boolean, onOk: (String) -> Unit, onClose: () -> Unit) {
    val c = FluentTheme.colors
    var pw by remember { mutableStateOf("") }
    ExplorerDialog(
        title = stringResource(R.string.zp_ask_title),
        onDismissRequest = onClose,
        buttons = {
            Box(Modifier.testTag("zp-ok")) { ExplorerDialogButton(stringResource(R.string.zp_ok), { if (pw.isNotEmpty()) onOk(pw) }, isDefault = true) }
            ExplorerDialogButton(stringResource(R.string.zp_cancel), onClose)
        },
    ) {
        Text(stringResource(R.string.zp_ask, name), color = c.textPrimary)
        FluentTextBox(pw, { pw = it }, Modifier.fillMaxWidth().testTag("zp-password"), visualTransformation = PasswordVisualTransformation())
        if (wrong) Text(stringResource(R.string.arch_err_wrong_password), color = c.textPrimary, modifier = Modifier.testTag("zp-wrong"))
    }
}

/** Compress with a name, a compression level and an optional password (the archive is then encrypted with AES-256). */
@Composable
fun CompressOptionsDialog(defaultName: String, onOk: (name: String, level: Int, password: String?, format: ArchiveFormat) -> Unit, onClose: () -> Unit) {
    val c = FluentTheme.colors
    var name by remember { mutableStateOf(defaultName) }
    var levelIndex by remember { mutableIntStateOf(1) }
    var formatIndex by remember { mutableIntStateOf(0) }
    val formats = ArchiveFormat.values()
    val canPw = formats[formatIndex] == ArchiveFormat.ZIP || formats[formatIndex] == ArchiveFormat.SEVEN_Z
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    val labels = listOf(stringResource(R.string.zp_l_store), stringResource(R.string.zp_l_normal), stringResource(R.string.zp_l_max))
    val levels = listOf(0, 5, 9)
    val mismatch = canPw && pw != pw2
    ExplorerDialog(
        title = stringResource(R.string.zp_title),
        onDismissRequest = onClose,
        buttons = {
            Box(Modifier.testTag("zp-create")) {
                ExplorerDialogButton(stringResource(R.string.zp_create), { if (name.isNotBlank() && !mismatch) onOk(name, levels[levelIndex], if (canPw) pw.ifEmpty { null } else null, formats[formatIndex]) }, isDefault = true)
            }
            ExplorerDialogButton(stringResource(R.string.zp_cancel), onClose)
        },
    ) {
        Text(stringResource(R.string.zp_name), color = c.textSecondary)
        FluentTextBox(name, { name = it }, Modifier.fillMaxWidth().testTag("zp-name"))
        Text(stringResource(R.string.zp_format), color = c.textSecondary)
        ExplorerComboBox(formats[formatIndex].extension, formats.map { it.extension }, { formatIndex = it }, Modifier.fillMaxWidth().testTag("zp-format"))
        Text(stringResource(R.string.zp_level), color = c.textSecondary)
        ExplorerComboBox(labels[levelIndex], labels, { levelIndex = it }, Modifier.fillMaxWidth())
        if (!canPw) Text(stringResource(R.string.zp_no_password), color = c.textSecondary, modifier = Modifier.testTag("zp-no-password")) else {
        Text(stringResource(R.string.zp_pw_optional), color = c.textSecondary)
        FluentTextBox(pw, { pw = it }, Modifier.fillMaxWidth().testTag("zp-new-password"), visualTransformation = PasswordVisualTransformation())
        FluentTextBox(pw2, { pw2 = it }, Modifier.fillMaxWidth().testTag("zp-new-password2"), placeholder = stringResource(R.string.zp_repeat), visualTransformation = PasswordVisualTransformation())
        if (pw.isNotEmpty()) Text(stringResource(if (mismatch) R.string.zp_mismatch else R.string.zp_pw_note), color = c.textSecondary, modifier = Modifier.testTag("zp-note"))
        }
    }
}

package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.droidexplorer.storage.network.NetworkConnection
import com.droidexplorer.storage.network.NetworkProtocol
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.ExplorerDialogHeading
import com.droidexplorer.ui.design.controls.FluentCheckBox
import com.droidexplorer.ui.design.controls.FluentTextBox

/** "Add a network location": where the server is and how to sign in. [initial] is set when editing a saved one. */
@Composable
fun NetworkDialog(initial: NetworkConnection?, newId: () -> String, onSave: (NetworkConnection) -> Unit, onClose: () -> Unit, onGoogleDrive: (() -> Unit)? = null, onDropbox: (() -> Unit)? = null, onOneDrive: (() -> Unit)? = null) {
    var label by remember { mutableStateOf(initial?.label.orEmpty()) }
    var host by remember { mutableStateOf(initial?.host.orEmpty()) }
    var secure by remember { mutableStateOf(initial?.protocol == NetworkProtocol.FTPS || initial?.protocol == NetworkProtocol.WEBDAVS) }
    var smb by remember { mutableStateOf(initial?.protocol == NetworkProtocol.SMB) }
    var webdav by remember { mutableStateOf(initial?.protocol == NetworkProtocol.WEBDAV || initial?.protocol == NetworkProtocol.WEBDAVS) }
    var sftp by remember { mutableStateOf(initial?.protocol == NetworkProtocol.SFTP) }
    var share by remember { mutableStateOf(initial?.share.orEmpty()) }
    var port by remember { mutableStateOf((initial?.port ?: 21).toString()) }
    var user by remember { mutableStateOf(initial?.user.orEmpty()) }
    var password by remember { mutableStateOf(initial?.password.orEmpty()) }
    var folder by remember { mutableStateOf(initial?.startPath ?: "/") }
    val c = FluentTheme.colors
    val portNumber = port.trim().toIntOrNull()?.takeIf { it in 1..65535 }
    val valid = host.isNotBlank() && portNumber != null && (!smb || share.isNotBlank())
    ExplorerDialog(
        title = stringResource(if (initial == null) R.string.net_add_title else R.string.net_edit_title),
        onDismissRequest = onClose,
        buttons = {
            ExplorerDialogButton(stringResource(R.string.net_save), {
                onSave(
                    NetworkConnection(
                        id = initial?.id ?: newId(),
                        label = label.trim().ifEmpty { host.trim() },
                        protocol = if (sftp) NetworkProtocol.SFTP else if (smb) NetworkProtocol.SMB else if (webdav) (if (secure) NetworkProtocol.WEBDAVS else NetworkProtocol.WEBDAV) else if (secure) NetworkProtocol.FTPS else NetworkProtocol.FTP,
                        share = if (smb) share.trim() else "",
                        host = host.trim(),
                        port = portNumber ?: 21,
                        user = user.trim().ifEmpty { if (smb) "guest" else if (webdav || sftp) "" else "anonymous" },
                        password = password,
                        startPath = folder.trim().ifEmpty { "/" }.let { if (it.startsWith("/")) it else "/$it" },
                    ),
                )
            }, isDefault = true, enabled = valid)
            ExplorerDialogButton(stringResource(R.string.dlg_cancel), onClose)
        },
    ) {
        ExplorerDialogHeading(stringResource(R.string.net_heading))
        if (initial == null) onGoogleDrive?.let { go ->
            Box(Modifier.testTag("net-gdrive")) { ExplorerDialogButton(stringResource(R.string.net_google_drive), go) }
        }
        if (initial == null) onOneDrive?.let { go -> Box(Modifier.testTag("net-onedrive")) { ExplorerDialogButton(stringResource(R.string.net_onedrive), go) } }
        if (initial == null) onDropbox?.let { go -> Box(Modifier.testTag("net-dropbox")) { ExplorerDialogButton(stringResource(R.string.net_dropbox), go) } }
        Field(R.string.net_name, label, { label = it }, "net-name")
        Row(Modifier.fillMaxWidth()) {
            FluentTextBox(host, { host = it }, Modifier.weight(1f).testTag("net-host"), placeholder = stringResource(R.string.net_host),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
            Spacer(Modifier.width(8.dp))
            FluentTextBox(port, { port = it.filter(Char::isDigit).take(5) }, Modifier.width(88.dp).testTag("net-port"),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
        }
        FluentCheckBox(smb, {
            smb = it
            if (it) { webdav = false; sftp = false; if (port == "21" || port == "80" || port == "443" || port == "22") port = "445" } else if (port == "445") port = "21"
        }, label = stringResource(R.string.net_smb), modifier = Modifier.testTag("net-smb"))
        FluentCheckBox(webdav, {
            webdav = it
            if (it) { smb = false; sftp = false; if (port == "21" || port == "445" || port == "22") port = if (secure) "443" else "80" } else if (port == "80" || port == "443") port = "21"
        }, label = stringResource(R.string.net_webdav), modifier = Modifier.testTag("net-webdav"))
        FluentCheckBox(sftp, {
            sftp = it
            if (it) { smb = false; webdav = false; if (port == "21" || port == "445" || port == "80" || port == "443") port = "22" } else if (port == "22") port = "21"
        }, label = stringResource(R.string.net_sftp), modifier = Modifier.testTag("net-sftp"))
        if (sftp) { /* nothing more: user and password below */ }
        else if (smb) Field(R.string.net_share, share, { share = it }, "net-share")
        else FluentCheckBox(secure, { secure = it; if (webdav) { if (it && port == "80") port = "443" else if (!it && port == "443") port = "80" } }, label = stringResource(if (webdav) R.string.net_https else R.string.net_secure))
        Field(R.string.net_user, user, { user = it }, "net-user")
        Text(stringResource(R.string.net_password), style = FluentTheme.typography.body, color = c.textPrimary)
        FluentTextBox(password, { password = it }, Modifier.fillMaxWidth().testTag("net-password"),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), visualTransformation = PasswordVisualTransformation())
        Field(R.string.net_folder, folder, { folder = it }, "net-folder")
    }
}

@Composable
private fun Field(label: Int, value: String, onChange: (String) -> Unit, tag: String) {
    Text(stringResource(label), style = FluentTheme.typography.body, color = FluentTheme.colors.textPrimary)
    FluentTextBox(value, onChange, Modifier.fillMaxWidth().testTag(tag))
}

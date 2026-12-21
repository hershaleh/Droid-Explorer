package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentCheckBox
import com.droidexplorer.ui.design.FluentTheme
import java.io.File

/** "Share over Wi-Fi": a browser on the same network can list, download and (if allowed) upload files of the current folder. */
@Composable
fun WifiShareDialog(folder: String?, onClose: () -> Unit) {
    val c = FluentTheme.colors
    var upload by remember { mutableStateOf(false) }
    var server by remember { mutableStateOf<WifiServer?>(null) }
    var url by remember { mutableStateOf<String?>(null) }
    var noNetwork by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { server?.stop() } }
    ExplorerDialog(
        title = stringResource(R.string.wifi_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true) },
    ) {
        if (folder == null) { Text(stringResource(R.string.wifi_no_folder), color = c.critical, modifier = Modifier.testTag("wifi-no-folder")); return@ExplorerDialog }
        Text(stringResource(R.string.wifi_folder, folder), color = c.textSecondary)
        Text(stringResource(R.string.wifi_note), color = c.textSecondary)
        FluentCheckBox(upload, { upload = it }, label = stringResource(R.string.wifi_allow_upload), modifier = Modifier.testTag("wifi-upload"), enabled = server == null)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (server == null) Box(Modifier.testTag("wifi-start")) {
                ExplorerDialogButton(stringResource(R.string.wifi_start), {
                    val ip = WifiServer.localAddress() ?: if (WifiShareDialogHooks.allowLoopback) "127.0.0.1" else null
                    if (ip == null) noNetwork = true
                    else {
                        noNetwork = false
                        val s = WifiServer(File(folder), upload)
                        val port = s.start()
                        server = s; url = "http://$ip:$port/${s.token}/"
                    }
                })
            } else Box(Modifier.testTag("wifi-stop")) {
                ExplorerDialogButton(stringResource(R.string.wifi_stop), { server?.stop(); server = null; url = null })
            }
        }
        if (noNetwork) Text(stringResource(R.string.wifi_no_network), color = c.critical, modifier = Modifier.testTag("wifi-no-network"))
        url?.let { u ->
            Text(stringResource(R.string.wifi_open_in_browser), color = c.textPrimary)
            SelectionContainer { Text(u, color = c.accent, modifier = Modifier.testTag("wifi-url")) }
        }
    }
}

/** Lets tests run the dialog on a machine with no network card. */
internal object WifiShareDialogHooks { @Volatile var allowLoopback = false }

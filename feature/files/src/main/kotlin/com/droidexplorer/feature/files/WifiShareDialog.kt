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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.padding
import java.io.File

/** "Share over Wi-Fi": a browser on the same network can list, download and (if allowed) upload files of the current folder. */
@Composable
fun WifiShareDialog(folder: String?, onlyNames: Set<String>? = null, onClose: () -> Unit) {
    val c = FluentTheme.colors
    var upload by remember { mutableStateOf(false) }
    var server by remember { mutableStateOf<WifiServer?>(null) }
    var url by remember { mutableStateOf<String?>(null) }
    var noNetwork by remember { mutableStateOf(false) }
    var minutes by remember { mutableStateOf(30) }
    var tick by remember { mutableStateOf(0) }
    var stopped by remember { mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(server) {
        while (server != null) {
            kotlinx.coroutines.delay(1000); tick++
            if (server?.stoppedByTimer == true) { server = null; url = null; stopped = true }
        }
    }
    DisposableEffect(Unit) { onDispose { server?.stop() } }
    ExplorerDialog(
        title = stringResource(R.string.wifi_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true) },
    ) {
        if (folder == null) { Text(stringResource(R.string.wifi_no_folder), color = c.critical, modifier = Modifier.testTag("wifi-no-folder")); return@ExplorerDialog }
        Text(stringResource(R.string.wifi_folder, folder), color = c.textSecondary)
        Text(stringResource(R.string.wifi_note), color = c.textSecondary)
        if (onlyNames == null) FluentCheckBox(upload, { upload = it }, label = stringResource(R.string.wifi_allow_upload), modifier = Modifier.testTag("wifi-upload"), enabled = server == null)
        else Text(stringResource(R.string.wifi_only_selected, onlyNames.size), color = c.textSecondary, modifier = Modifier.testTag("wifi-only-note"))
        if (server == null) Box(Modifier.testTag("wifi-minutes")) {
            ExplorerDialogButton(stringResource(if (minutes == 0) R.string.wifi_auto_never else R.string.wifi_auto_minutes, minutes), { minutes = when (minutes) { 30 -> 60; 60 -> 10; 10 -> 0; else -> 30 } })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (server == null) Box(Modifier.testTag("wifi-start")) {
                ExplorerDialogButton(stringResource(R.string.wifi_start), {
                    val ip = WifiServer.localAddress() ?: if (WifiShareDialogHooks.allowLoopback) "127.0.0.1" else null
                    if (ip == null) noNetwork = true
                    else {
                        noNetwork = false; stopped = false
                        val s = WifiServer(File(folder), upload, stopAfterMs = minutes * 60_000L, only = onlyNames)
                        val port = s.start()
                        server = s; url = "http://$ip:$port/${s.token}/"
                    }
                })
            } else Box(Modifier.testTag("wifi-stop")) {
                ExplorerDialogButton(stringResource(R.string.wifi_stop), { server?.stop(); server = null; url = null })
            }
        }
        if (noNetwork) Text(stringResource(R.string.wifi_no_network), color = c.critical, modifier = Modifier.testTag("wifi-no-network"))
        if (stopped) Text(stringResource(R.string.wifi_auto_stopped), color = c.textSecondary, modifier = Modifier.testTag("wifi-auto-stopped"))
        server?.let { sv ->
            val items = androidx.compose.runtime.key(tick) { sv.transfers().takeLast(5).reversed() }
            if (items.isNotEmpty()) Text(stringResource(R.string.wifi_log), style = FluentTheme.typography.bodyStrong, color = c.textPrimary)
            items.forEach { t ->
                Text((if (t.upload) "⬆ " else "⬇ ") + t.name + " · " + formatBytes(t.bytes) + " · " + formatBytes(t.bytesPerSecond) + "/s", color = c.textSecondary, maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, modifier = Modifier.testTag("wifi-log-row"))
            }
        }
        url?.let { u ->
            Text(stringResource(R.string.wifi_open_in_browser), color = c.textPrimary)
            SelectionContainer { Text(u, color = c.accent, modifier = Modifier.testTag("wifi-url")) }
            val qr = remember(u) { QrCode.encode(u) }
            if (qr != null) {
                androidx.compose.foundation.Canvas(Modifier.size(160.dp).background(androidx.compose.ui.graphics.Color.White).padding(8.dp).testTag("wifi-qr")) {
                    val cell = size.width / (qr.size)
                    for (y in qr.indices) for (x in qr.indices) if (qr[y][x]) drawRect(androidx.compose.ui.graphics.Color.Black, androidx.compose.ui.geometry.Offset(x * cell, y * cell), androidx.compose.ui.geometry.Size(cell + 0.5f, cell + 0.5f))
                }
            }
            val context = androidx.compose.ui.platform.LocalContext.current
            var copied by remember(u) { mutableStateOf(false) }
            Text(
                stringResource(if (copied) R.string.wifi_copied else R.string.wifi_copy),
                color = c.accent,
                modifier = Modifier.clickable {
                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("url", u)); copied = true
                }.testTag("wifi-copy"),
            )
        }
    }
}

/** Lets tests run the dialog on a machine with no network card. */
internal object WifiShareDialogHooks { @Volatile var allowLoopback = false }

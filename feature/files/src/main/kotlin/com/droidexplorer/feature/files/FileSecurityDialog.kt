package com.droidexplorer.feature.files

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Check file": local checks, and (only after a clear question) a look-up of the file's hash on VirusTotal. */
@Composable
fun FileSecurityDialog(path: String, onClose: () -> Unit) {
    val c = FluentTheme.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val file = File(path)
    val report = remember(path) { FileSecurity.inspect(file) }
    var asking by remember(path) { mutableStateOf(false) }
    var busy by remember(path) { mutableStateOf(false) }
    var failed by remember(path) { mutableStateOf(false) }
    ExplorerDialog(
        title = stringResource(R.string.fsec_title),
        onDismissRequest = onClose,
        buttons = {
            if (asking && !busy) {
                Box(Modifier.testTag("fsec-confirm")) {
                    ExplorerDialogButton(stringResource(R.string.fsec_vt_open), {
                        busy = true
                        scope.launch {
                            val sha = withContext(Dispatchers.IO) { FileHash.sha256(file) }
                            busy = false
                            if (sha == null) failed = true else {
                                asking = false
                                runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(FileSecurity.virusTotalUrl(sha))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.onFailure { failed = true }
                            }
                        }
                    }, isDefault = true)
                }
                ExplorerDialogButton(stringResource(R.string.fsec_vt_cancel), { asking = false })
            } else {
                if (file.isFile) Box(Modifier.testTag("fsec-vt")) { ExplorerDialogButton(stringResource(R.string.fsec_vt), { asking = true }, enabled = !busy) }
                ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true)
            }
        },
    ) {
        Text(report.name, color = c.textPrimary)
        Text(stringResource(R.string.fsec_real_type, report.type ?: stringResource(R.string.fsec_type_unknown), formatBytes(report.size)), color = c.textSecondary)
        if (report.findings.isEmpty()) {
            Text(stringResource(R.string.fsec_nothing), color = c.textPrimary, modifier = Modifier.testTag("fsec-nothing"))
        } else report.findings.forEach { f ->
            Text("• " + f.text(), color = if (f.level == FileSecurity.Level.WARNING) c.critical else c.textPrimary, modifier = Modifier.testTag("fsec-finding"))
        }
        Text(stringResource(R.string.fsec_note), color = c.textSecondary)
        if (asking) Text(stringResource(R.string.fsec_vt_ask), color = c.textPrimary, modifier = Modifier.testTag("fsec-ask"))
        if (busy) Text(stringResource(R.string.fsec_busy), color = c.textSecondary)
        if (failed) Text(stringResource(R.string.fsec_failed), color = c.critical)
    }
}

@Composable
private fun FileSecurity.Finding.text(): String = when (kind) {
    FileSecurity.Kind.DOUBLE_EXTENSION -> stringResource(R.string.fsec_double_ext, detail)
    FileSecurity.Kind.HIDDEN_DIRECTION -> stringResource(R.string.fsec_rlo)
    FileSecurity.Kind.TYPE_MISMATCH -> stringResource(R.string.fsec_mismatch, detail)
    FileSecurity.Kind.INSTALLER -> stringResource(R.string.fsec_installer)
    FileSecurity.Kind.SCRIPT -> stringResource(R.string.fsec_script)
    FileSecurity.Kind.ARCHIVE_TRAVERSAL -> stringResource(R.string.fsec_traversal, detail)
    FileSecurity.Kind.ARCHIVE_EXECUTABLE -> stringResource(R.string.fsec_arch_exe, detail)
    FileSecurity.Kind.ARCHIVE_BOMB -> stringResource(R.string.fsec_bomb)
    FileSecurity.Kind.UNREADABLE_ARCHIVE -> stringResource(R.string.fsec_arch_unreadable)
}

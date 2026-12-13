package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentCheckBox
import com.droidexplorer.ui.design.controls.FluentTextBox
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Device backup and restore of what Android lets this app reach (see [DeviceBackup]). */
@Composable
fun DeviceBackupDialog(
    defaultTarget: String,
    candidates: List<File>,
    loadApps: () -> List<AppEntry>,
    onInstall: (String) -> Unit,
    onDone: (title: String, ok: Boolean, detail: String) -> Unit,
    onClose: () -> Unit,
) {
    val c = FluentTheme.colors
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf(defaultTarget) }
    var includeList by remember { mutableStateOf(true) }
    var includeApks by remember { mutableStateOf(false) }
    val chosen = remember { mutableStateListOf<String>() }
    var restoring by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    var plans by remember { mutableStateOf<Map<String, Int>>(emptyMap()) }
    val summary = remember(target, tick, restoring) { DeviceBackup.summary(File(target)) }
    val savedApks = remember(target, tick, restoring) { if (restoring) DeviceBackup.savedApks(File(target)) else emptyList() }
    val refusals = mapOf("no-target" to stringResource(R.string.bk_r_no_target), "inside-source" to stringResource(R.string.bk_r_inside), "system" to stringResource(R.string.bk_r_system), "none" to stringResource(R.string.bk_r_none))
    val failedText = stringResource(R.string.bk_failed)
    val restoredText = stringResource(R.string.bk_restored)
    val wouldText = stringResource(R.string.bk_would)
    val foundText = stringResource(R.string.bk_found)
    val doneText = stringResource(R.string.bk_done)
    val fmt = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT) }
    ExplorerDialog(
        title = stringResource(R.string.bk_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true) },
    ) {
        Text(stringResource(R.string.bk_note), color = c.textSecondary, style = FluentTheme.typography.caption)
        Text(stringResource(R.string.bk_target), color = c.textSecondary)
        FluentTextBox(target, { target = it; message = null }, Modifier.fillMaxWidth().testTag("bk-target"))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.testTag("bk-mode-backup")) { ExplorerDialogButton(stringResource(R.string.bk_backup), { restoring = false }, isDefault = !restoring) }
            Box(Modifier.testTag("bk-mode-restore")) { ExplorerDialogButton(stringResource(R.string.bk_restore), { restoring = true }, isDefault = restoring) }
        }
        Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (!restoring) {
                FluentCheckBox(includeList, { includeList = it }, Modifier.testTag("bk-list"), label = stringResource(R.string.bk_list))
                FluentCheckBox(includeApks, { includeApks = it }, Modifier.testTag("bk-apks"), label = stringResource(R.string.bk_apks))
                Text(stringResource(R.string.bk_folders), color = c.textSecondary, style = FluentTheme.typography.caption)
                candidates.forEachIndexed { i, f ->
                    FluentCheckBox(f.path in chosen, { if (it) chosen.add(f.path) else chosen.remove(f.path) }, Modifier.testTag("bk-folder-$i"), label = f.name)
                }
                Box(Modifier.testTag("bk-go")) {
                    ExplorerDialogButton(stringResource(if (busy) R.string.cmp_working else R.string.bk_go), {
                        if (busy) return@ExplorerDialogButton
                        val folders = chosen.map { File(it) }
                        val why = DeviceBackup.refusal(File(target), folders)
                        if (why != null) { message = refusals[why]; return@ExplorerDialogButton }
                        if (!includeList && !includeApks && folders.isEmpty()) { message = refusals["none"]; return@ExplorerDialogButton }
                        busy = true; message = null
                        scope.launch {
                            val r = withContext(Dispatchers.IO) { DeviceBackup.backup(File(target), loadApps(), folders, includeList, includeApks, progress = { progress = it }) }
                            busy = false; progress = ""; tick++
                            message = doneText.format(r.appsListed, r.apksSaved, r.apksKept, r.filesCopied) + if (r.failed.isNotEmpty()) " · " + failedText.format(r.failed.size) else ""
                            onDone("backup", r.failed.isEmpty(), message.orEmpty())
                        }
                    })
                }
                if (busy && progress.isNotEmpty()) Text(progress, color = c.textSecondary, style = FluentTheme.typography.caption)
            } else {
                if (summary == null) Text(stringResource(R.string.bk_none), color = c.textSecondary, modifier = Modifier.testTag("bk-none"))
                else {
                    Text(foundText.format(summary.appsListed, summary.apkCount, if (summary.lastRun > 0) fmt.format(summary.lastRun) else "?"), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.testTag("bk-found"))
                    summary.folders.forEach { (name, files) ->
                        val original = candidates.firstOrNull { it.name.replace(Regex("[\\\\/:*?\"<>|]"), "_") == name }
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.testTag("bk-restore-row")) {
                            Text("$name ($files)", color = c.textPrimary, modifier = Modifier.weight(1f))
                            if (original != null) {
                                Box(Modifier.testTag("bk-check")) { ExplorerDialogButton(stringResource(R.string.bk_check), { scope.launch { val p = withContext(Dispatchers.IO) { DeviceBackup.restorePlan(File(target), name, original) }; plans = plans + (name to (p?.actions?.count { it.op == SyncOp.COPY_TO_RIGHT } ?: 0)) } }) }
                                Box(Modifier.testTag("bk-restore")) { ExplorerDialogButton(stringResource(R.string.bk_restore_one), { scope.launch {
                                    val r = withContext(Dispatchers.IO) { DeviceBackup.restore(File(target), name, original) }
                                    message = restoredText.format(r?.done ?: 0); plans = plans - name
                                    onDone("restore", r != null && r.failed.isEmpty(), message.orEmpty())
                                } }) }
                            }
                        }
                        plans[name]?.let { Text(wouldText.format(it), color = c.textSecondary, style = FluentTheme.typography.caption, modifier = Modifier.testTag("bk-plan")) }
                    }
                    if (savedApks.isNotEmpty()) {
                        Text(stringResource(R.string.bk_apk_list), color = c.textSecondary, style = FluentTheme.typography.caption)
                        savedApks.take(40).forEach { f ->
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(f.parentFile?.name + "/" + f.name, color = c.textPrimary, maxLines = 1, modifier = Modifier.weight(1f))
                                ExplorerDialogButton(stringResource(R.string.bk_install), { onInstall(f.path) })
                            }
                        }
                    }
                }
            }
        }
        message?.let { Text(it, color = c.textPrimary, modifier = Modifier.testTag("bk-message")) }
    }
}

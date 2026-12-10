package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.ExplorerTabs
import java.io.File

/** Updates center: update history, the open-source components with their licenses, and a backup of the settings. */
@Composable
fun UpdatesCenterDialog(
    history: UpdateHistory, settings: ExplorerSettings, version: String, saveInto: String?,
    onCheck: (() -> Unit)?, onSaved: () -> Unit, onClose: () -> Unit,
) {
    val c = FluentTheme.colors
    var tab by remember { mutableIntStateOf(0) }
    var message by remember { mutableStateOf<String?>(null) }
    var tick by remember { mutableIntStateOf(0) }
    val saved = stringResource(R.string.uc_backup_saved)
    val failed = stringResource(R.string.uc_backup_failed)
    val restored = stringResource(R.string.uc_backup_restored)
    ExplorerDialog(
        title = stringResource(R.string.uc_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true) },
    ) {
        ExplorerTabs(
            listOf(stringResource(R.string.uc_tab_history), stringResource(R.string.uc_tab_components), stringResource(R.string.uc_tab_backup)),
            tab, { tab = it; message = null }, minPanelHeight = 260.dp,
        ) {
            when (tab) {
                0 -> {
                    Text(stringResource(R.string.uc_version, version), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.testTag("uc-version"))
                    Text(stringResource(R.string.uc_channel), style = FluentTheme.typography.caption, color = c.textSecondary)
                    Text(stringResource(R.string.uc_no_rollback), style = FluentTheme.typography.caption, color = c.textSecondary)
                    if (onCheck != null) ExplorerDialogButton(stringResource(R.string.uc_check), onCheck)
                    val entries = remember(tick) { history.entries() }
                    if (entries.isEmpty()) Text(stringResource(R.string.uc_no_history), color = c.textSecondary, modifier = Modifier.testTag("uc-no-history"))
                    Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                        entries.forEach { e ->
                            val label = when (e.event) {
                                "first-run" -> stringResource(R.string.uc_ev_first_run); "updated" -> stringResource(R.string.uc_ev_updated)
                                "available" -> stringResource(R.string.uc_ev_available); "up-to-date" -> stringResource(R.string.uc_ev_up_to_date)
                                "check-failed" -> stringResource(R.string.uc_ev_check_failed); "install-started" -> stringResource(R.string.uc_ev_install_started)
                                "install-failed" -> stringResource(R.string.uc_ev_install_failed); else -> e.event
                            }
                            Text(
                                java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(e.time) + "  ·  " + label + if (e.version.isNotEmpty()) " ${e.version}" else "",
                                color = c.textPrimary, style = FluentTheme.typography.caption, modifier = Modifier.padding(vertical = 2.dp).testTag("uc-history"),
                            )
                        }
                    }
                }
                1 -> {
                    Text(stringResource(R.string.uc_components_note), style = FluentTheme.typography.caption, color = c.textSecondary)
                    Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                        OpenSource.components.forEach { k ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("uc-component")) {
                                Text("${k.name}  ${k.version}", style = FluentTheme.typography.bodyStrong, color = c.textPrimary)
                                Text("${k.license}  ·  ${k.purpose}", style = FluentTheme.typography.caption, color = c.textSecondary)
                            }
                        }
                    }
                }
                else -> {
                    Text(stringResource(R.string.uc_backup_note), color = c.textSecondary)
                    message?.let { Text(it, color = c.textPrimary, modifier = Modifier.testTag("uc-message")) }
                    if (saveInto == null) Text(stringResource(R.string.uc_backup_no_folder), color = c.textSecondary)
                    else {
                        ExplorerDialogButton(stringResource(R.string.uc_backup_save), {
                            val f = SettingsBackup.save(settings, File(saveInto))
                            message = if (f != null) saved.format(f.name) else failed
                            if (f != null) { onSaved(); tick++ }
                        })
                        val found = remember(tick, message) { SettingsBackup.findIn(File(saveInto)) }
                        if (found.isEmpty()) Text(stringResource(R.string.uc_backup_none), color = c.textSecondary)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            found.forEach { f ->
                                ExplorerDialogButton(stringResource(R.string.uc_backup_restore, f.name), {
                                    message = if (SettingsBackup.restore(settings, f)) restored else failed
                                })
                            }
                        }
                    }
                }
            }
        }
    }
}

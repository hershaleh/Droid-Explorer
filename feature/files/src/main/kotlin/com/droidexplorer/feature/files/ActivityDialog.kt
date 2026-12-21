package com.droidexplorer.feature.files

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentCheckBox

/** Activity center: what ran, what is running, how each ended (with details), unread ones marked. */
@Composable
fun ActivityDialog(log: ActivityLog, settings: ExplorerSettings? = null, onClose: () -> Unit) {
    val c = FluentTheme.colors
    var open by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf(ActivityFilter.ALL) }
    var notify by remember { mutableStateOf(settings?.bool("notifyDone", true) ?: true) }
    val entries = filter.apply(log.entries())
    val close = { log.markAllRead(); onClose() }
    ExplorerDialog(
        title = stringResource(R.string.ac_title),
        onDismissRequest = close,
        buttons = {
            ExplorerDialogButton(stringResource(R.string.ac_clear), { log.clear() })
            ExplorerDialogButton(stringResource(R.string.viewer_close), close, isDefault = true)
        },
    ) {
        Text(stringResource(R.string.ac_summary, log.running(), log.unread()), color = c.textSecondary, modifier = Modifier.testTag("ac-summary"))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ActivityFilter.values().forEach { f ->
                Box(Modifier.testTag("ac-filter-" + f.name.lowercase())) {
                    ExplorerDialogButton(stringResource(when (f) { ActivityFilter.ALL -> R.string.ac_f_all; ActivityFilter.PROBLEMS -> R.string.ac_f_problems; ActivityFilter.UNREAD -> R.string.ac_f_unread }), { filter = f }, isDefault = filter == f)
                }
            }
        }
        if (settings != null) FluentCheckBox(notify, { notify = it; settings.putBool("notifyDone", it) }, label = stringResource(R.string.ac_notify), modifier = Modifier.testTag("ac-notify"))
        if (entries.isEmpty()) Text(stringResource(R.string.ac_empty), color = c.textPrimary, modifier = Modifier.testTag("ac-empty"))
        Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
            entries.forEach { e ->
                val status = when (e.status) {
                    ActivityStatus.RUNNING -> stringResource(R.string.ac_running); ActivityStatus.DONE -> stringResource(R.string.ac_done)
                    ActivityStatus.PARTIAL -> stringResource(R.string.ac_partial); ActivityStatus.FAILED -> stringResource(R.string.ac_failed)
                    ActivityStatus.CANCELLED -> stringResource(R.string.ac_cancelled); else -> stringResource(R.string.ac_interrupted)
                }
                val kind = when (e.kind) {
                    "copy" -> stringResource(R.string.ac_k_copy); "move" -> stringResource(R.string.ac_k_move)
                    "compress" -> stringResource(R.string.ac_k_compress); "extract" -> stringResource(R.string.ac_k_extract); "scheduled" -> stringResource(R.string.ac_k_scheduled); "automation" -> stringResource(R.string.ac_k_automation); "backup" -> stringResource(R.string.ac_k_backup); else -> e.kind
                }
                Column(Modifier.fillMaxWidth().clickable { open = if (open == e.id) null else e.id }.padding(vertical = 5.dp).testTag("ac-entry")) {
                    Text(
                        (if (!e.read) "● " else "") + "$status · $kind",
                        color = c.textPrimary, style = FluentTheme.typography.bodyStrong,
                        fontWeight = if (!e.read) FontWeight.Bold else null,
                    )
                    Text(
                        java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(e.time) + "  ·  " + e.title,
                        color = c.textSecondary, style = FluentTheme.typography.caption, maxLines = if (open == e.id) 5 else 1,
                    )
                    if (open == e.id && e.detail.isNotEmpty()) Text(e.detail, color = c.textPrimary, style = FluentTheme.typography.caption, modifier = Modifier.testTag("ac-detail"))
                }
            }
        }
    }
}

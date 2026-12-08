package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Sync folders": pick a mode, review exactly what would change, then run. The left folder is the source. */
@Composable
fun SyncDialog(left: String, right: String, onDone: () -> Unit, onClose: () -> Unit) {
    var mode by remember { mutableStateOf(SyncMode.BACKUP) }
    var plan by remember(mode) { mutableStateOf<SyncPlan?>(null) }
    var running by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<SyncReport?>(null) }
    val scope = rememberCoroutineScope()
    val c = FluentTheme.colors
    val progressFmt = stringResource(R.string.sy_progress)
    LaunchedEffect(mode, report) { plan = null; plan = withContext(Dispatchers.IO) { FolderSync.plan(File(left), File(right), mode) { isActive } } }
    ExplorerDialog(
        title = stringResource(R.string.sy_title),
        onDismissRequest = { if (!running) onClose() },
        buttons = {
            val p = plan
            ExplorerDialogButton(stringResource(R.string.sy_run), {
                val chosen = p ?: return@ExplorerDialogButton
                running = true
                scope.launch {
                    val stamp = SimpleDateFormat("yyyy-MM-dd HH.mm.ss", Locale.US).format(Date())
                    report = withContext(Dispatchers.IO) { FolderSync.run(File(left), File(right), chosen, stamp, { isActive }) { d, t -> progress = progressFmt.format(d, t) } }
                    running = false; onDone()
                }
            }, isDefault = true, enabled = p != null && !p.isEmpty && !running)
            ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, enabled = !running)
        },
    ) {
        Text("${left.substringAfterLast('/')}  →  ${right.substringAfterLast('/')}", style = FluentTheme.typography.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(SyncMode.BACKUP to R.string.sy_backup, SyncMode.MIRROR to R.string.sy_mirror, SyncMode.TWO_WAY to R.string.sy_two_way).forEach { (m, label) ->
                ExplorerDialogButton((if (m == mode) "● " else "") + stringResource(label), { mode = m }, enabled = !running)
            }
        }
        Text(stringResource(when (mode) { SyncMode.BACKUP -> R.string.sy_backup_hint; SyncMode.MIRROR -> R.string.sy_mirror_hint; SyncMode.TWO_WAY -> R.string.sy_two_way_hint }), color = c.textSecondary)
        report?.let { r ->
            Text(stringResource(R.string.sy_done, r.done, formatBytes(r.bytes)), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.testTag("sy-report"))
            if (r.failed.isNotEmpty()) Text(stringResource(R.string.sy_failed, r.failed.size, r.failed.first()), color = c.critical)
        }
        if (running) Text(progress, color = c.textSecondary)
        val p = plan
        if (p == null) Text(stringResource(R.string.cmp_working), color = c.textSecondary)
        else {
            Text(
                stringResource(R.string.sy_plan, p.count(SyncOp.COPY_TO_RIGHT), p.count(SyncOp.COPY_TO_LEFT), p.count(SyncOp.ARCHIVE_RIGHT), p.count(SyncOp.SKIP_CONFLICT)),
                style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.testTag("sy-plan"),
            )
            if (p.unreadable > 0) Text(stringResource(R.string.an_partial, p.unreadable), color = c.critical)
            if (p.actions.isEmpty()) Text(stringResource(R.string.cmp_nothing), color = c.textSecondary, modifier = Modifier.testTag("sy-nothing"))
            Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()).fillMaxWidth()) {
                p.actions.filter { it.op != SyncOp.MKDIR_LEFT && it.op != SyncOp.MKDIR_RIGHT }.forEach { a ->
                    val sign = when (a.op) { SyncOp.COPY_TO_RIGHT -> "→"; SyncOp.COPY_TO_LEFT -> "←"; SyncOp.ARCHIVE_RIGHT -> "✕"; else -> "?" }
                    Text("$sign  ${a.relPath}", color = if (a.op == SyncOp.ARCHIVE_RIGHT || a.op == SyncOp.SKIP_CONFLICT) c.critical else c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("sy-row"))
                }
            }
        }
    }
}

package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerComboBox
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentTextBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val EVERY = listOf(1, 6, 24, 168)

/** Scheduled tasks: backups, syncs and clean-ups that run by themselves, with last and next run and the last result. */
@Composable
fun ScheduledDialog(store: ScheduledStore, startFolder: String?, rules: AutomationStore? = null, tags: TagStore? = null, onChanged: (List<ScheduledTask>, Collection<String>) -> Unit, onClose: () -> Unit) {
    val c = FluentTheme.colors
    val scope = rememberCoroutineScope()
    var tick by remember { mutableIntStateOf(0) }
    val tasks = remember(tick) { store.all() }
    var adding by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<String?>(null) }
    var kind by remember { mutableStateOf(TaskKind.SYNC) }
    var left by remember { mutableStateOf(startFolder.orEmpty()) }
    var right by remember { mutableStateOf("") }
    var mode by remember { mutableIntStateOf(0) }
    var every by remember { mutableIntStateOf(2) }
    var running by remember { mutableStateOf<String?>(null) }
    val ruleList = remember(tick, adding) { rules?.all().orEmpty() }
    var ruleIdx by remember { mutableIntStateOf(0) }
    val fmt = remember { java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT) }
    fun changed(before: Collection<String>) { tick++; onChanged(store.all(), before) }
    val modes = listOf(SyncMode.BACKUP to R.string.sy_backup, SyncMode.MIRROR to R.string.sy_mirror, SyncMode.TWO_WAY to R.string.sy_two_way)
    val kindLabels = listOf(stringResource(R.string.sch_k_sync), stringResource(R.string.sch_k_cleanup)) + if (ruleList.isNotEmpty()) listOf(stringResource(R.string.sch_k_rule)) else emptyList()
    val kindIds = listOf(TaskKind.SYNC, TaskKind.CLEANUP, TaskKind.RULE)
    val everyLabels = listOf(stringResource(R.string.sch_hourly), stringResource(R.string.sch_6h), stringResource(R.string.sch_daily), stringResource(R.string.sch_weekly))
    ExplorerDialog(
        title = stringResource(R.string.sch_title),
        onDismissRequest = onClose,
        buttons = {
            if (!adding) ExplorerDialogButton(stringResource(R.string.sch_add), { adding = true })
            ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true)
        },
    ) {
        if (adding) {
            ExplorerComboBox(kindLabels[kindIds.indexOf(kind).coerceIn(0, kindLabels.lastIndex)], kindLabels, { kind = kindIds[it] }, Modifier.fillMaxWidth().testTag("sch-kind"))
            if (kind != TaskKind.RULE) {
                Text(stringResource(if (kind == TaskKind.SYNC) R.string.sch_source else R.string.sch_folder), color = c.textSecondary)
                FluentTextBox(left, { left = it }, Modifier.fillMaxWidth().testTag("sch-left"))
            } else {
                val names = ruleList.map { it.name.ifBlank { it.id } }
                ExplorerComboBox(names.getOrElse(ruleIdx) { "" }, names, { ruleIdx = it }, Modifier.fillMaxWidth().testTag("sch-rule"))
                Text(stringResource(R.string.sch_rule_note), color = c.textSecondary, style = FluentTheme.typography.caption)
            }
            if (kind == TaskKind.SYNC) {
                Text(stringResource(R.string.sch_target), color = c.textSecondary)
                FluentTextBox(right, { right = it }, Modifier.fillMaxWidth().testTag("sch-right"))
                ExplorerComboBox(stringResource(modes[mode].second), modes.map { stringResource(it.second) }, { mode = it }, Modifier.fillMaxWidth().testTag("sch-mode"))
            } else if (kind == TaskKind.CLEANUP) Text(stringResource(R.string.sch_cleanup_note), color = c.textSecondary, style = FluentTheme.typography.caption)
            ExplorerComboBox(everyLabels[every], everyLabels, { every = it }, Modifier.fillMaxWidth().testTag("sch-every"))
            val valid = if (kind == TaskKind.RULE) ruleList.isNotEmpty() else left.isNotBlank() && (kind == TaskKind.CLEANUP || (right.isNotBlank() && right != left))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ExplorerDialogButton(stringResource(R.string.sch_save), {
                    val before = store.all().map { it.id }
                    val rule = if (kind == TaskKind.RULE) ruleList.getOrNull(ruleIdx) else null
                    val n = if (rule != null) rule.name.ifBlank { rule.id } else if (kind == TaskKind.SYNC) "${left.substringAfterLast('/')} → ${right.substringAfterLast('/')}" else left.substringAfterLast('/')
                    val old = editing?.let { store.get(it) }
                    val fresh = ScheduledTask(old?.id ?: store.newId(), kind, n, rule?.id ?: left.trim(), if (kind == TaskKind.SYNC) right.trim() else "", modes[mode].first, EVERY[every], old?.enabled ?: true, old?.created ?: System.currentTimeMillis())
                    store.put(if (old != null) fresh.copy(lastRun = old.lastRun, lastOk = old.lastOk, lastResult = old.lastResult) else fresh)
                    adding = false; editing = null; changed(before)
                }, enabled = valid)
                ExplorerDialogButton(stringResource(R.string.dlg_cancel), { adding = false; editing = null })
            }
        } else {
            if (tasks.isEmpty()) Text(stringResource(R.string.sch_empty), color = c.textPrimary, modifier = Modifier.testTag("sch-empty"))
            Text(stringResource(R.string.sch_note), color = c.textSecondary, style = FluentTheme.typography.caption)
            Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
                tasks.forEach { t ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).testTag("sch-task")) {
                        Text((if (t.enabled) "" else stringResource(R.string.sch_off) + " · ") + stringResource(when (t.kind) { TaskKind.SYNC -> R.string.sch_k_sync; TaskKind.RULE -> R.string.sch_k_rule; else -> R.string.sch_k_cleanup }) + " · " + t.name, style = FluentTheme.typography.bodyStrong, color = c.textPrimary)
                        Text(stringResource(R.string.sch_every, everyLabels[EVERY.indexOf(t.everyHours).coerceAtLeast(0)]) + "  ·  " + stringResource(R.string.sch_next, fmt.format(t.nextRun)), color = c.textSecondary, style = FluentTheme.typography.caption)
                        Text(
                            if (t.lastRun == 0L) stringResource(R.string.sch_never) else stringResource(if (t.lastOk) R.string.sch_last_ok else R.string.sch_last_failed, fmt.format(t.lastRun), t.lastResult),
                            color = c.textSecondary, style = FluentTheme.typography.caption, modifier = Modifier.testTag("sch-last"),
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            ExplorerDialogButton(stringResource(if (running == t.id) R.string.cmp_working else R.string.sch_run_now), {
                                if (running == null) { running = t.id; scope.launch {
                                    val out = withContext(Dispatchers.IO) { TaskRunner.run(t, rules = rules, tags = tags) }
                                    store.get(t.id)?.let { store.put(it.copy(lastRun = System.currentTimeMillis(), lastOk = out.ok, lastResult = out.text)) }
                                    running = null; tick++
                                } }
                            })
                            ExplorerDialogButton(stringResource(if (t.enabled) R.string.sch_disable else R.string.sch_enable), { val b = store.all().map { it.id }; store.put(t.copy(enabled = !t.enabled)); changed(b) })
                            ExplorerDialogButton(stringResource(R.string.sch_edit), {
                                editing = t.id; kind = t.kind; left = if (t.kind == TaskKind.RULE) "" else t.left; right = t.right
                                mode = modes.indexOfFirst { it.first == t.mode }.coerceAtLeast(0); every = EVERY.indexOf(t.everyHours).coerceAtLeast(0)
                                ruleIdx = ruleList.indexOfFirst { it.id == t.left }.coerceAtLeast(0); adding = true
                            })
                            ExplorerDialogButton(stringResource(R.string.sch_duplicate), {
                                val b = store.all().map { it.id }
                                store.put(t.copy(id = store.newId(), created = System.currentTimeMillis(), lastRun = 0, lastOk = true, lastResult = ""))
                                changed(b)
                            })
                            ExplorerDialogButton(stringResource(R.string.sch_delete), { val b = store.all().map { it.id }; store.remove(t.id); changed(b) })
                        }
                    }
                }
            }
        }
    }
}

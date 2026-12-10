package com.droidexplorer.feature.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.ExplorerTabs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * "Task manager": memory, CPU, battery and temperature as far as Android shows them, recently used apps
 * (with usage access), and, on a rooted phone, every process. Stopping is offered only for ordinary apps,
 * and Android may ignore it; system processes are only shown.
 */
@Composable
fun TasksDialog(onClose: () -> Unit) {
    val context = LocalContext.current
    val c = FluentTheme.colors
    var tab by remember { mutableIntStateOf(0) }
    var tick by remember { mutableIntStateOf(0) }
    var load by remember { mutableStateOf<SystemLoad?>(null) }
    var access by remember { mutableStateOf(false) }
    var apps by remember { mutableStateOf<List<RecentApp>?>(null) }
    var procs by remember { mutableStateOf<List<ProcEntry>?>(null) }
    var procsLoaded by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(tick) {
        withContext(Dispatchers.IO) {
            val a = TaskInfo.sampleCpu()
            if (a != null) delay(400)
            val b = a?.let { TaskInfo.sampleCpu() }
            load = TaskInfo.load(context, if (a != null && b != null) TaskInfo.cpuPercent(a, b) else null)
            access = TaskInfo.hasUsageAccess(context)
            apps = TaskInfo.recentApps(context)
        }
    }
    LaunchedEffect(tab, tick) {
        if (tab == 1) { procsLoaded = false; procs = withContext(Dispatchers.IO) { TaskInfo.processes() }; procsLoaded = true }
    }
    val stopped = stringResource(R.string.tm_stopped)
    val failed = stringResource(R.string.tm_stop_failed)
    ExplorerDialog(
        title = stringResource(R.string.tm_title),
        onDismissRequest = onClose,
        buttons = {
            ExplorerDialogButton(stringResource(R.string.tm_refresh), { tick++ })
            ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true)
        },
    ) {
        load?.let { l ->
            val used = l.memTotal - l.memAvailable
            Column(Modifier.testTag("tm-summary")) {
                Text(stringResource(R.string.tm_memory, formatBytes(used), formatBytes(l.memTotal)), color = c.textPrimary)
                Text(stringResource(R.string.tm_cpu, l.cpuPercent?.let { "$it%" } ?: stringResource(R.string.tm_unavailable)), color = c.textPrimary)
                Text(
                    stringResource(R.string.tm_battery, l.batteryPercent?.let { "$it%" } ?: "—", l.batteryTempC?.let { "%.1f°C".format(it) } ?: "—"),
                    color = c.textPrimary,
                )
                Text(stringResource(R.string.tm_uptime, formatDuration(l.uptimeMs)), color = c.textSecondary)
            }
        }
        message?.let { Text(it, color = c.textPrimary, modifier = Modifier.testTag("tm-message")) }
        ExplorerTabs(listOf(stringResource(R.string.tm_tab_apps), stringResource(R.string.tm_tab_procs)), tab, { tab = it }, minPanelHeight = 200.dp) {
            if (tab == 0) {
                if (!access) {
                    Text(stringResource(R.string.tm_need_access), color = c.textSecondary, modifier = Modifier.testTag("tm-need-access"))
                    ExplorerDialogButton(stringResource(R.string.tm_grant), { startSafely(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) })
                } else {
                    val list = apps
                    if (list == null) Text(stringResource(R.string.cmp_working), color = c.textSecondary)
                    else if (list.isEmpty()) Text(stringResource(R.string.tm_no_apps), color = c.textSecondary)
                    else Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                        list.forEach { a ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("tm-app")) {
                                Text(a.label, style = FluentTheme.typography.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    stringResource(R.string.tm_app_line, java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(a.lastUsed), (a.foregroundMs / 60_000).toString()),
                                    style = FluentTheme.typography.caption, color = c.textSecondary,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    ExplorerDialogButton(stringResource(R.string.apps_info), { startSafely(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}"))) })
                                    if (!a.isSystem) ExplorerDialogButton(stringResource(R.string.tm_stop), {
                                        message = if (TaskInfo.stop(context, a.packageName)) stopped.format(a.label) else failed
                                    })
                                }
                            }
                        }
                    }
                }
            } else {
                val list = procs
                if (!procsLoaded) Text(stringResource(R.string.cmp_working), color = c.textSecondary)
                else if (list == null) Text(stringResource(R.string.tm_no_root), color = c.textSecondary, modifier = Modifier.testTag("tm-no-root"))
                else {
                    Text(stringResource(R.string.tm_procs_note, list.size), color = c.textSecondary, style = FluentTheme.typography.caption)
                    Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) {
                        list.take(200).forEach { p ->
                            Text("${p.name}  ·  PID ${p.pid} ← ${p.ppid}  ·  ${p.user}  ·  ${formatBytes(p.rssKb * 1024)}", color = c.textPrimary, style = FluentTheme.typography.caption, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(vertical = 2.dp).testTag("tm-proc"))
                        }
                    }
                }
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val m = ms / 60_000
    return if (m >= 60 * 24) "${m / (60 * 24)}d ${m / 60 % 24}h" else if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m"
}

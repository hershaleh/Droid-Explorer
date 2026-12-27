package com.droidexplorer.feature.files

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
import com.droidexplorer.ui.design.controls.FluentCheckBox
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * "Diagnostics": self-tests, the local error history, and a support report that is shown in full before it is saved
 * and is never sent anywhere by the app.
 */
@Composable
fun DiagnosticsDialog(versionName: String, saveInto: String?, onSaved: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var checks by remember { mutableStateOf<List<Check>?>(null) }
    var history by remember { mutableStateOf<List<LogEntry>>(emptyList()) }
    var includeDevice by remember { mutableStateOf(true) }
    var includeLog by remember { mutableStateOf(true) }
    var redact by remember { mutableStateOf(true) }
    var rangeIdx by remember { mutableStateOf(0) }
    val rangeLabels = listOf(stringResource(R.string.dg_range_all), stringResource(R.string.dg_range_day), stringResource(R.string.dg_range_week))
    val since = when (rangeIdx) { 1 -> System.currentTimeMillis() - 86_400_000L; 2 -> System.currentTimeMillis() - 7 * 86_400_000L; else -> 0L }
    var preview by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var refresh by remember { mutableStateOf(0) }
    val c = FluentTheme.colors
    LaunchedEffect(refresh) {
        withContext(Dispatchers.IO) { checks = Diagnostics.selfTests(context); history = AppLog.read(50) }
    }
    val res = context.resources
    val names = mapOf("app_storage" to R.string.dg_app_storage, "all_files" to R.string.dg_all_files, "free_space" to R.string.dg_free_space, "zip_engine" to R.string.dg_zip_engine, "log_file" to R.string.dg_log_file, "network" to R.string.dg_network)
    val label: (String) -> String = { k -> names[k]?.let { res.getString(it) } ?: k }
    val saved = stringResource(R.string.dg_saved)
    val failed = stringResource(R.string.dg_failed)
    ExplorerDialog(
        title = stringResource(R.string.dg_title),
        onDismissRequest = onClose,
        buttons = {
            if (saveInto != null) ExplorerDialogButton(stringResource(R.string.dg_export), {
                val text = Diagnostics.report(context, versionName, checks.orEmpty(), includeDevice, includeLog, redact, since, label)
                val f = Diagnostics.exportZip(File(saveInto), text)
                message = if (f != null) { onSaved(); saved.format(f.name) } else failed
            }, enabled = checks != null)
            ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true)
        },
    ) {
        message?.let { Text(it, color = c.textPrimary, modifier = Modifier.testTag("dg-message")) }
        val list = checks
        if (list == null) { Text(stringResource(R.string.cmp_working), color = c.textSecondary); return@ExplorerDialog }
        Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
            Text(stringResource(R.string.dg_tests), style = FluentTheme.typography.bodyStrong, color = c.textPrimary)
            list.forEach { k ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp).testTag("dg-check")) {
                    Text(if (k.ok) "✔" else "✖", color = if (k.ok) c.textPrimary else c.critical, modifier = Modifier.padding(end = 8.dp))
                    Text(label(k.id) + if (k.detail.isNotEmpty()) "  (${k.detail})" else "", color = c.textPrimary, modifier = Modifier.weight(1f))
                }
            }
            Text(stringResource(R.string.dg_history, history.size), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.padding(top = 8.dp))
            if (history.isEmpty()) Text(stringResource(R.string.dg_no_errors), color = c.textSecondary, modifier = Modifier.testTag("dg-no-errors"))
            history.take(20).forEach { e -> Text("${e.time.replace('T', ' ')}  ${e.tag}: ${e.message}", style = FluentTheme.typography.caption, color = c.textSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("dg-entry")) }
            Text(stringResource(R.string.dg_report), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.padding(top = 8.dp))
            Text(stringResource(R.string.dg_report_note), color = c.textSecondary)
            FluentCheckBox(includeDevice, { includeDevice = it }, label = stringResource(R.string.dg_include_device))
            FluentCheckBox(includeLog, { includeLog = it }, label = stringResource(R.string.dg_include_log))
            if (includeLog) com.droidexplorer.ui.design.controls.ExplorerComboBox(rangeLabels[rangeIdx], rangeLabels, { rangeIdx = it }, Modifier.fillMaxWidth().testTag("dg-range"))
            FluentCheckBox(redact, { redact = it }, label = stringResource(R.string.dg_redact), modifier = Modifier.testTag("dg-redact"))
            ExplorerDialogButton(stringResource(if (preview) R.string.dg_hide_preview else R.string.dg_preview), { preview = !preview })
            if (preview) Text(Diagnostics.report(context, versionName, list, includeDevice, includeLog, redact, since, label), style = FluentTheme.typography.caption, color = c.textPrimary, modifier = Modifier.testTag("dg-preview"))
            ExplorerDialogButton(stringResource(R.string.dg_clear), { AppLog.clear(); refresh++ })
        }
    }
}

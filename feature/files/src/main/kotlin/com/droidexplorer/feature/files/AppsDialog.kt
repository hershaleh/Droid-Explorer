package com.droidexplorer.feature.files

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.droidexplorer.ui.design.controls.FluentTextBox
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** "Apps": installed apps with size and version; extract the APK into the current folder, open, App info or uninstall. */
@Composable
fun AppsDialog(saveInto: String?, onExtracted: () -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    var apps by remember { mutableStateOf<List<AppEntry>?>(null) }
    var query by remember { mutableStateOf("") }
    var system by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val c = FluentTheme.colors
    var sort by remember { mutableStateOf(AppInventory.Sort.NAME) }
    var picked by remember { mutableStateOf(setOf<String>()) }
    var left by remember { mutableStateOf<List<AppInventory.Leftover>?>(null) }
    LaunchedEffect(system) { apps = null; apps = withContext(Dispatchers.IO) { AppInventory.list(context.packageManager, system) } }
    val saved = stringResource(R.string.apps_saved)
    val failed = stringResource(R.string.apps_failed)
    ExplorerDialog(
        title = stringResource(R.string.apps_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true) },
    ) {
        FluentTextBox(query, { query = it }, Modifier.fillMaxWidth().testTag("apps-search"), placeholder = stringResource(R.string.apps_search))
        FluentCheckBox(system, { system = it }, label = stringResource(R.string.apps_system), modifier = Modifier.testTag("apps-system"))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.testTag("apps-uninstall-selected")) {
                ExplorerDialogButton(stringResource(R.string.apps_uninstall_selected, picked.size), {
                    picked.forEach { startSafely(context, Intent(Intent.ACTION_DELETE, Uri.parse("package:$it"))) }
                    picked = emptySet()
                }, enabled = picked.isNotEmpty())
            }
            Box(Modifier.testTag("apps-sort")) {
                ExplorerDialogButton(stringResource(when (sort) { AppInventory.Sort.NAME -> R.string.apps_sort_name; AppInventory.Sort.SIZE -> R.string.apps_sort_size; AppInventory.Sort.NEWEST -> R.string.apps_sort_newest }), { sort = sort.next() })
            }
            if (saveInto != null) Box(Modifier.testTag("apps-export")) {
                ExplorerDialogButton(stringResource(R.string.apps_export), {
                    val r = AppInventory.exportTo(AppInventory.sorted(apps.orEmpty().filter { AppInventory.matches(it, query) }, sort), File(saveInto))
                    message = if (r != null) saved.format(r.name) else failed
                    if (r != null) onExtracted()
                }, enabled = apps != null)
            }
            Box(Modifier.testTag("apps-leftovers")) {
                ExplorerDialogButton(stringResource(R.string.apps_leftovers), {
                    scope.launch {
                        val installed = apps.orEmpty().map { it.packageName }.toSet() +
                            withContext(Dispatchers.IO) { AppInventory.list(context.packageManager, true).map { it.packageName } }
                        left = withContext(Dispatchers.IO) { AppInventory.leftovers(android.os.Environment.getExternalStorageDirectory(), installed) }
                    }
                })
            }
        }
        left?.let { l ->
            if (l.isEmpty()) Text(stringResource(R.string.apps_leftovers_none), color = c.textSecondary, modifier = Modifier.testTag("apps-leftovers-none"))
            else Column(Modifier.testTag("apps-leftovers-list")) {
                Text(stringResource(R.string.apps_leftovers_found, l.size, formatBytes(l.sumOf { it.bytes })), style = FluentTheme.typography.bodyStrong, color = c.textPrimary)
                l.forEach { o ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("${o.dir.parentFile?.name}/${o.packageName} · ${formatBytes(o.bytes)}", color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        ExplorerDialogButton(stringResource(R.string.apps_leftover_delete), {
                            scope.launch {
                                withContext(Dispatchers.IO) { o.dir.deleteRecursively() }
                                left = left?.filter { it != o }
                            }
                        })
                    }
                }
            }
        }
        message?.let { Text(it, color = c.textPrimary, modifier = Modifier.testTag("apps-message")) }
        val shown = apps?.filter { AppInventory.matches(it, query) }?.let { AppInventory.sorted(it, sort) }
        if (shown == null) Text(stringResource(R.string.cmp_working), color = c.textSecondary)
        else {
            Text(stringResource(R.string.apps_count, shown.size, formatBytes(shown.sumOf { it.bytes })), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.testTag("apps-count"))
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
                shown.forEach { a ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("apps-row")) {
                        if (!a.isSystem) FluentCheckBox(a.packageName in picked, { on -> picked = if (on) picked + a.packageName else picked - a.packageName }, label = stringResource(R.string.apps_pick), modifier = Modifier.testTag("apps-pick"))
                        Text(a.label + if (a.version.isNotEmpty()) "  ${a.version}" else "", style = FluentTheme.typography.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${a.packageName}  ·  ${formatBytes(a.bytes)}", style = FluentTheme.typography.caption, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            if (saveInto != null) ExplorerDialogButton(stringResource(R.string.apps_extract), {
                                scope.launch {
                                    val r = withContext(Dispatchers.IO) { AppInventory.extract(a, File(saveInto)) }
                                    message = if (r != null) saved.format(r.name) else failed
                                    if (r != null) onExtracted()
                                }
                            })
                            ExplorerDialogButton(stringResource(R.string.apps_info), { startSafely(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${a.packageName}"))) })
                            if (!a.isSystem) ExplorerDialogButton(stringResource(R.string.apps_uninstall), { startSafely(context, Intent(Intent.ACTION_DELETE, Uri.parse("package:${a.packageName}"))) })
                        }
                    }
                }
            }
        }
    }
}

internal fun startSafely(context: Context, intent: Intent) {
    try { context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { }
}

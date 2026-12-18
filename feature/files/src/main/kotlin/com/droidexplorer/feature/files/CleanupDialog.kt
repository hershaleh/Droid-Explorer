package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentCheckBox
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/** "Clean up": lists empty folders, empty files and leftovers; the person ticks what to remove, then confirms. */
@Composable
fun CleanupDialog(root: String, toBin: Boolean, onDelete: (List<String>) -> String?, onClose: () -> Unit, ignored: Set<String> = emptySet(), onIgnore: (List<String>) -> Unit = {}, onClearIgnored: () -> Unit = {}) {
    var scan by remember(root) { mutableStateOf<CleanScan?>(null) }
    var picked by remember(root) { mutableStateOf<Set<String>>(emptySet()) }
    var confirming by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var ignoredCount by remember { mutableStateOf(ignored.size) }
    var rescan by remember { mutableStateOf(0) }
    val activeIgnored = if (ignoredCount == 0) emptySet() else ignored
    val c = FluentTheme.colors
    LaunchedEffect(root, rescan) {
        val s = withContext(Dispatchers.IO) { Cleanup.scan(File(root), activeIgnored) { isActive } }
        scan = s ?: CleanScan(emptyList(), 0)
        // Empty folders and leftovers start ticked; empty files may be placeholders, so they start unticked.
        picked = s?.items?.filter { it.kind != CleanKind.EMPTY_FILE }?.map { it.path }?.toSet().orEmpty()
    }
    val items = scan?.items.orEmpty()
    val pickedItems = items.filter { it.path in picked }
    val pickedBytes = pickedItems.sumOf { it.bytes }
    ExplorerDialog(
        title = stringResource(R.string.cl_title),
        onDismissRequest = onClose,
        buttons = {
            ExplorerDialogButton(stringResource(R.string.cl_delete, pickedItems.size, formatBytes(pickedBytes)), { confirming = true }, isDefault = true, enabled = pickedItems.isNotEmpty())
            Box(Modifier.testTag("cl-ignore")) {
                ExplorerDialogButton(stringResource(R.string.cl_ignore), {
                    val chosen = pickedItems.map { it.path }
                    onIgnore(chosen); ignoredCount += chosen.size
                    scan = scan?.let { CleanScan(it.items.filter { i -> i.path !in chosen }, it.unreadable) }
                    picked = emptySet()
                }, enabled = pickedItems.isNotEmpty())
            }
            if (ignoredCount > 0) Box(Modifier.testTag("cl-clear-ignored")) {
                ExplorerDialogButton(stringResource(R.string.cl_clear_ignored, ignoredCount), { onClearIgnored(); ignoredCount = 0; scan = null; rescan++ })
            }
            ExplorerDialogButton(stringResource(R.string.viewer_close), onClose)
        },
    ) {
        val s = scan
        when {
            s == null -> Text(stringResource(R.string.cmp_working), color = c.textSecondary, modifier = Modifier.testTag("cl-working"))
            s.items.isEmpty() -> Text(stringResource(R.string.cl_none), color = c.textPrimary, modifier = Modifier.testTag("cl-none"))
            else -> {
                Text(stringResource(R.string.cl_summary, s.items.size), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.testTag("cl-summary"))
                if (s.unreadable > 0) Text(stringResource(R.string.an_partial, s.unreadable), color = c.critical)
                error?.let { Text(it, color = c.critical) }
                Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    CleanKind.values().forEach { k ->
                        val group = s.items.filter { it.kind == k }
                        if (group.isEmpty()) return@forEach
                        Text(
                            stringResource(when (k) { CleanKind.EMPTY_FOLDER -> R.string.cl_empty_folders; CleanKind.EMPTY_FILE -> R.string.cl_empty_files; CleanKind.TEMP -> R.string.cl_temp; CleanKind.COPY -> R.string.cl_copies }, group.size),
                            style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.padding(top = 8.dp),
                        )
                        group.forEach { i ->
                            FluentCheckBox(
                                checked = i.path in picked,
                                onCheckedChange = { on -> picked = if (on) picked + i.path else picked - i.path },
                                label = i.path.removePrefix(root.trimEnd('/') + "/") + if (i.bytes > 0) "  (${formatBytes(i.bytes)})" else "",
                                modifier = Modifier.testTag("cl-item"),
                            )
                        }
                    }
                }
            }
        }
    }
    if (confirming) {
        ClassicQuestionDialog(
            stringResource(R.string.cl_title),
            stringResource(if (toBin) R.string.cl_confirm_bin else R.string.cl_confirm_forever, pickedItems.size, formatBytes(pickedBytes)),
            {
                confirming = false
                val chosen = pickedItems.map { it.path }
                val failure = onDelete(chosen)
                error = failure
                if (failure == null) {
                    scan = scan?.let { CleanScan(it.items.filter { i -> i.path !in chosen }, it.unreadable) }
                    picked = emptySet()
                }
            },
            { confirming = false },
        )
    }
}

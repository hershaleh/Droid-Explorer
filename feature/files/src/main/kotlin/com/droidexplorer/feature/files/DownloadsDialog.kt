package com.droidexplorer.feature.files

import java.io.File
import androidx.compose.foundation.background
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentTextBox

/** "Downloads": paste web addresses, watch progress, pause, resume, cancel. Files land in [saveInto]. */
@Composable
fun DownloadsDialog(queue: DownloadQueue, saveInto: String?, settings: ExplorerSettings? = null, onClose: () -> Unit) {
    var url by remember { mutableStateOf("") }
    val c = FluentTheme.colors
    ExplorerDialog(
        title = stringResource(R.string.dl_title),
        onDismissRequest = onClose,
        buttons = {
            ExplorerDialogButton(stringResource(R.string.dl_clear), { queue.clearFinished() })
            ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true)
        },
    ) {
        if (saveInto == null) Text(stringResource(R.string.dl_no_folder), color = c.critical, modifier = Modifier.testTag("dl-no-folder"))
        else Text(stringResource(R.string.dl_into, saveInto), color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FluentTextBox(url, { url = it }, Modifier.weight(1f).testTag("dl-url"), placeholder = stringResource(R.string.dl_hint))
            ExplorerDialogButton(stringResource(R.string.dl_add), {
                if (saveInto != null && queue.importUrls(url, saveInto) > 0) url = ""
            }, enabled = saveInto != null && url.isNotBlank())
        }
        var listMsg by remember { mutableStateOf<String?>(null) }
        val savedMsg = stringResource(R.string.dl_list_saved)
        val noneMsg = stringResource(R.string.dl_list_none)
        val importedMsg = stringResource(R.string.dl_list_imported)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.testTag("dl-export")) {
                ExplorerDialogButton(stringResource(R.string.dl_list_export), {
                    val text = queue.exportUrls()
                    if (saveInto == null || text.isEmpty()) listMsg = noneMsg
                    else {
                        var f = File(saveInto, "downloads.txt"); var n = 2
                        while (f.exists()) { f = File(saveInto, "downloads ($n).txt"); n++ }
                        listMsg = if (runCatching { f.writeText(text + "\n") }.isSuccess) savedMsg.format(f.name) else noneMsg
                    }
                })
            }
            Box(Modifier.testTag("dl-import")) {
                ExplorerDialogButton(stringResource(R.string.dl_list_import), {
                    val f = if (saveInto == null) null else File(saveInto, "downloads.txt")
                    val n = if (f != null && f.isFile) queue.importUrls(runCatching { f.readText() }.getOrDefault(""), saveInto!!) else 0
                    listMsg = if (n > 0) importedMsg.format(n) else noneMsg
                }, enabled = saveInto != null)
            }
        }
        listMsg?.let { Text(it, color = c.textSecondary, modifier = Modifier.testTag("dl-list-msg")) }
        var limitText by remember { mutableStateOf(if (queue.limitBytesPerSec > 0) (queue.limitBytesPerSec / 1024).toString() else "") }
        var parallelText by remember { mutableStateOf(queue.maxParallel.toString()) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.dl_limit), color = c.textSecondary, style = FluentTheme.typography.caption)
                FluentTextBox(limitText, { v ->
                    limitText = v.filter { it.isDigit() }.take(7)
                    DownloadSettings.applyLimit(queue, settings, limitText)
                }, Modifier.fillMaxWidth().testTag("dl-limit"), placeholder = stringResource(R.string.dl_unlimited))
            }
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.dl_parallel), color = c.textSecondary, style = FluentTheme.typography.caption)
                FluentTextBox(parallelText, { v ->
                    parallelText = v.filter { it.isDigit() }.take(1)
                    DownloadSettings.applyParallel(queue, settings, parallelText)
                }, Modifier.fillMaxWidth().testTag("dl-parallel"))
            }
        }
        Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
            if (queue.items.isEmpty()) Text(stringResource(R.string.dl_none), color = c.textSecondary, modifier = Modifier.testTag("dl-none"))
            queue.items.forEach { i ->
                Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).testTag("dl-row")) {
                    Text(i.name, style = FluentTheme.typography.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    val pct = if (i.total > 0) (i.done * 100 / i.total).toInt() else -1
                    Text(
                        when (i.state) {
                            DownloadState.QUEUED -> stringResource(R.string.dl_queued)
                            DownloadState.RUNNING -> if (pct >= 0) "$pct%  ·  ${formatBytes(i.done)} / ${formatBytes(i.total)}" else formatBytes(i.done)
                            DownloadState.PAUSED -> stringResource(R.string.dl_paused, formatBytes(i.done))
                            DownloadState.DONE -> stringResource(R.string.dl_done)
                            DownloadState.FAILED -> stringResource(R.string.dl_failed, i.error.orEmpty())
                            DownloadState.CANCELLED -> stringResource(R.string.dl_cancelled)
                        },
                        style = FluentTheme.typography.caption, color = if (i.state == DownloadState.FAILED) c.critical else c.textSecondary,
                        modifier = Modifier.testTag("dl-status"),
                    )
                    if (i.state == DownloadState.RUNNING && i.total > 0) {
                        Box(Modifier.fillMaxWidth().padding(vertical = 2.dp).background(c.controlFill)) {
                            Box(Modifier.fillMaxWidth((i.done.toFloat() / i.total).coerceIn(0f, 1f)).padding(vertical = 2.dp).background(c.accent))
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (i.state == DownloadState.RUNNING || i.state == DownloadState.QUEUED) ExplorerDialogButton(stringResource(R.string.dl_pause), { queue.pause(i) })
                        if (i.state == DownloadState.PAUSED || i.state == DownloadState.FAILED) ExplorerDialogButton(stringResource(R.string.dl_resume), { queue.resume(i) })
                        if (i.state != DownloadState.DONE && i.state != DownloadState.CANCELLED) ExplorerDialogButton(stringResource(R.string.dl_cancel), { queue.cancel(i) })
                    }
                }
            }
        }
    }
}

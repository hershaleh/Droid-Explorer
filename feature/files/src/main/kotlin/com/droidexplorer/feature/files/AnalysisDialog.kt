package com.droidexplorer.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

private fun kindColor(k: AnalysisKind) = when (k) {
    AnalysisKind.IMAGES -> Color(0xFF0078D4)
    AnalysisKind.VIDEO -> Color(0xFF8764B8)
    AnalysisKind.AUDIO -> Color(0xFFE3008C)
    AnalysisKind.DOCUMENTS -> Color(0xFF107C10)
    AnalysisKind.ARCHIVES -> Color(0xFFCA5010)
    AnalysisKind.APPS -> Color(0xFF00B7C3)
    AnalysisKind.OTHER -> Color(0xFF7A7574)
}

/**
 * "Analyze storage": how much space a folder takes, by type, by item (a treemap) and its biggest files. Folders that
 * could not be read are said out loud, because then the totals are only part of the truth.
 */
@Composable
fun AnalysisDialog(
    root: String,
    onOpenFolder: (String) -> Unit,
    onReveal: (String) -> Unit,
    history: UsageHistory? = null,
    onClose: () -> Unit,
) {
    var earlier by remember(root) { mutableStateOf<UsageSnapshot?>(null) }
    var result by remember(root) { mutableStateOf<Analysis?>(null) }
    var progress by remember(root) { mutableStateOf("") }
    val c = FluentTheme.colors
    val scanning = stringResource(R.string.an_scanning)
    LaunchedEffect(root) {
        result = withContext(Dispatchers.IO) {
            StorageAnalyzer.scan(File(root), { isActive }, { files, bytes -> progress = scanning.format(files, formatBytes(bytes)) })
        }
    }
    LaunchedEffect(result) {
        val a = result ?: return@LaunchedEffect
        val h = history ?: return@LaunchedEffect
        withContext(Dispatchers.IO) {
            if (a.unreadable == 0) {
                earlier = h.of(root).firstOrNull()
                h.record(UsageSnapshot(root, System.currentTimeMillis(), a.totalBytes, a.children.associate { it.name to it.bytes }))
            }
        }
    }
    ExplorerDialog(
        title = stringResource(R.string.an_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true) },
    ) {
        val a = result
        if (a == null) {
            Text(progress.ifEmpty { scanning.format(0, formatBytes(0)) }, style = FluentTheme.typography.body, color = c.textSecondary, modifier = Modifier.testTag("an-progress"))
            return@ExplorerDialog
        }
        Column(Modifier.heightIn(max = 480.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(
                stringResource(R.string.an_summary, formatBytes(a.totalBytes), a.fileCount, a.folderCount),
                style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.testTag("an-summary"),
            )
            if (a.unreadable > 0) {
                Text(stringResource(R.string.an_partial, a.unreadable), style = FluentTheme.typography.body, color = c.critical, modifier = Modifier.testTag("an-partial"))
            }
            earlier?.let { old ->
                val ch = UsageHistory.compare(old, UsageSnapshot(root, 0, a.totalBytes, a.children.associate { it.name to it.bytes }))
                val date = java.text.DateFormat.getDateTimeInstance(java.text.DateFormat.SHORT, java.text.DateFormat.SHORT).format(java.util.Date(old.millis))
                Text(stringResource(R.string.an_since, date, (if (ch.totalDelta >= 0) "+" else "-") + formatBytes(Math.abs(ch.totalDelta))), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.padding(top = 6.dp).testTag("an-since"))
                if (UsageHistory.grewFast(old.totalBytes, a.totalBytes)) {
                    val top = ch.changes.firstOrNull { it.second > 0 }?.first
                    Text(stringResource(R.string.an_growth, formatBytes(ch.totalDelta)) + (top?.let { " · " + stringResource(R.string.an_growth_top, it) } ?: ""), style = FluentTheme.typography.bodyStrong, color = c.critical, modifier = Modifier.testTag("an-growth"))
                }
                ch.changes.take(6).forEach { (n, d) ->
                    Text((if (d >= 0) "▲ " else "▼ ") + n + "  " + (if (d >= 0) "+" else "-") + formatBytes(Math.abs(d)) + (if (n in ch.added) "  " + stringResource(R.string.an_new) else "") , color = c.textSecondary, style = FluentTheme.typography.caption, modifier = Modifier.testTag("an-change"))
                }
                if (ch.changes.isEmpty()) Text(stringResource(R.string.an_no_change), color = c.textSecondary, style = FluentTheme.typography.caption, modifier = Modifier.testTag("an-no-change"))
            }
            if (history != null) com.droidexplorer.ui.design.controls.FluentCheckBox(history.enabled, { history.enabled = it }, label = stringResource(R.string.an_remember), modifier = Modifier.testTag("an-remember"))
            if (a.totalBytes > 0) {
                Text(stringResource(R.string.an_by_item), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.padding(top = 6.dp))
                TreemapView(a.children.take(24), a.totalBytes, onOpenFolder, onReveal)
                Text(stringResource(R.string.an_by_type), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.padding(top = 6.dp))
                AnalysisKind.values().map { it to a.byKind.getValue(it) }.filter { it.second.files > 0 }.sortedByDescending { it.second.bytes }.forEach { (k, t) ->
                    Row(Modifier.fillMaxWidth().testTag("an-kind"), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(12.dp).background(kindColor(k)))
                        Text(kindLabel(k), color = c.textPrimary, modifier = Modifier.weight(1f))
                        Text("${formatBytes(t.bytes)}  ·  ${(t.bytes * 100 / a.totalBytes.coerceAtLeast(1))}%", color = c.textSecondary)
                    }
                    Box(Modifier.fillMaxWidth().height(4.dp).background(c.controlFill)) {
                        Box(Modifier.fillMaxWidth((t.bytes.toFloat() / a.totalBytes).coerceIn(0f, 1f)).height(4.dp).background(kindColor(k)))
                    }
                }
                Text(stringResource(R.string.an_largest), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.padding(top = 6.dp))
                a.largest.forEach { f ->
                    Row(Modifier.fillMaxWidth().clickable { onReveal(f.path) }.padding(vertical = 3.dp).testTag("an-file"), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(f.path.removePrefix(a.root.trimEnd('/') + "/"), color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                        Text(formatBytes(f.bytes), color = c.textSecondary)
                    }
                }
            }
        }
    }
}

@Composable
private fun kindLabel(k: AnalysisKind): String = stringResource(
    when (k) {
        AnalysisKind.IMAGES -> R.string.an_kind_images
        AnalysisKind.VIDEO -> R.string.an_kind_video
        AnalysisKind.AUDIO -> R.string.an_kind_audio
        AnalysisKind.DOCUMENTS -> R.string.an_kind_documents
        AnalysisKind.ARCHIVES -> R.string.an_kind_archives
        AnalysisKind.APPS -> R.string.an_kind_apps
        AnalysisKind.OTHER -> R.string.an_kind_other
    },
)

@Composable
private fun TreemapView(children: List<ChildSize>, total: Long, onOpenFolder: (String) -> Unit, onReveal: (String) -> Unit) {
    val c = FluentTheme.colors
    var size by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    Box(Modifier.fillMaxWidth().height(220.dp).onSizeChanged { size = it }.testTag("an-treemap")) {
        val density = LocalDensity.current
        val wPx = size.width.toFloat()
        val hPx = size.height.toFloat()
        val cells = remember(children, wPx, hPx) { com.droidexplorer.feature.files.Treemap.layout(children.map { it.bytes }, wPx, hPx) }
        cells.forEach { cell ->
            val child = children[cell.index]
            val color = if (child.isDirectory) Color(0xFF0078D4) else kindColor(StorageAnalyzer.kindOf(child.name))
            Box(
                Modifier
                    .offset { androidx.compose.ui.unit.IntOffset(cell.x.toInt(), cell.y.toInt()) }
                    .size(with(density) { cell.w.toDp() }, with(density) { cell.h.toDp() })
                    .background(color.copy(alpha = 0.85f))
                    .border(1.dp, c.surfaceStroke)
                    .clickable { if (child.isDirectory) onOpenFolder(child.path) else onReveal(child.path) }
                    .testTag("an-cell"),
            ) {
                if (cell.w > 90f && cell.h > 40f) {
                    Column(Modifier.padding(4.dp)) {
                        Text(child.name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, style = FluentTheme.typography.caption)
                        Text(formatBytes(child.bytes), color = Color.White.copy(alpha = 0.85f), maxLines = 1, style = FluentTheme.typography.caption)
                    }
                }
            }
        }
    }
}

package com.droidexplorer.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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

private sealed interface CompareResult {
    data class OfFiles(val d: FileDiff, val text: List<TextDiffLine>?) : CompareResult
    data class OfFolders(val d: FolderDiff) : CompareResult
}

/** "Compare": two files (same or not, and where they first differ) or two folders (what is only on one side, what differs). */
@Composable
fun CompareDialog(left: String, right: String, onReveal: (String) -> Unit, onClose: () -> Unit) {
    var result by remember(left, right) { mutableStateOf<CompareResult?>(null) }
    var showSame by remember { mutableStateOf(false) }
    val c = FluentTheme.colors
    LaunchedEffect(left, right) {
        result = withContext(Dispatchers.IO) {
            val a = File(left); val b = File(right)
            if (a.isDirectory) Compare.folders(a, b) { isActive }?.let { CompareResult.OfFolders(it) }
            else Compare.files(a, b).let { fd -> CompareResult.OfFiles(fd, if (fd.identical) null else TextDiff.ofFiles(a, b)) }
        }
    }
    ExplorerDialog(
        title = stringResource(R.string.cmp_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true) },
    ) {
        Text("${left.substringAfterLast('/')}  ↔  ${right.substringAfterLast('/')}", style = FluentTheme.typography.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        when (val r = result) {
            null -> Text(stringResource(R.string.cmp_working), color = c.textSecondary, modifier = Modifier.testTag("cmp-working"))
            is CompareResult.OfFiles -> {
                val d = r.d
                Text(
                    if (d.identical) stringResource(R.string.cmp_identical) else stringResource(R.string.cmp_different),
                    style = FluentTheme.typography.bodyStrong, color = if (d.identical) c.textPrimary else c.critical,
                    modifier = Modifier.testTag("cmp-file-result"),
                )
                Text(stringResource(R.string.cmp_sizes, formatBytes(d.leftSize), formatBytes(d.rightSize)), color = c.textSecondary)
                if (!d.identical) Text(stringResource(R.string.cmp_first_diff, d.firstDifference), color = c.textSecondary)
                if (!d.identical && MediaTags.isImage(File(left)) && MediaTags.isImage(File(right))) ImageCompareView(File(left), File(right))
                r.text?.let { all ->
                    val shown = TextDiff.hunks(all)
                    Text(stringResource(R.string.cmp_lines_summary, all.count { it.kind == LineKind.ADDED }, all.count { it.kind == LineKind.REMOVED }), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.testTag("cmp-lines-summary"))
                    Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) {
                        shown.forEach { l ->
                            val (mark, color) = when (l.kind) {
                                LineKind.ADDED -> "+" to Color(0xFF107C10)
                                LineKind.REMOVED -> "−" to Color(0xFFC42B1C)
                                LineKind.GAP -> "⋯" to c.textSecondary
                                LineKind.SAME -> " " to c.textSecondary
                            }
                            Text(
                                if (l.kind == LineKind.GAP) stringResource(R.string.cmp_gap, l.text.toInt()) else "$mark ${l.text}",
                                color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.fillMaxWidth().testTag("cmp-diff-line"),
                            )
                        }
                    }
                }
            }
            is CompareResult.OfFolders -> {
                val d = r.d
                Text(
                    stringResource(R.string.cmp_folder_summary, d.count(DiffKind.SAME), d.count(DiffKind.DIFFERENT), d.count(DiffKind.ONLY_LEFT), d.count(DiffKind.ONLY_RIGHT)),
                    style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.testTag("cmp-summary"),
                )
                if (d.unreadable > 0) Text(stringResource(R.string.an_partial, d.unreadable), color = c.critical)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    ExplorerDialogButton(stringResource(if (showSame) R.string.cmp_hide_same else R.string.cmp_show_same), { showSame = !showSame })
                }
                val shown = d.entries.filter { !it.isDirectory && (showSame || it.kind != DiffKind.SAME) }
                Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                    shown.forEach { e ->
                        val color = when (e.kind) {
                            DiffKind.ONLY_LEFT -> Color(0xFF0078D4)
                            DiffKind.ONLY_RIGHT -> Color(0xFF8764B8)
                            DiffKind.DIFFERENT -> Color(0xFFCA5010)
                            DiffKind.SAME -> Color(0xFF107C10)
                        }
                        Row(Modifier.fillMaxWidth().padding(vertical = 3.dp).testTag("cmp-row"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Box(Modifier.size(10.dp).background(color))
                            Text(e.relPath, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                            Text(
                                stringResource(
                                    when (e.kind) {
                                        DiffKind.ONLY_LEFT -> R.string.cmp_only_left
                                        DiffKind.ONLY_RIGHT -> R.string.cmp_only_right
                                        DiffKind.DIFFERENT -> R.string.cmp_changed
                                        DiffKind.SAME -> R.string.cmp_same
                                    },
                                ),
                                color = c.textSecondary,
                            )
                        }
                    }
                    if (shown.isEmpty()) Text(stringResource(R.string.cmp_nothing), color = c.textSecondary, modifier = Modifier.testTag("cmp-nothing"))
                }
            }
        }
    }
}

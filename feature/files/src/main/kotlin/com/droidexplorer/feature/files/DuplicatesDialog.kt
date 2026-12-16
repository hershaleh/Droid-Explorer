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
import androidx.compose.runtime.LaunchedEffect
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
import com.droidexplorer.ui.design.controls.FluentCheckBox
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

/**
 * "Find duplicate files": scans the folders, lists groups of identical files, and lets the person tick the copies to
 * remove. At least one copy of every group always stays unticked. Nothing is removed without the confirmation.
 */
@Composable
fun DuplicatesDialog(
    roots: List<String>,
    /** True when removing goes to the recycle bin (so it can be undone); false when it is permanent. */
    toBin: Boolean,
    onDelete: (List<String>) -> String?,
    onClose: () -> Unit,
    /** Look for pictures that look alike instead of files that are identical. */
    similar: Boolean = false,
) {
    var groups by remember(roots) { mutableStateOf<List<DupGroup>?>(null) }
    var progress by remember(roots) { mutableStateOf("") }
    var picked by remember(roots) { mutableStateOf<Set<String>>(emptySet()) }
    var confirming by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val c = FluentTheme.colors
    val listing = stringResource(R.string.dup_listing)
    val comparing = stringResource(R.string.dup_comparing)
    LaunchedEffect(roots) {
        groups = withContext(Dispatchers.IO) {
            val report = { phase: DupPhase, done: Int, total: Int -> progress = if (phase == DupPhase.LISTING) listing.format(done) else comparing.format(done, total) }
            if (similar) SimilarImages.scan(roots.map { File(it) }, isActive = { isActive }, onProgress = report)
            else DuplicateFinder.scan(roots.map { File(it) }, isActive = { isActive }, onProgress = report)
        } ?: emptyList()
    }

    val shown = groups
    val pickedSize = shown?.sumOf { g -> g.files.count { it.path in picked } * g.size } ?: 0L
    ExplorerDialog(
        title = stringResource(if (similar) R.string.sim_title else R.string.dup_title),
        onDismissRequest = onClose,
        buttons = {
            ExplorerDialogButton(
                stringResource(R.string.dup_delete, picked.size, formatBytes(pickedSize)),
                { confirming = true }, isDefault = true, enabled = picked.isNotEmpty(),
            )
            ExplorerDialogButton(stringResource(R.string.viewer_close), onClose)
        },
    ) {
        if (shown == null) {
            Text(progress.ifEmpty { stringResource(R.string.dup_listing).format(0) }, style = FluentTheme.typography.body, color = c.textSecondary, modifier = Modifier.testTag("dup-progress"))
        } else if (shown.isEmpty()) {
            Text(stringResource(R.string.dup_none), style = FluentTheme.typography.body, color = c.textPrimary, modifier = Modifier.testTag("dup-none"))
        } else {
            if (similar) Text(stringResource(R.string.sim_note), style = FluentTheme.typography.caption, color = c.textSecondary, modifier = Modifier.testTag("sim-note"))
            Text(
                stringResource(R.string.dup_summary, shown.size, formatBytes(shown.sumOf { it.wasted })),
                style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.testTag("dup-summary"),
            )
            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (similar) androidx.compose.foundation.layout.Box(Modifier.testTag("sim-keep-largest")) { ExplorerDialogButton(stringResource(R.string.sim_keep_largest), { picked = SimilarImages.allButLargest(shown) }) }
                ExplorerDialogButton(stringResource(R.string.dup_keep_newest), { picked = DuplicateFinder.allButOne(shown, keepNewest = true) })
                ExplorerDialogButton(stringResource(R.string.dup_keep_oldest), { picked = DuplicateFinder.allButOne(shown, keepNewest = false) })
                if (roots.size > 1) androidx.compose.foundation.layout.Box(Modifier.testTag("dup-keep-first")) {
                    ExplorerDialogButton(stringResource(R.string.dup_keep_in, File(roots.first()).name), { picked = DuplicateFinder.allOutside(shown, roots.first()) })
                }
                ExplorerDialogButton(stringResource(R.string.dup_clear), { picked = emptySet() })
            }
            error?.let { Text(it, color = c.critical, style = FluentTheme.typography.body) }
            Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                shown.forEach { g ->
                    Text(
                        stringResource(R.string.dup_group, File(g.files.first().path).name, formatBytes(g.size), g.files.size),
                        style = FluentTheme.typography.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    g.files.forEach { f ->
                        FluentCheckBox(
                            checked = f.path in picked,
                            onCheckedChange = { on ->
                                // The last copy of a group can never be ticked.
                                picked = if (!on) picked - f.path
                                else if (g.files.count { it.path in picked } + 1 >= g.files.size) picked
                                else picked + f.path
                            },
                            label = f.path,
                            modifier = Modifier.testTag("dup-file"),
                        )
                    }
                }
            }
        }
    }
    if (confirming) {
        ClassicQuestionDialog(
            stringResource(R.string.dup_confirm_title),
            stringResource(if (toBin) R.string.dup_confirm_bin else R.string.dup_confirm_forever, picked.size, formatBytes(pickedSize)),
            {
                confirming = false
                val chosen = picked.toList()
                val failure = onDelete(chosen)
                error = failure
                if (failure == null) {
                    groups = groups?.map { g -> DupGroup(g.size, g.files.filter { it.path !in chosen }) }?.filter { it.files.size > 1 }
                    picked = emptySet()
                }
            },
            { confirming = false },
        )
    }
}

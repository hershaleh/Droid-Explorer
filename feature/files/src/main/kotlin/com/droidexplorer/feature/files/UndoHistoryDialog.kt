package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton

/** What a recorded action touched, for the history list: the first item's name and how many more. */
object UndoDescribe {
    fun subject(op: UndoOp): Pair<String, Int> {
        val paths: List<String> = when (op) {
            is UndoOp.Renamed -> listOf(op.to)
            is UndoOp.BulkRenamed -> op.pairs.map { it.second }
            is UndoOp.CreatedFolder -> listOf(op.path)
            is UndoOp.Copied -> op.created
            is UndoOp.Moved -> op.pairs.map { it.second }
            is UndoOp.Deleted -> op.paths.ifEmpty { op.ids }
        }
        return (paths.firstOrNull()?.trimEnd('/')?.substringAfterLast('/') ?: "") to paths.size
    }
}

/** The last actions that can be undone; choosing a row undoes it and everything newer. */
@Composable
fun UndoHistoryDialog(ops: List<UndoOp>, onUndo: (Int) -> Unit, onClose: () -> Unit) {
    val c = FluentTheme.colors
    val labels = listOf(stringResource(R.string.undo_rename), stringResource(R.string.undo_new_folder), stringResource(R.string.undo_copy), stringResource(R.string.undo_move), stringResource(R.string.undo_delete))
    val more = stringResource(R.string.uh_more)
    ExplorerDialog(
        title = stringResource(R.string.uh_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true) },
    ) {
        if (ops.isEmpty()) { Text(stringResource(R.string.uh_empty), color = c.textSecondary, modifier = Modifier.testTag("uh-empty")); return@ExplorerDialog }
        Text(stringResource(R.string.uh_note), color = c.textSecondary, style = FluentTheme.typography.caption)
        Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            ops.forEachIndexed { i, op ->
                val label = labels[when (op) { is UndoOp.Renamed, is UndoOp.BulkRenamed -> 0; is UndoOp.CreatedFolder -> 1; is UndoOp.Copied -> 2; is UndoOp.Moved -> 3; is UndoOp.Deleted -> 4 }]
                val (name, n) = UndoDescribe.subject(op)
                Row(Modifier.fillMaxWidth().testTag("uh-row"), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(label + (if (name.isNotEmpty()) ": $name" else "") + (if (n > 1) " " + more.format(n - 1) else ""), color = c.textPrimary, maxLines = 1, modifier = Modifier.weight(1f))
                    Box(Modifier.testTag("uh-undo-$i")) { ExplorerDialogButton(stringResource(R.string.uh_do), { onUndo(i + 1) }) }
                }
            }
        }
    }
}

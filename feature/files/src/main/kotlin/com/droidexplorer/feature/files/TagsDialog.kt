package com.droidexplorer.feature.files

import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.mutableIntStateOf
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
import com.droidexplorer.ui.design.controls.FluentTextBox
import java.io.File

/** Labels: put labels on the selected items, and list everything carrying a label. */
@Composable
fun TagsDialog(store: TagStore, targets: List<String>, onShow: (String) -> Unit, onClose: () -> Unit) {
    val c = FluentTheme.colors
    var version by remember { mutableIntStateOf(0) }
    var text by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    ExplorerDialog(
        title = stringResource(R.string.tg_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true) },
    ) {
        @Suppress("UNUSED_EXPRESSION") version
        if (targets.isNotEmpty()) {
            Text(stringResource(R.string.tg_selected, targets.size), color = c.textSecondary)
            val common = targets.map { store.tagsOf(it).map { t -> t.lowercase() }.toSet() }.reduce { a, b -> a intersect b }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                store.all().filter { it.first.lowercase() in common }.forEach { (l, _) ->
                    Box(Modifier.testTag("tg-remove-$l")) { ExplorerDialogButton("$l ✕", { store.remove(targets, l); version++ }) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                FluentTextBox(text, { text = it }, Modifier.weight(1f).testTag("tg-input"), placeholder = stringResource(R.string.tg_new))
                Box(Modifier.testTag("tg-add")) { ExplorerDialogButton(stringResource(R.string.tg_add), { if (store.add(targets, text)) { text = ""; version++ } }) }
            }
        } else Text(stringResource(R.string.tg_hint), color = c.textSecondary, style = FluentTheme.typography.caption)
        val all = store.all()
        if (all.isEmpty()) Text(stringResource(R.string.tg_none), color = c.textSecondary, modifier = Modifier.testTag("tg-none"))
        Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState())) {
            all.forEach { (label, n) ->
                Text("$label  ($n)", style = FluentTheme.typography.bodyStrong, color = c.textPrimary,
                    modifier = Modifier.fillMaxWidth().clickable { open = if (open == label) null else label }.padding(vertical = 6.dp).testTag("tg-label"))
                if (open == label) store.pathsWith(label).forEach { p ->
                    Text(File(p).name.ifEmpty { p } + "  —  " + (File(p).parent ?: ""), color = c.textSecondary, style = FluentTheme.typography.caption,
                        modifier = Modifier.fillMaxWidth().clickable { onShow(p) }.padding(start = 16.dp, top = 3.dp, bottom = 3.dp).testTag("tg-item"))
                }
            }
        }
    }
}

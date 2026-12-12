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

/** Rules of the form "files in this folder that look like this are moved, copied or labelled". Run by hand, after a preview. */
@Composable
fun AutomationsDialog(
    store: AutomationStore, tags: TagStore, currentFolder: String, downloads: String, pictures: String,
    onRan: (title: String, ok: Boolean, detail: String) -> Unit, onClose: () -> Unit,
) {
    val c = FluentTheme.colors
    var version by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<AutoRule?>(null) }
    var preview by remember { mutableStateOf<Pair<String, List<AutoStep>>?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val doneText = stringResource(R.string.au_done)
    val failedText = stringResource(R.string.au_failed)
    val reasons = mapOf(
        "no-condition" to stringResource(R.string.au_r_no_condition), "no-source" to stringResource(R.string.au_r_no_source), "no-target" to stringResource(R.string.au_r_no_target),
        "no-tag" to stringResource(R.string.au_r_no_tag), "same-folder" to stringResource(R.string.au_r_same), "system" to stringResource(R.string.au_r_system),
    )
    val otherReason = stringResource(R.string.au_r_other)
    fun reason(code: String) = reasons[code] ?: otherReason
    val templateNames = listOf(stringResource(R.string.au_t_photos), stringResource(R.string.au_t_installers), stringResource(R.string.au_t_old))
    ExplorerDialog(
        title = stringResource(R.string.au_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true) },
    ) {
        @Suppress("UNUSED_EXPRESSION") version
        val e = editing
        if (e != null) { RuleForm(e, { store.put(it); editing = null; version++ }, { editing = null }); return@ExplorerDialog }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.testTag("au-new")) { ExplorerDialogButton(stringResource(R.string.au_new), { editing = AutoRule(store.newId(), "", true, currentFolder) }) }
            Box(Modifier.testTag("au-templates")) { ExplorerDialogButton(stringResource(R.string.au_templates), { AutomationStore.templates(downloads, pictures).forEachIndexed { i, r -> store.put(r.copy(name = templateNames[i])) }; version++ }) }
        }
        val rules = store.all()
        if (rules.isEmpty()) Text(stringResource(R.string.au_none), color = c.textSecondary, modifier = Modifier.testTag("au-none"))
        Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rules.forEach { r ->
                Column(Modifier.fillMaxWidth().testTag("au-rule")) {
                    Text(r.name.ifBlank { r.id } + if (r.enabled) "" else "  (" + stringResource(R.string.au_off) + ")", style = FluentTheme.typography.bodyStrong, color = c.textPrimary)
                    Text(describe(r), color = c.textSecondary, style = FluentTheme.typography.caption)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.testTag("au-preview")) { ExplorerDialogButton(stringResource(R.string.au_preview), { preview = r.name to AutomationStore.plan(r); message = AutomationStore.refusal(r)?.let { reason(it) } }) }
                        Box(Modifier.testTag("au-run")) { ExplorerDialogButton(stringResource(R.string.au_run), {
                            val res = AutomationStore.run(r, tags)
                            val ok = res.failed == 0 && res.firstError == null
                            message = if (res.firstError != null && res.done == 0 && res.failed == 0) reason(res.firstError) else doneText.format(res.done) + if (res.failed > 0) " · " + failedText.format(res.failed, res.firstError) else ""
                            onRan(r.name, ok, message.orEmpty()); preview = null
                        }) }
                        ExplorerDialogButton(stringResource(R.string.au_edit), { editing = r })
                        ExplorerDialogButton(stringResource(if (r.enabled) R.string.au_disable else R.string.au_enable), { store.put(r.copy(enabled = !r.enabled)); version++ })
                        Box(Modifier.testTag("au-delete")) { ExplorerDialogButton(stringResource(R.string.au_delete), { store.remove(r.id); version++ }) }
                    }
                }
            }
        }
        message?.let { Text(it, color = c.textSecondary, modifier = Modifier.testTag("au-message")) }
        preview?.let { (name, steps) ->
            Text(stringResource(R.string.au_preview_title, name, steps.size), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.testTag("au-preview-title"))
            steps.take(8).forEach { Text(File(it.from).name + (it.to?.let { t -> "  →  " + File(t).parent } ?: ""), color = c.textSecondary, style = FluentTheme.typography.caption, modifier = Modifier.testTag("au-step")) }
            if (steps.size > 8) Text("…", color = c.textSecondary)
        }
    }
}

@Composable
private fun describe(r: AutoRule): String {
    val parts = listOfNotNull(
        r.extensions.takeIf { it.isNotBlank() }?.let { "*.${it.replace(Regex("[ ,;]+"), ", *.")}" },
        r.nameContains.takeIf { it.isNotBlank() }?.let { "\"$it\"" },
        r.minKb.takeIf { it > 0 }?.let { "≥ $it KB" },
        r.olderDays.takeIf { it > 0 }?.let { stringResource(R.string.au_older, it) },
    )
    val act = when (r.action) { AutoAction.MOVE -> stringResource(R.string.au_a_move, r.target); AutoAction.COPY -> stringResource(R.string.au_a_copy, r.target); AutoAction.TAG -> stringResource(R.string.au_a_tag, r.tag) }
    return r.source + ": " + parts.joinToString(" · ") + "  →  " + act
}

@Composable
private fun RuleForm(start: AutoRule, onSave: (AutoRule) -> Unit, onCancel: () -> Unit) {
    var r by remember { mutableStateOf(start) }
    val c = FluentTheme.colors
    @Composable fun field(label: Int, value: String, tag: String, set: (String) -> Unit) {
        Text(stringResource(label), color = c.textSecondary, style = FluentTheme.typography.caption)
        FluentTextBox(value, set, Modifier.fillMaxWidth().testTag(tag))
    }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        field(R.string.au_f_name, r.name, "au-f-name") { r = r.copy(name = it) }
        field(R.string.au_f_source, r.source, "au-f-source") { r = r.copy(source = it) }
        field(R.string.au_f_ext, r.extensions, "au-f-ext") { r = r.copy(extensions = it) }
        field(R.string.au_f_contains, r.nameContains, "au-f-contains") { r = r.copy(nameContains = it) }
        field(R.string.au_f_minkb, if (r.minKb > 0) r.minKb.toString() else "", "au-f-minkb") { r = r.copy(minKb = it.filter(Char::isDigit).take(9).toLongOrNull() ?: 0) }
        field(R.string.au_f_older, if (r.olderDays > 0) r.olderDays.toString() else "", "au-f-older") { r = r.copy(olderDays = it.filter(Char::isDigit).take(5).toIntOrNull() ?: 0) }
        Box(Modifier.testTag("au-f-action")) {
            ExplorerDialogButton(stringResource(when (r.action) { AutoAction.MOVE -> R.string.au_do_move; AutoAction.COPY -> R.string.au_do_copy; AutoAction.TAG -> R.string.au_do_tag }),
                { r = r.copy(action = AutoAction.values()[(r.action.ordinal + 1) % AutoAction.values().size]) })
        }
        if (r.action == AutoAction.TAG) field(R.string.au_f_tag, r.tag, "au-f-tag") { r = r.copy(tag = it) }
        else field(R.string.au_f_target, r.target, "au-f-target") { r = r.copy(target = it) }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.testTag("au-f-save")) { ExplorerDialogButton(stringResource(R.string.au_save), { onSave(r.copy(name = r.name.trim().ifEmpty { r.id })) }, isDefault = true) }
            ExplorerDialogButton(stringResource(R.string.au_cancel), onCancel)
        }
    }
}

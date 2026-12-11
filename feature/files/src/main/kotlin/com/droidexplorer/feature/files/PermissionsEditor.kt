package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentCheckBox
import com.droidexplorer.ui.design.controls.FluentTextBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The editable part of the Security tab: tick the rights or type the octal number, then apply. Without Root only the
 * app's own files can be changed; "Apply with Root" asks the superuser (and also changes owner and group).
 * [su] is the superuser command, replaceable for tests.
 */
@Composable
internal fun PermissionsEditor(path: String, isFolder: Boolean, initialMode: Int, uid: Int?, gid: Int?, su: List<String> = listOf("su", "-c")) {
    val c = FluentTheme.colors
    val scope = rememberCoroutineScope()
    var mode by remember(path) { mutableStateOf(initialMode and 0xFFF) }
    var octal by remember(path) { mutableStateOf(Permissions.octal(initialMode)) }
    var recursive by remember(path) { mutableStateOf(false) }
    var owner by remember(path) { mutableStateOf(uid?.toString().orEmpty()) }
    var group by remember(path) { mutableStateOf(gid?.toString().orEmpty()) }
    var message by remember(path) { mutableStateOf<String?>(null) }
    var busy by remember(path) { mutableStateOf(false) }
    val done = stringResource(R.string.pe_done)
    val msgs = mapOf(
        "missing" to stringResource(R.string.pe_missing), "denied" to stringResource(R.string.pe_denied), "needs-root" to stringResource(R.string.pe_needs_root),
        "no-root" to stringResource(R.string.pe_no_root), "bad-name" to stringResource(R.string.pe_bad_name),
        "system" to stringResource(R.string.pe_refuse_system), "shallow" to stringResource(R.string.pe_refuse_shallow),
    )
    val unchangedOwner = uid?.toString().orEmpty() to gid?.toString().orEmpty()
    // What the item had before the last change made with Root, so that change can be taken back (not for whole folders).
    var current by remember(path) { mutableStateOf(Triple(initialMode and 0xFFF, unchangedOwner.first, unchangedOwner.second)) }
    var undo by remember(path) { mutableStateOf<Triple<Int, String, String>?>(null) }
    val restored = stringResource(R.string.pe_restored)
    fun run(root: Boolean) {
        busy = true; message = null
        scope.launch {
            val chown = owner != current.second || group != current.third
            val deep = recursive && isFolder
            val out = withContext(Dispatchers.IO) {
                Permissions.apply(path, mode, deep, if (root && chown) owner else "", if (root && chown) group else "", if (root) su else null)
            }
            if (out.ok && root) {
                undo = if (deep) null else current
                current = Triple(mode, if (chown) owner else current.second, if (chown) group else current.third)
            } else if (out.ok && !root && !deep) current = current.copy(first = mode)
            message = if (out.ok) done else msgs[out.message] ?: out.message
            busy = false
        }
    }
    fun undoLast() {
        val u = undo ?: return
        busy = true; message = null
        scope.launch {
            val chown = u.second != current.second || u.third != current.third
            val out = withContext(Dispatchers.IO) { Permissions.apply(path, u.first, false, if (chown) u.second else "", if (chown) u.third else "", su) }
            if (out.ok) { mode = u.first; octal = Permissions.octal(mode); owner = u.second; group = u.third; current = u; undo = null }
            message = if (out.ok) restored else msgs[out.message] ?: out.message
            busy = false
        }
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.pe_octal), color = c.textSecondary)
        FluentTextBox(octal, { octal = it; Permissions.parseOctal(it)?.let { m -> mode = m } }, Modifier.weight(1f).testTag("pe-octal"))
        Text(Permissions.symbolic(mode), color = c.textPrimary, modifier = Modifier.testTag("pe-symbolic"))
    }
    Row(Modifier.fillMaxWidth()) {
        Text("", Modifier.weight(1.4f))
        listOf(R.string.perm_read, R.string.perm_write, R.string.perm_exec).forEach { Text(stringResource(it), style = FluentTheme.typography.caption, color = c.textSecondary, modifier = Modifier.weight(1f)) }
    }
    listOf(Triple(R.string.perm_owner, 6, "owner"), Triple(R.string.perm_group, 3, "group"), Triple(R.string.perm_others, 0, "others")).forEach { (label, shift, key) ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(label), color = c.textPrimary, modifier = Modifier.weight(1.4f))
            listOf(4 to "r", 2 to "w", 1 to "x").forEach { (bit, name) ->
                androidx.compose.foundation.layout.Box(Modifier.weight(1f)) {
                    FluentCheckBox(mode shr shift and bit != 0, { mode = Permissions.toggle(mode, shift, bit); octal = Permissions.octal(mode) }, Modifier.testTag("pe-$key-$name"))
                }
            }
        }
    }
    if (isFolder) FluentCheckBox(recursive, { recursive = it }, label = stringResource(R.string.pe_recursive), modifier = Modifier.testTag("pe-recursive"))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.pe_owner_group), color = c.textSecondary)
        FluentTextBox(owner, { owner = it }, Modifier.weight(1f).testTag("pe-owner"))
        FluentTextBox(group, { group = it }, Modifier.weight(1f).testTag("pe-group"))
    }
    Text(stringResource(R.string.pe_note), style = FluentTheme.typography.caption, color = c.textSecondary)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        androidx.compose.foundation.layout.Box(Modifier.testTag("pe-apply")) { ExplorerDialogButton(stringResource(R.string.pe_apply), { run(false) }, enabled = !busy) }
        androidx.compose.foundation.layout.Box(Modifier.testTag("pe-apply-root")) { ExplorerDialogButton(stringResource(R.string.pe_apply_root), { run(true) }, enabled = !busy) }
    }
    if (undo != null) androidx.compose.foundation.layout.Box(Modifier.testTag("pe-undo")) { ExplorerDialogButton(stringResource(R.string.pe_undo), { undoLast() }, enabled = !busy) }
    message?.let { Text(it, color = c.textPrimary, modifier = Modifier.testTag("pe-message")) }
}

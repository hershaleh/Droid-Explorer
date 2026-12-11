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
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** System files: the special locations, what the phone lets this app do in each, and how to open them. */
@Composable
fun SystemFilesDialog(hasRoot: Boolean, onOpen: (String) -> Unit, onOpenWithRoot: (String) -> Unit, onClose: () -> Unit) {
    val c = FluentTheme.colors
    var info by remember { mutableStateOf<List<SystemAccess>?>(null) }
    LaunchedEffect(Unit) { info = withContext(Dispatchers.IO) { SystemLocations.places.map { SystemLocations.access(it.first) } } }
    ExplorerDialog(
        title = stringResource(R.string.sf_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true) },
    ) {
        Text(stringResource(R.string.sf_note), color = c.textSecondary, style = FluentTheme.typography.caption, modifier = Modifier.testTag("sf-note"))
        Text(stringResource(if (hasRoot) R.string.sf_root_on else R.string.sf_root_off), color = c.textSecondary, style = FluentTheme.typography.caption)
        val list = info
        if (list == null) Text(stringResource(R.string.cmp_working), color = c.textSecondary)
        else Column(Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState())) {
            list.forEach { a ->
                val key = SystemLocations.places.first { it.first == a.path }.second
                Column(Modifier.fillMaxWidth().padding(vertical = 5.dp).testTag("sf-place")) {
                    Text(a.path, style = FluentTheme.typography.bodyStrong, color = c.textPrimary)
                    Text(stringResource(when (key) {
                        "system" -> R.string.sf_d_system; "vendor" -> R.string.sf_d_vendor; "product" -> R.string.sf_d_product; "apex" -> R.string.sf_d_apex; "etc" -> R.string.sf_d_etc
                        "data" -> R.string.sf_d_data; "storage" -> R.string.sf_d_storage; "proc" -> R.string.sf_d_proc; "sys" -> R.string.sf_d_sys; "dev" -> R.string.sf_d_dev; else -> R.string.sf_d_mnt
                    }), color = c.textSecondary, style = FluentTheme.typography.caption)
                    Text(
                        when {
                            !a.exists -> stringResource(R.string.sf_missing)
                            a.canList -> stringResource(R.string.sf_readable, a.rights.ifEmpty { "—" })
                            else -> stringResource(R.string.sf_blocked, a.rights.ifEmpty { "—" })
                        },
                        color = c.textPrimary, style = FluentTheme.typography.caption, modifier = Modifier.testTag("sf-access"),
                    )
                    if (a.exists) Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ExplorerDialogButton(stringResource(R.string.sf_open), { onOpen(a.path) })
                        if (hasRoot) ExplorerDialogButton(stringResource(R.string.sf_open_root), { onOpenWithRoot(a.path) })
                    }
                }
            }
        }
    }
}

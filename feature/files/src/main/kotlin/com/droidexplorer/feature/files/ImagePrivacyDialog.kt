package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import java.io.File

/** "Remove private info": shows what a picture reveals and saves a cleaned copy next to it. */
@Composable
fun ImagePrivacyDialog(path: String, onDone: (File) -> Unit, onClose: () -> Unit) {
    val c = FluentTheme.colors
    val file = File(path)
    val found = remember(path) { ImagePrivacy.inspect(file) }
    var failed by remember(path) { mutableStateOf(false) }
    var saved by remember(path) { mutableStateOf<File?>(null) }
    fun run(mode: ImagePrivacy.Mode) {
        val out = ImagePrivacy.strip(file, mode)
        if (out == null) failed = true else { saved = out; failed = false; onDone(out) }
    }
    ExplorerDialog(
        title = stringResource(R.string.ip_title),
        onDismissRequest = onClose,
        buttons = {
            if (saved == null && found != null) {
                Box(Modifier.testTag("ip-location")) { ExplorerDialogButton(stringResource(R.string.ip_remove_location), { run(ImagePrivacy.Mode.LOCATION) }, isDefault = true, enabled = found.hasLocation) }
                Box(Modifier.testTag("ip-all")) { ExplorerDialogButton(stringResource(R.string.ip_remove_all), { run(ImagePrivacy.Mode.ALL) }, enabled = found.hasLocation || found.deviceTags > 0) }
            }
            ExplorerDialogButton(stringResource(R.string.viewer_close), onClose)
        },
    ) {
        Text(file.name, color = c.textPrimary)
        when {
            saved != null -> Text(stringResource(R.string.ip_saved, saved!!.name), color = c.textPrimary, modifier = Modifier.testTag("ip-saved"))
            found == null -> Text(stringResource(R.string.ip_unreadable), color = c.textPrimary, modifier = Modifier.testTag("ip-unreadable"))
            else -> {
                Text(stringResource(if (found.hasLocation) R.string.ip_has_location else R.string.ip_no_location), color = if (found.hasLocation) c.critical else c.textSecondary, modifier = Modifier.testTag("ip-status"))
                Text(stringResource(R.string.ip_device_tags, found.deviceTags), color = c.textSecondary)
                Text(stringResource(R.string.ip_note), color = c.textSecondary)
            }
        }
        if (failed) Text(stringResource(R.string.ip_failed), color = c.critical, modifier = Modifier.testTag("ip-failed"))
    }
}

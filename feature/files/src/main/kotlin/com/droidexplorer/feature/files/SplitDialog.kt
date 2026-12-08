package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val SIZES = listOf(1L to "1 MB", 5L to "5 MB", 10L to "10 MB", 25L to "25 MB", 100L to "100 MB", 650L to "650 MB", 1024L to "1 GB")

/** "Split file": pick a part size, see how many parts that makes, then cut. [onDone] refreshes the folder. */
@Composable
fun SplitDialog(path: String, onDone: () -> Unit, onClose: () -> Unit) {
    val file = File(path)
    var mb by remember { mutableStateOf(SIZES.first { it.first >= 10 }.first) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val c = FluentTheme.colors
    val parts = FileSplit.partCount(file.length(), mb * 1024 * 1024)
    val errTooSmall = stringResource(R.string.sp_err_small)
    val errMany = stringResource(R.string.sp_err_many)
    val errExists = stringResource(R.string.sp_err_exists)
    val errIo = stringResource(R.string.sp_err_io)
    ExplorerDialog(
        title = stringResource(R.string.sp_title),
        onDismissRequest = { if (!busy) onClose() },
        buttons = {
            ExplorerDialogButton(stringResource(R.string.sp_go, parts), {
                busy = true; error = null
                scope.launch {
                    val r = withContext(Dispatchers.IO) { FileSplit.split(file, mb * 1024 * 1024) { isActive } }
                    busy = false
                    if (r.error == null) { onDone(); onClose() } else {
                        error = when (r.error) { "TOO_SMALL" -> errTooSmall; "TOO_MANY" -> errMany; "EXISTS" -> errExists; else -> errIo }
                    }
                }
            }, isDefault = true, enabled = !busy && parts >= 2)
            ExplorerDialogButton(stringResource(R.string.sp_cancel), onClose, enabled = !busy)
        },
    ) {
        Text(file.name + "  ·  " + formatBytes(file.length()), style = FluentTheme.typography.bodyStrong, color = c.textPrimary)
        Text(stringResource(R.string.sp_pick), color = c.textSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SIZES.take(4).forEach { (v, label) -> ExplorerDialogButton((if (v == mb) "● " else "") + label, { mb = v }, enabled = !busy) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            SIZES.drop(4).forEach { (v, label) -> ExplorerDialogButton((if (v == mb) "● " else "") + label, { mb = v }, enabled = !busy) }
        }
        Text(stringResource(R.string.sp_parts, parts), color = c.textPrimary, modifier = Modifier.testTag("sp-parts"))
        if (busy) Text(stringResource(R.string.cmp_working), color = c.textSecondary)
        error?.let { Text(it, color = c.critical, modifier = Modifier.testTag("sp-error")) }
    }
}

/** "Join parts": puts name.ext.001, .002, … back together as name.ext. */
@Composable
fun JoinDialog(path: String, onDone: () -> Unit, onClose: () -> Unit) {
    var error by remember { mutableStateOf<String?>(null) }
    var finished by remember { mutableStateOf(false) }
    val c = FluentTheme.colors
    val errMissing = stringResource(R.string.sp_err_missing)
    val errIo = stringResource(R.string.sp_err_io)
    androidx.compose.runtime.LaunchedEffect(path) {
        val r = withContext(Dispatchers.IO) { FileSplit.join(File(path)) { isActive } }
        if (r.error == null) { onDone(); onClose() } else {
            error = if (r.error == "NO_PARTS") errMissing else errIo
            finished = true
        }
    }
    ExplorerDialog(
        title = stringResource(R.string.sp_join_title),
        onDismissRequest = { if (finished) onClose() },
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true, enabled = finished) },
    ) {
        if (error == null) Text(stringResource(R.string.cmp_working), color = c.textSecondary)
        else Text(error!!, color = c.critical, modifier = Modifier.testTag("sp-error"))
    }
}

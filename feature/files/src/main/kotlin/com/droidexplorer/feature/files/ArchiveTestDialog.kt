package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.storage.archive.ArchiveCheck
import com.droidexplorer.storage.archive.ArchiveCheckResult
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** "Test archive": reads every file in the archive and verifies it, writing nothing. */
@Composable
fun ArchiveTestDialog(path: String, errorText: (Throwable) -> String, onClose: () -> Unit) {
    val c = FluentTheme.colors
    var done by remember(path) { mutableStateOf<ArchiveCheckResult?>(null) }
    var failure by remember(path) { mutableStateOf<String?>(null) }
    var count by remember(path) { mutableIntStateOf(0) }
    var active by remember(path) { mutableStateOf(true) }
    LaunchedEffect(path) {
        withContext(Dispatchers.IO) {
            try { done = ArchiveCheck.test(File(path), isActive = { active }, progress = { count = it }) } catch (e: Exception) { failure = errorText(e) }
        }
    }
    ExplorerDialog(
        title = stringResource(R.string.ach_title),
        onDismissRequest = { active = false; onClose() },
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), { active = false; onClose() }, isDefault = true) },
    ) {
        Text(File(path).name, color = c.textPrimary)
        val r = done
        when {
            failure != null -> Text(failure!!, color = c.textPrimary, modifier = Modifier.testTag("ach-failure"))
            r == null -> Text(stringResource(R.string.ach_working, count), color = c.textSecondary, modifier = Modifier.testTag("ach-working"))
            r.ok -> Text(stringResource(R.string.ach_ok, r.entries), color = c.textPrimary, modifier = Modifier.testTag("ach-ok"))
            else -> {
                Text(stringResource(R.string.ach_bad, r.bad.size), color = c.textPrimary, modifier = Modifier.testTag("ach-bad"))
                androidx.compose.foundation.layout.Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) { r.bad.take(200).forEach { Text(it, color = c.textSecondary) } }
            }
        }
    }
}

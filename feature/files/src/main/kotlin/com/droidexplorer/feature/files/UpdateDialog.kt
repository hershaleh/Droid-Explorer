package com.droidexplorer.feature.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.droidexplorer.ui.design.controls.FluentContentDialog
import com.droidexplorer.ui.design.controls.FluentProgressBar
import kotlinx.coroutines.launch

private sealed interface UpdateUi {
    data object Idle : UpdateUi
    data object Checking : UpdateUi
    data object UpToDate : UpdateUi
    data class Available(val info: UpdateInfo) : UpdateUi
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateUi
    /** A result message; [retry] is set when trying the download again makes sense. */
    data class Message(val textRes: Int, val retry: UpdateInfo? = null) : UpdateUi
}

/**
 * "About and updates" in the Windows 11 Settings style (a special dialog, not a File Explorer one).
 * [initial] carries the result of the automatic check when the dialog opens because of it.
 */
@Composable
fun UpdateDialog(updater: AppUpdater, initial: UpdateCheck?, history: UpdateHistory? = null, onClose: () -> Unit) {
    val c = FluentTheme.colors
    val scope = rememberCoroutineScope()
    var ui by remember {
        mutableStateOf<UpdateUi>(
            when (initial) {
                is UpdateCheck.Available -> UpdateUi.Available(initial.info)
                UpdateCheck.UpToDate -> UpdateUi.UpToDate
                UpdateCheck.Failed -> UpdateUi.Message(R.string.update_failed)
                null -> UpdateUi.Idle
            },
        )
    }
    fun check() {
        ui = UpdateUi.Checking
        scope.launch {
            ui = when (val r = updater.check()) {
                is UpdateCheck.Available -> { history?.add("available", r.info.versionName); UpdateUi.Available(r.info) }
                UpdateCheck.UpToDate -> { history?.add("up-to-date", updater.currentVersionName); UpdateUi.UpToDate }
                UpdateCheck.Failed -> { history?.add("check-failed"); UpdateUi.Message(R.string.update_failed) }
            }
        }
    }
    fun install(info: UpdateInfo) {
        ui = UpdateUi.Downloading(info, 0f)
        scope.launch {
            var last = -1
            val result = updater.downloadAndInstall(info) { p ->
                val pct = (p * 100).toInt()
                if (pct != last) { last = pct; ui = UpdateUi.Downloading(info, p) }
            }
            history?.add(if (result == InstallResult.Started) "install-started" else "install-failed", info.versionName)
            ui = when (result) {
                InstallResult.Started -> UpdateUi.Message(R.string.update_started)
                InstallResult.NeedsPermission -> UpdateUi.Message(R.string.update_permission, info)
                InstallResult.Corrupt -> UpdateUi.Message(R.string.update_corrupt, info)
                InstallResult.DownloadFailed -> UpdateUi.Message(R.string.update_dl_failed, info)
                InstallResult.WrongApp -> UpdateUi.Message(R.string.update_wrong_app)
                InstallResult.WrongSigner -> UpdateUi.Message(R.string.update_wrong_signer)
                InstallResult.NotNewer -> UpdateUi.Message(R.string.update_not_newer)
            }
        }
    }

    val state = ui
    val retry = (state as? UpdateUi.Message)?.retry
    val primaryText: String
    val onPrimary: () -> Unit
    var secondaryText: String? = stringResource(R.string.update_close)
    when {
        state is UpdateUi.Available -> { primaryText = stringResource(R.string.update_install); onPrimary = { install(state.info) }; secondaryText = stringResource(R.string.update_later) }
        retry != null -> { primaryText = stringResource(R.string.update_install); onPrimary = { install(retry) } }
        state is UpdateUi.Checking || state is UpdateUi.Downloading -> { primaryText = stringResource(R.string.update_close); onPrimary = onClose; secondaryText = null }
        state is UpdateUi.Message && state.textRes == R.string.update_started -> { primaryText = stringResource(R.string.update_close); onPrimary = onClose; secondaryText = null }
        else -> { primaryText = stringResource(R.string.update_check); onPrimary = { check() } }
    }
    FluentContentDialog(
        title = stringResource(R.string.update_title),
        onDismissRequest = onClose,
        primaryText = primaryText,
        onPrimary = onPrimary,
        secondaryText = secondaryText,
        onSecondary = onClose,
        modifier = Modifier.testTag("update-dialog"),
    ) {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(R.string.update_version, updater.currentVersionName), style = FluentTheme.typography.body, color = c.textSecondary)
            when (state) {
                UpdateUi.Idle -> Unit
                UpdateUi.Checking -> { Text(stringResource(R.string.update_checking), style = FluentTheme.typography.body, color = c.textPrimary); FluentProgressBar(null, Modifier.fillMaxWidth()) }
                UpdateUi.UpToDate -> Text(stringResource(R.string.update_uptodate), style = FluentTheme.typography.body, color = c.textPrimary)
                is UpdateUi.Available -> {
                    Text(stringResource(R.string.update_available, state.info.versionName), style = FluentTheme.typography.bodyStrong, color = c.textPrimary)
                    if (state.info.notes.isNotBlank()) Text(state.info.notes, style = FluentTheme.typography.body, color = c.textSecondary)
                }
                is UpdateUi.Downloading -> {
                    Text(stringResource(R.string.update_downloading, (state.progress * 100).toInt()), style = FluentTheme.typography.body, color = c.textPrimary)
                    FluentProgressBar(state.progress, Modifier.fillMaxWidth())
                }
                is UpdateUi.Message -> Text(stringResource(state.textRes), style = FluentTheme.typography.body, color = c.textPrimary)
            }
        }
    }
}

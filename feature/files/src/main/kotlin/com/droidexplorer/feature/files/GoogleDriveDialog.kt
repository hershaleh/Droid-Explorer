package com.droidexplorer.feature.files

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
import androidx.compose.ui.text.input.PasswordVisualTransformation
import com.droidexplorer.storage.network.GoogleOAuth
import com.droidexplorer.storage.network.GoogleTokens
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.ExplorerDialogHeading
import com.droidexplorer.ui.design.controls.FluentTextBox
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Connect Google Drive with the user's own OAuth client (type "Desktop app"). [signIn] opens the browser through
 * [openUrl] and returns the tokens; it is replaceable so tests need no browser.
 */
@Composable
fun GoogleDriveDialog(
    openUrl: (String) -> Unit,
    onConnected: (label: String, clientId: String, clientSecret: String, refreshToken: String) -> Unit,
    onClose: () -> Unit,
    signIn: (clientId: String, clientSecret: String, open: (String) -> Unit) -> GoogleTokens =
        { id, secret, open -> GoogleOAuth(id.trim(), secret.trim()).signIn(open = open) },
    title: Int = R.string.gd_title,
    steps: Int = R.string.gd_steps,
    defaultLabel: String = "Google Drive",
    withSecret: Boolean = true,
) {
    val c = FluentTheme.colors
    val scope = rememberCoroutineScope()
    var label by remember { mutableStateOf("") }
    var clientId by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var waiting by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val noRefresh = stringResource(R.string.gd_no_refresh)
    ExplorerDialog(
        title = stringResource(title),
        onDismissRequest = onClose,
        buttons = {
            ExplorerDialogButton(stringResource(R.string.gd_connect), {
                waiting = true; error = null
                scope.launch {
                    val r = withContext(Dispatchers.IO) { runCatching { signIn(clientId, secret, openUrl) } }
                    waiting = false
                    r.onSuccess { t ->
                        val refresh = t.refreshToken
                        if (refresh.isNullOrEmpty()) error = noRefresh
                        else onConnected(label.trim().ifEmpty { defaultLabel }, clientId.trim(), secret.trim(), refresh)
                    }.onFailure { error = it.message ?: "?" }
                }
            }, isDefault = true, enabled = clientId.isNotBlank() && !waiting)
            ExplorerDialogButton(stringResource(R.string.dlg_cancel), onClose)
        },
    ) {
        ExplorerDialogHeading(stringResource(R.string.gd_heading))
        Text(stringResource(steps), color = c.textSecondary)
        Text(stringResource(R.string.net_name), color = c.textPrimary)
        FluentTextBox(label, { label = it }, Modifier.fillMaxWidth().testTag("gd-name"))
        Text(stringResource(R.string.gd_client_id), color = c.textPrimary)
        FluentTextBox(clientId, { clientId = it }, Modifier.fillMaxWidth().testTag("gd-client-id"))
        if (withSecret) {
            Text(stringResource(R.string.gd_client_secret), color = c.textPrimary)
            FluentTextBox(secret, { secret = it }, Modifier.fillMaxWidth().testTag("gd-client-secret"), visualTransformation = PasswordVisualTransformation())
        }
        if (waiting) Text(stringResource(R.string.gd_waiting), color = c.textPrimary, modifier = Modifier.testTag("gd-waiting"))
        error?.let { Text(it, color = c.textPrimary, modifier = Modifier.testTag("gd-error")) }
    }
}

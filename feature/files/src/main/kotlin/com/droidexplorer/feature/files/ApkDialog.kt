package com.droidexplorer.feature.files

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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** "Package info": what an APK is, its version against the installed one, signer, CPU types and permissions; then Install through Android's own installer. */
@Composable
fun ApkDialog(path: String, onInstall: (String) -> Unit, onInstallBundle: ((String) -> Unit)? = null, onClose: () -> Unit) {
    val context = LocalContext.current
    val file = File(path)
    var loaded by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf<ApkDetails?>(null) }
    var bundle by remember { mutableStateOf<List<String>>(emptyList()) }
    val c = FluentTheme.colors
    LaunchedEffect(path) {
        withContext(Dispatchers.IO) {
            if (ApkInfo.isApk(file)) details = ApkInfo.read(context.packageManager, file) else bundle = ApkInfo.bundleApks(file)
        }
        loaded = true
    }
    val d = details
    val chosen = remember(bundle) { BundleInstall.select(bundle, BundleInstall.profile(context)) }
    val anyCpu = stringResource(R.string.apk_any_cpu)
    ExplorerDialog(
        title = stringResource(R.string.apk_title),
        onDismissRequest = onClose,
        buttons = {
            if (d != null) ExplorerDialogButton(stringResource(if (d.state == InstallState.NOT_INSTALLED) R.string.apk_install else R.string.apk_update), { onInstall(path); onClose() }, isDefault = true, enabled = d.sameSigner != false && d.state != InstallState.DOWNGRADE)
            if (d == null && chosen.isNotEmpty() && onInstallBundle != null) androidx.compose.foundation.layout.Box(Modifier.testTag("apk-install-bundle")) { ExplorerDialogButton(stringResource(R.string.apk_install_parts, chosen.size), { onInstallBundle(path); onClose() }, isDefault = true) }
            ExplorerDialogButton(stringResource(R.string.viewer_close), onClose)
        },
    ) {
        Text(file.name, style = FluentTheme.typography.bodyStrong, color = c.textPrimary)
        when {
            !loaded -> Text(stringResource(R.string.cmp_working), color = c.textSecondary)
            d != null -> Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                @Composable fun line(label: Int, value: String) { if (value.isNotBlank()) Row(Modifier.fillMaxWidth().padding(vertical = 2.dp)) { Text(stringResource(label), color = c.textSecondary, modifier = Modifier.weight(1f)); Text(value, color = c.textPrimary, modifier = Modifier.weight(1.6f)) } }
                line(R.string.apk_name, d.label); line(R.string.apk_package, d.packageName)
                line(R.string.apk_version, "${d.versionName} (${d.versionCode})")
                line(R.string.apk_sdk, "min ${d.minSdk} · target ${d.targetSdk}")
                line(R.string.apk_cpu, d.abis.joinToString(", ").ifEmpty { anyCpu })
                line(R.string.apk_signer, d.certSha256.orEmpty())
                Text(
                    when (d.state) {
                        InstallState.NOT_INSTALLED -> stringResource(R.string.apk_state_new)
                        InstallState.UPDATE -> stringResource(R.string.apk_state_update, d.installedVersion.orEmpty())
                        InstallState.SAME -> stringResource(R.string.apk_state_same)
                        InstallState.DOWNGRADE -> stringResource(R.string.apk_state_downgrade, d.installedVersion.orEmpty())
                    },
                    style = FluentTheme.typography.bodyStrong, color = if (d.state == InstallState.DOWNGRADE) c.critical else c.textPrimary,
                    modifier = Modifier.padding(top = 6.dp).testTag("apk-state"),
                )
                if (d.sameSigner == false) Text(stringResource(R.string.apk_diff_signer), color = c.critical, modifier = Modifier.testTag("apk-signer-warning"))
                Text(stringResource(R.string.apk_safety), color = c.textSecondary, modifier = Modifier.padding(top = 6.dp))
                Text(stringResource(R.string.apk_permissions, d.permissions.size), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.padding(top = 6.dp))
                d.permissions.forEach { Text(it.removePrefix("android.permission."), color = c.textSecondary, style = FluentTheme.typography.caption) }
            }
            bundle.isNotEmpty() -> {
                Text(stringResource(R.string.apk_bundle, bundle.size), color = c.textPrimary, modifier = Modifier.testTag("apk-bundle"))
                Text(stringResource(R.string.apk_bundle_chosen, chosen.size), color = c.textPrimary, modifier = Modifier.testTag("apk-bundle-chosen"))
                Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState())) { bundle.forEach { Text((if (it in chosen) "✓ " else "– ") + it, color = c.textSecondary, style = FluentTheme.typography.caption) } }
            }
            else -> Text(stringResource(R.string.apk_unreadable), color = c.critical, modifier = Modifier.testTag("apk-unreadable"))
        }
    }
}

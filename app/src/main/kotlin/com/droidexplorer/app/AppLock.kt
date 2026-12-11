package com.droidexplorer.app

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.droidexplorer.feature.files.ExplorerSettings
import com.droidexplorer.feature.files.LocalLockGate
import com.droidexplorer.feature.files.LockGate
import com.droidexplorer.feature.files.LockPolicy
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ButtonStyle
import com.droidexplorer.ui.design.controls.FluentButton

/**
 * Gives [content] a lock gate (the phone's own screen lock) and, when the person turned it on, hides [content]
 * behind a lock screen at start and after the app was in the background for more than a minute.
 */
@Composable
fun AppLock(appPrefsSettings: ExplorerSettings, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val keyguard = remember { context.getSystemService(Context.KEYGUARD_SERVICE) as KeyguardManager }
    val pending = remember { arrayOfNulls<(Boolean) -> Unit>(1) }
    var asking by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        asking = false
        val cb = pending[0]; pending[0] = null
        cb?.invoke(r.resultCode == Activity.RESULT_OK)
    }
    val gate = remember {
        object : LockGate {
            override val available get() = keyguard.isDeviceSecure
            override fun confirm(title: String, onResult: (Boolean) -> Unit) {
                val intent = keyguard.createConfirmDeviceCredentialIntent(title, null)
                if (intent == null) { onResult(true); return }
                pending[0] = onResult; asking = true
                launcher.launch(intent)
            }
        }
    }
    var unlocked by remember { mutableStateOf(false) }
    var stoppedAt by remember { mutableStateOf(0L) }
    var locked by remember { mutableStateOf(LockPolicy.shouldLock(appPrefsSettings.bool(LockPolicy.APP_KEY, false), gate.available, false, 0)) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !asking) stoppedAt = System.currentTimeMillis()
            if (event == Lifecycle.Event.ON_START && stoppedAt != 0L && !asking) {
                val away = System.currentTimeMillis() - stoppedAt
                if (LockPolicy.shouldLock(appPrefsSettings.bool(LockPolicy.APP_KEY, false), gate.available, unlocked, away)) locked = true
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val title = stringResource(R.string.locked_title)
    fun unlock() { if (!asking) gate.confirm(title) { ok -> if (ok) { locked = false; unlocked = true } } }
    LaunchedEffect(locked) { if (locked) unlock() }
    CompositionLocalProvider(LocalLockGate provides gate) {
        if (!locked) { content(); return@CompositionLocalProvider }
        val c = FluentTheme.colors
        Column(
            Modifier.fillMaxSize().background(c.layer).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.locked_title), style = FluentTheme.typography.subtitle, color = c.textPrimary)
            Text(stringResource(R.string.locked_body), color = c.textSecondary)
            FluentButton(onClick = { unlock() }, style = ButtonStyle.Accent) { Text(stringResource(R.string.locked_button)) }
        }
    }
}

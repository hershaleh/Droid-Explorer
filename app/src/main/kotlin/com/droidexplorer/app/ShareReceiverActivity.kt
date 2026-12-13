package com.droidexplorer.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.feature.files.Incoming
import com.droidexplorer.feature.files.PrefsSettings
import com.droidexplorer.feature.files.ShareReceive
import com.droidexplorer.ui.design.DroidExplorerTheme
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ButtonStyle
import com.droidexplorer.ui.design.controls.FluentButton
import com.droidexplorer.ui.design.controls.FluentTextBox
import java.io.File

/** "Share to Droid Explorer": saves what another app shares into a chosen folder. */
class ShareReceiverActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) { super.attachBaseContext(AppPrefs.wrap(newBase)) }

    @Suppress("DEPRECATION")
    private fun incoming(): List<Incoming> {
        val i = intent ?: return emptyList()
        val uris: List<Uri> = when (i.action) {
            Intent.ACTION_SEND -> listOfNotNull(if (Build.VERSION.SDK_INT >= 33) i.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableExtra(Intent.EXTRA_STREAM) as? Uri)
            Intent.ACTION_SEND_MULTIPLE -> (if (Build.VERSION.SDK_INT >= 33) i.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java) else i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM)).orEmpty()
            else -> emptyList()
        }
        val items = uris.map { u -> Incoming(nameOf(u)) { contentResolver.openInputStream(u) } }
        val text = i.getStringExtra(Intent.EXTRA_TEXT)
        return if (items.isEmpty() && !text.isNullOrEmpty()) listOf(ShareReceive.textItem(text)) else items
    }

    private fun nameOf(u: Uri): String {
        val n = runCatching { contentResolver.query(u, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c -> if (c.moveToFirst()) c.getString(0) else null } }.getOrNull()
        return n ?: u.lastPathSegment ?: "shared"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val items = incoming()
        val settings = PrefsSettings(this)
        val default = settings.text(ShareReceive.KEY_DEST) ?: File(Environment.getExternalStorageDirectory(), "Download").path
        setContent {
            DroidExplorerTheme(darkTheme = androidx.compose.foundation.isSystemInDarkTheme()) {
                var dest by remember { mutableStateOf(default) }
                var message by remember { mutableStateOf<String?>(null) }
                var done by remember { mutableStateOf(false) }
                val refusals = mapOf("no-target" to stringResource(R.string.share_r_target), "system" to stringResource(R.string.share_r_system))
                val doneText = stringResource(R.string.share_done)
                val failedText = stringResource(R.string.share_failed)
                val c = FluentTheme.colors
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.share_title), color = c.textPrimary, style = FluentTheme.typography.subtitle)
                    Text(stringResource(R.string.share_count, items.size), color = c.textSecondary)
                    FluentTextBox(dest, { dest = it; message = null }, Modifier.fillMaxWidth())
                    message?.let { Text(it, color = c.textPrimary) }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!done) FluentButton(onClick = {
                            val why = ShareReceive.refusal(File(dest))
                            if (why != null) { message = refusals[why]; return@FluentButton }
                            val r = ShareReceive.save(items, File(dest))
                            settings.putText(ShareReceive.KEY_DEST, dest)
                            message = doneText.format(r.saved.size) + if (r.failed.isNotEmpty()) " · " + failedText.format(r.failed.size) else ""
                            done = r.failed.isEmpty()
                        }, style = ButtonStyle.Accent) { Text(stringResource(R.string.share_save)) }
                        FluentButton(onClick = { finish() }) { Text(stringResource(R.string.share_close)) }
                    }
                }
            }
        }
    }
}

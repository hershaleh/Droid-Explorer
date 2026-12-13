package com.droidexplorer.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.droidexplorer.storage.api.RecycleBin
import com.droidexplorer.storage.api.StorageProvider
import com.droidexplorer.ui.design.FluentTheme

/**
 * One Explorer, or two independent ones (View > Split view). Each pane has its own tabs, folder, selection and search;
 * they share the clipboard, so Copy in one pane and Paste in the other moves files between them. Wide screens put the
 * panes side by side, narrow ones stack them. The choice is remembered.
 */
@Composable
fun SplitExplorerScreen(
    provider: StorageProvider,
    rootPath: String,
    volumes: List<VolumeInfo> = listOf(VolumeInfo("", rootPath)),
    onOpenFile: (String) -> Unit = {},
    onShare: (List<String>) -> Unit = {},
    onOpenWith: (String) -> Unit = {},
    onOpenTerminal: ((String) -> Unit)? = null,
    updater: AppUpdater? = null,
    bin: RecycleBin? = null,
    connections: ConnectionStore? = null,
    accent: String? = null,
    onAccent: ((String?) -> Unit)? = null,
) {
    val context = LocalContext.current
    val settings = remember { PrefsSettings(context) }
    var split by remember { mutableStateOf(settings.bool("split", false)) }
    val clipboard = remember { ClipboardState() }
    val toggle = { split = !split; settings.putBool("split", split) }
    val c = FluentTheme.colors

    @Composable
    fun Pane(id: String, modifier: Modifier, withUpdater: Boolean) {
        key(id) {
            Column(modifier.testTag("pane-$id")) {
                LiveExplorerScreen(
                    provider, rootPath, volumes, onOpenFile, onShare, onOpenWith, onOpenTerminal,
                    updater = if (withUpdater) updater else null,
                    bin = bin, clipboard = clipboard, onToggleSplit = toggle, splitOn = split, connections = connections, accent = accent, onAccent = onAccent,
                )
            }
        }
    }

    if (!split) {
        Pane("a", Modifier.fillMaxSize(), true)
    } else {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            if (maxWidth >= 700.dp) {
                Row(Modifier.fillMaxSize()) {
                    Pane("a", Modifier.weight(1f).fillMaxHeight(), true)
                    Column(Modifier.width(2.dp).fillMaxHeight().background(c.divider)) {}
                    Pane("b", Modifier.weight(1f).fillMaxHeight(), false)
                }
            } else {
                Column(Modifier.fillMaxSize()) {
                    Pane("a", Modifier.weight(1f).fillMaxWidth(), true)
                    Row(Modifier.height(2.dp).fillMaxWidth().background(c.divider)) {}
                    Pane("b", Modifier.weight(1f).fillMaxWidth(), false)
                }
            }
        }
    }
}

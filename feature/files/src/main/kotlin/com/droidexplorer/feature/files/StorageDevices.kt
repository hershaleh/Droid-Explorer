package com.droidexplorer.feature.files

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import java.io.File

/** Facts about a mounted volume, read from the mount table. */
object MountInfo {
    /** The file system of the mount that holds [path] (the longest matching mount point), e.g. "vfat", "exfat", "f2fs"; null if unknown. */
    fun fileSystem(path: String, mounts: String): String? {
        var best: Pair<String, String>? = null
        for (line in mounts.lines()) {
            val p = line.trim().split(Regex("\\s+"))
            if (p.size < 3) continue
            val point = p[1].replace("\\040", " ")
            val hit = path == point || path.startsWith(point.trimEnd('/') + "/") || point == "/"
            if (hit && (best == null || point.length > best.first.length)) best = point to p[2]
        }
        return best?.second
    }

    fun fileSystem(path: String): String? = runCatching { fileSystem(File(path).canonicalPath, File("/proc/mounts").readText()) }.getOrNull()

    /** Whether Android (and so this app) can write to a file system of this kind. Information only. */
    fun friendly(fs: String?): String? = when (fs?.lowercase()) {
        "vfat", "msdos" -> "FAT32"; "exfat" -> "exFAT"; "ntfs", "ntfs3", "fuseblk" -> "NTFS"; "f2fs" -> "F2FS"; "ext4" -> "ext4"; "sdcardfs", "fuse", "esdfs" -> "Android"
        null -> null; else -> fs
    }
}

/** "Storage devices": internal storage, SD cards and USB drives with space and file system; opening them, and the Android screens for ejecting and formatting. */
@Composable
fun StorageDevicesDialog(volumes: List<VolumeInfo>, onOpen: (String) -> Unit, onClose: () -> Unit) {
    val context = LocalContext.current
    val c = FluentTheme.colors
    ExplorerDialog(
        title = stringResource(R.string.sd_title),
        onDismissRequest = onClose,
        buttons = { ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true) },
    ) {
        if (volumes.isEmpty()) Text(stringResource(R.string.sd_none), color = c.textSecondary)
        volumes.forEach { v ->
            val f = File(v.path)
            val total = runCatching { f.totalSpace }.getOrDefault(0L)
            val free = runCatching { f.usableSpace }.getOrDefault(0L)
            val fs = MountInfo.friendly(MountInfo.fileSystem(v.path))
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("sd-row")) {
                Text(v.label + if (v.removable) "  ·  " + stringResource(R.string.sd_removable) else "", style = FluentTheme.typography.bodyStrong, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(v.path + (fs?.let { "  ·  $it" } ?: ""), style = FluentTheme.typography.caption, color = c.textSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (total > 0) Text(stringResource(R.string.sd_space, formatBytes(free), formatBytes(total)), color = c.textPrimary, modifier = Modifier.testTag("sd-space"))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.testTag("sd-open")) { ExplorerDialogButton(stringResource(R.string.sd_open), { onOpen(v.path); onClose() }) }
                    if (v.removable) ExplorerDialogButton(stringResource(R.string.sd_eject), { startSafely(context, Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) })
                    if (v.removable) ExplorerDialogButton(stringResource(R.string.sd_format), { startSafely(context, Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) })
                }
            }
        }
        Text(stringResource(R.string.sd_note), color = c.textSecondary, style = FluentTheme.typography.caption)
    }
}

package com.droidexplorer.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.droidexplorer.storage.api.StorageItem
import com.droidexplorer.storage.api.StorageProvider
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerTabs
import com.droidexplorer.ui.design.controls.FluentCheckBox
import com.droidexplorer.ui.design.controls.FluentTextBox
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PropertiesInfo(
    val name: String,
    val path: String,
    val location: String,
    val single: Boolean,
    val isFolder: Boolean,
    val kind: ItemKind,
    val count: Int,
    val files: Int,
    val folders: Int,
    val bytes: Long,
    /** Space used on disk (from the file system's block count), or null if it cannot be read. */
    val sizeOnDisk: Long?,
    val modified: Long?,
    val readOnly: Boolean,
    val hidden: Boolean,
    val mode: Int?,
    val uid: Int?,
    val gid: Int?,
    val dimensions: String?,
)

private fun statOf(path: String): android.system.StructStat? = try { android.system.Os.stat(path) } catch (_: Throwable) { null }

/** Reads the facts for the Properties window. Blocking (walks folders); call off the main thread. */
fun computeProperties(provider: StorageProvider, paths: List<String>, fallbackFolder: String): PropertiesInfo {
    val targets = paths.ifEmpty { listOf(fallbackFolder) }
    var files = 0; var folders = 0; var bytes = 0L
    var disk = 0L; var diskKnown = true
    fun addDisk(p: String) {
        val st = statOf(p)
        if (st == null) diskKnown = false else disk += st.st_blocks * 512L
    }
    fun walk(path: String) {
        val kids = try { provider.list(path, true) } catch (_: Exception) { emptyList() }
        for (k in kids) {
            addDisk(k.path)
            if (k.isDirectory) { folders++; walk(k.path) } else { files++; bytes += k.sizeBytes }
        }
    }
    val infos = targets.map { p ->
        val f = File(p)
        StorageItem(p, f.name.ifEmpty { p }, f.isDirectory, f.length(), f.lastModified(), f.name.startsWith("."))
    }
    infos.forEach {
        addDisk(it.path)
        if (it.isDirectory) walk(it.path) else { files++; bytes += it.sizeBytes }
    }
    val first = infos.first()
    val f = File(first.path)
    val single = infos.size == 1
    val st = if (single) statOf(first.path) else null
    val dims = if (single && !first.isDirectory && ItemMapping.kindOf(first) == ItemKind.Image) try {
        val o = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
        android.graphics.BitmapFactory.decodeFile(first.path, o)
        if (o.outWidth > 0) "${o.outWidth} × ${o.outHeight}" else null
    } catch (_: Exception) { null } else null
    return PropertiesInfo(
        name = first.name,
        path = first.path,
        location = f.parentFile?.path ?: "/",
        single = single,
        isFolder = first.isDirectory,
        kind = ItemMapping.kindOf(first),
        count = infos.size,
        files = files,
        folders = folders,
        bytes = bytes,
        sizeOnDisk = if (diskKnown) disk else null,
        modified = if (single) first.modifiedMillis else null,
        readOnly = single && !f.canWrite(),
        hidden = single && first.isHidden,
        mode = st?.st_mode,
        uid = st?.st_uid,
        gid = st?.st_gid,
        dimensions = dims,
    )
}

/**
 * The Windows Properties window: General, Security (Unix owner and permissions, the Android equivalent) and
 * Details tabs, with an editable name and the OK, Cancel and Apply buttons. Apply renames and sets Read-only.
 * Sharing, Previous Versions and Customize tabs do not exist on Android (see docs/windows-explorer-dialogs.md).
 */
@Composable
fun PropertiesDialog(
    provider: StorageProvider,
    paths: List<String>,
    currentFolder: String,
    onApply: (path: String, newName: String?, readOnly: Boolean?) -> Unit,
    onClose: () -> Unit,
) {
    var info by remember { mutableStateOf<PropertiesInfo?>(null) }
    androidx.compose.runtime.LaunchedEffect(paths, currentFolder) {
        info = withContext(Dispatchers.IO) { computeProperties(provider, paths, currentFolder) }
    }
    var tab by remember { mutableStateOf(0) }
    val c = FluentTheme.colors
    val shown = info
    var name by remember(shown?.path) { mutableStateOf(shown?.name.orEmpty()) }
    var readOnly by remember(shown?.path) { mutableStateOf(shown?.readOnly ?: false) }
    var hidden by remember(shown?.path) { mutableStateOf(shown?.hidden ?: false) }
    val dirty = shown != null && shown.single && (name.trim() != shown.name || readOnly != shown.readOnly || hidden != shown.hidden)
    fun apply() {
        val s = shown ?: return
        if (!s.single) return
        // "Hidden" on Android is a leading dot in the name, so changing it is a rename.
        val typed = name.trim().ifEmpty { s.name }
        val finalName = if (hidden) "." + typed.trimStart('.') else typed.trimStart('.').ifEmpty { typed }
        onApply(s.path, finalName.takeIf { it != s.name }, readOnly.takeIf { it != s.readOnly })
    }
    ExplorerDialog(
        modifier = Modifier.fillMaxWidth(),
        title = stringResource(R.string.props_title, shown?.let { if (it.single) it.name else stringResource(R.string.props_multi, it.count) } ?: ""),
        onDismissRequest = onClose,
        buttons = {
            ExplorerDialogButton(stringResource(R.string.dlg_ok), { apply(); onClose() }, isDefault = true)
            ExplorerDialogButton(stringResource(R.string.dlg_cancel), onClose)
            ExplorerDialogButton(stringResource(R.string.props_apply), { apply() }, enabled = dirty)
        },
    ) {
        if (shown == null) {
            Text(stringResource(R.string.props_calc), style = FluentTheme.typography.body, color = c.textSecondary)
        } else {
            val canHash = shown.single && !shown.isFolder && !com.droidexplorer.storage.network.NetPath.isNet(shown.path) && java.io.File(shown.path).isFile
            val canMedia = canHash && MediaTags.supports(java.io.File(shown.path))
            val labels = if (shown.single) listOf(
                stringResource(R.string.props_general), stringResource(R.string.props_security), stringResource(R.string.props_details),
            ) + (if (canHash) listOf(stringResource(R.string.props_checksums)) else emptyList()) + (if (canMedia) listOf(stringResource(R.string.mi_tab)) else emptyList()) else listOf(stringResource(R.string.props_general))
            ExplorerTabs(labels, tab.coerceAtMost(labels.lastIndex), { tab = it }, Modifier.testTag("props-tabs"), minPanelHeight = 330.dp) {
                when {
                    tab == 0 || !shown.single -> General(shown, name, { name = it }, readOnly, { readOnly = it }, hidden, { hidden = it })
                    tab == 1 -> Security(shown)
                    tab == 3 && canHash -> Checksums(shown.path, shown.bytes)
                    tab == 4 || (tab == 3 && !canHash) -> MediaTab(shown.path)
                    else -> Details(shown)
                }
            }
        }
    }
}

@Composable
private fun Line(label: String, value: String) {
    val c = FluentTheme.colors
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = FluentTheme.typography.body, color = c.textSecondary, modifier = Modifier.width(110.dp))
        Text(value, style = FluentTheme.typography.body.copy(textDirection = TextDirection.Content), color = c.textPrimary, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun Divider() {
    Box(Modifier.fillMaxWidth().height(1.dp).background(FluentTheme.colors.divider))
}

@Composable
private fun sizeText(bytes: Long) = stringResource(R.string.props_bytes, formatBytes(bytes), "%,d".format(bytes))

@Composable
private fun General(p: PropertiesInfo, name: String, onName: (String) -> Unit, readOnly: Boolean, onReadOnly: (Boolean) -> Unit, hidden: Boolean, onHidden: (Boolean) -> Unit) {
    val c = FluentTheme.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        if (p.isFolder) FolderGlyph(glyphSize = 40.dp) else FileGlyph(p.kind, glyphSize = 40.dp)
        if (p.single) {
            FluentTextBox(value = name, onValueChange = onName, modifier = Modifier.weight(1f).testTag("props-name"))
        } else {
            Text(stringResource(R.string.props_multi, p.count), style = FluentTheme.typography.bodyLarge, color = c.textPrimary)
        }
    }
    Divider()
    if (p.single) Line(stringResource(R.string.props_type), if (p.isFolder) stringResource(R.string.type_folder) else p.kind.typeLabel())
    Line(stringResource(R.string.props_location), p.location)
    Line(stringResource(R.string.props_size), sizeText(p.bytes))
    p.sizeOnDisk?.let { Line(stringResource(R.string.props_size_disk), sizeText(it)) }
    if (p.isFolder || !p.single) Line(stringResource(R.string.props_contains), stringResource(R.string.props_contains_val, p.files, p.folders))
    if (p.single) {
        Divider()
        p.modified?.let { Line(stringResource(R.string.props_modified), ItemMapping.format(it)) }
        Divider()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.props_attrs), style = FluentTheme.typography.body, color = c.textSecondary, modifier = Modifier.width(110.dp))
            FluentCheckBox(checked = readOnly, onCheckedChange = onReadOnly, label = stringResource(R.string.props_readonly))
            FluentCheckBox(checked = hidden, onCheckedChange = onHidden, label = stringResource(R.string.props_hidden))
        }
    }
}

/** Owner, group and the read/write/execute rights, the Android counterpart of the Windows Security tab. */
@Composable
private fun Security(p: PropertiesInfo) {
    val c = FluentTheme.colors
    Line(stringResource(R.string.props_object), p.path)
    Divider()
    p.uid?.let { Line(stringResource(R.string.props_owner), it.toString()) }
    p.gid?.let { Line(stringResource(R.string.props_group), it.toString()) }
    val mode = p.mode
    if (mode == null) {
        Text(stringResource(R.string.props_no_perms), style = FluentTheme.typography.body, color = c.textSecondary)
        return
    }
    Divider()
    Row(Modifier.fillMaxWidth()) {
        Text("", Modifier.weight(1.4f))
        listOf(R.string.perm_read, R.string.perm_write, R.string.perm_exec).forEach {
            Text(stringResource(it), style = FluentTheme.typography.caption, color = c.textSecondary, modifier = Modifier.weight(1f))
        }
    }
    listOf(R.string.perm_owner to 6, R.string.perm_group to 3, R.string.perm_others to 0).forEach { (label, shift) ->
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(label), style = FluentTheme.typography.body, color = c.textPrimary, modifier = Modifier.weight(1.4f))
            listOf(4, 2, 1).forEach { bit ->
                val on = (mode shr shift) and bit != 0
                Text(if (on) "✓" else "–", style = FluentTheme.typography.body, color = if (on) c.textPrimary else c.textDisabled, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Details(p: PropertiesInfo) {
    Line(stringResource(R.string.col_name), p.name)
    Line(stringResource(R.string.props_type), if (p.isFolder) stringResource(R.string.type_folder) else p.kind.typeLabel())
    Line(stringResource(R.string.props_path), p.path)
    if (!p.isFolder) Line(stringResource(R.string.props_size), sizeText(p.bytes))
    p.modified?.let { Line(stringResource(R.string.props_modified), ItemMapping.format(it)) }
    p.dimensions?.let { Line(stringResource(R.string.props_dims), it) }
}

/** Checksums of one file, calculated on request (a big file takes a while) and comparable with a value from a web page. */
@Composable
private fun Checksums(path: String, size: Long) {
    var run by remember(path) { mutableStateOf(false) }
    var sums by remember(path) { mutableStateOf<FileHash.Sums?>(null) }
    var read by remember(path) { mutableStateOf(0L) }
    var failed by remember(path) { mutableStateOf(false) }
    var typed by remember(path) { mutableStateOf("") }
    val c = FluentTheme.colors
    androidx.compose.runtime.LaunchedEffect(run) {
        if (!run) return@LaunchedEffect
        failed = false
        val result = withContext(Dispatchers.IO) { FileHash.compute(File(path), { isActive }, { read = it }) }
        sums = result
        failed = result == null
        run = false
    }
    Text(stringResource(R.string.sums_intro), style = FluentTheme.typography.body, color = c.textSecondary)
    Spacer(Modifier.height(8.dp))
    val s = sums
    if (s == null) {
        ExplorerDialogButton(stringResource(if (run) R.string.sums_working else R.string.sums_calculate), { if (!run) run = true }, enabled = !run)
        if (run && size > 0) Text(stringResource(R.string.sums_progress, (read * 100 / size).toInt()), style = FluentTheme.typography.body, color = c.textSecondary)
        if (failed) Text(stringResource(R.string.sums_failed), style = FluentTheme.typography.body, color = c.critical)
    } else {
        Line("MD5", s.md5); Line("SHA-1", s.sha1); Line("SHA-256", s.sha256); Line("CRC-32", s.crc32)
        Spacer(Modifier.height(8.dp))
        FluentTextBox(typed, { typed = it }, Modifier.fillMaxWidth().testTag("sums-compare"), placeholder = stringResource(R.string.sums_compare))
        if (typed.isNotBlank()) {
            val ok = FileHash.matches(typed, s)
            Text(
                stringResource(if (ok) R.string.sums_match else R.string.sums_differ),
                style = FluentTheme.typography.bodyStrong, color = if (ok) c.textPrimary else c.critical,
                modifier = Modifier.testTag("sums-verdict"),
            )
        }
    }
}

/** What is stored inside a picture, song or video; JPEG pictures also let the description, author and copyright be changed (the original is kept). */
@Composable
private fun MediaTab(path: String) {
    val file = File(path)
    var info by remember(path) { mutableStateOf<MediaTags.Info?>(null) }
    var values by remember(path) { mutableStateOf<Map<MediaTags.Field, String>>(emptyMap()) }
    var saved by remember(path) { mutableStateOf<Boolean?>(null) }
    val c = FluentTheme.colors
    androidx.compose.runtime.LaunchedEffect(path) {
        val i = withContext(Dispatchers.IO) { MediaTags.read(file) }
        info = i; values = i.editable.orEmpty()
    }
    val i = info
    if (i == null) { Text(stringResource(R.string.props_calc), color = c.textSecondary); return }
    if (i.rows.isEmpty() && i.editable == null) Text(stringResource(R.string.mi_none), color = c.textSecondary, modifier = Modifier.testTag("mi-none"))
    i.rows.forEach { Line(miLabel(it.key), it.value) }
    val ed = i.editable
    if (ed != null) {
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.mi_edit_note), style = FluentTheme.typography.body, color = c.textSecondary)
        listOf(MediaTags.Field.DESCRIPTION to R.string.mi_description, MediaTags.Field.ARTIST to R.string.mi_artist, MediaTags.Field.COPYRIGHT to R.string.mi_copyright).forEach { (f, label) ->
            Text(stringResource(label), style = FluentTheme.typography.body, color = c.textPrimary)
            FluentTextBox(values[f].orEmpty(), { v -> values = values + (f to v); saved = null }, Modifier.fillMaxWidth().testTag("mi-" + f.name.lowercase()))
        }
        Spacer(Modifier.height(6.dp))
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        ExplorerDialogButton(stringResource(R.string.mi_save), { scope.launch { saved = withContext(Dispatchers.IO) { MediaTags.writeExif(file, values) } } })
        saved?.let { ok -> Text(stringResource(if (ok) R.string.mi_saved else R.string.mi_failed), color = if (ok) c.textPrimary else c.critical, modifier = Modifier.testTag("mi-result")) }
    }
}

@Composable
private fun miLabel(key: String): String = stringResource(
    when (key) {
        "dimensions" -> R.string.mi_dimensions; "camera_make" -> R.string.mi_make; "camera_model" -> R.string.mi_model
        "taken" -> R.string.mi_taken; "exposure" -> R.string.mi_exposure; "aperture" -> R.string.mi_aperture
        "iso" -> R.string.mi_iso; "focal" -> R.string.mi_focal; "software" -> R.string.mi_software; "location" -> R.string.mi_location
        "description" -> R.string.mi_description; "artist" -> R.string.mi_artist; "copyright" -> R.string.mi_copyright
        "title" -> R.string.mi_title; "album" -> R.string.mi_album; "genre" -> R.string.mi_genre; "year" -> R.string.mi_year
        "duration" -> R.string.mi_duration; else -> R.string.mi_bitrate
    },
)

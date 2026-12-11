package com.droidexplorer.feature.files

import android.graphics.Typeface
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.droidexplorer.ui.design.FluentTheme
import com.droidexplorer.ui.design.controls.ExplorerDialog
import com.droidexplorer.ui.design.controls.ExplorerDialogButton
import com.droidexplorer.ui.design.controls.FluentTextBox
import java.io.File

/** A font file shown with its details and a live preview; and the person's font collection. [path] null shows only the collection. */
@Composable
fun FontDialog(path: String?, collection: FontCollection, onOpen: (String) -> Unit, onClose: () -> Unit) {
    val c = FluentTheme.colors
    var tick by remember { mutableIntStateOf(0) }
    val file = path?.let(::File)
    val info = remember(path) { file?.let(FontInfo::read) }
    val family = remember(path) { file?.let { runCatching { FontFamily(Typeface.createFromFile(it)) }.getOrNull() } }
    var sample by remember { mutableStateOf("שלום עולם — Hello World 0123456789") }
    var size by remember { mutableIntStateOf(28) }
    var message by remember { mutableStateOf<String?>(null) }
    val inList = remember(tick) { collection.list() }
    val added = stringResource(R.string.ft_added)
    val failed = stringResource(R.string.ft_add_failed)
    ExplorerDialog(
        title = stringResource(R.string.ft_title),
        onDismissRequest = onClose,
        buttons = {
            if (file != null && info != null && !collection.contains(file)) ExplorerDialogButton(stringResource(R.string.ft_add), {
                message = if (collection.add(file) != null) added else failed; tick++
            })
            ExplorerDialogButton(stringResource(R.string.viewer_close), onClose, isDefault = true)
        },
    ) {
        if (file != null) {
            if (info == null) Text(stringResource(R.string.ft_unreadable), color = c.textPrimary, modifier = Modifier.testTag("ft-unreadable"))
            else {
                Text(info.family, style = FluentTheme.typography.subtitle, color = c.textPrimary, modifier = Modifier.testTag("ft-family"))
                Text(listOf(info.style, "${stringResource(R.string.ft_weight)} ${info.weight}", if (info.italic) stringResource(R.string.ft_italic) else "", info.format).filter { it.isNotEmpty() }.joinToString(" · "), color = c.textSecondary, style = FluentTheme.typography.caption, modifier = Modifier.testTag("ft-style"))
                Text(stringResource(R.string.ft_scripts, info.scripts.joinToString(", ").ifEmpty { "—" }), color = c.textPrimary, modifier = Modifier.testTag("ft-scripts"))
                Text(stringResource(R.string.ft_glyphs, info.glyphs) + if (info.faces > 1) "  ·  " + stringResource(R.string.ft_faces, info.faces) else "", color = c.textSecondary, style = FluentTheme.typography.caption)
                if (info.version.isNotEmpty()) Text(info.version, color = c.textSecondary, style = FluentTheme.typography.caption)
                if (info.copyright.isNotEmpty()) Text(info.copyright, color = c.textSecondary, style = FluentTheme.typography.caption, maxLines = 3)
                if (info.license.isNotEmpty()) Text(stringResource(R.string.ft_license, info.license), color = c.textSecondary, style = FluentTheme.typography.caption, maxLines = 3)
                FluentTextBox(sample, { sample = it }, Modifier.fillMaxWidth().testTag("ft-sample"))
                Text(sample, fontSize = size.sp, fontFamily = family, color = c.textPrimary, modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("ft-preview"))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ExplorerDialogButton("A−", { size = (size - 4).coerceAtLeast(10) })
                    ExplorerDialogButton("A+", { size = (size + 4).coerceAtMost(96) })
                }
            }
        }
        message?.let { Text(it, color = c.textPrimary, modifier = Modifier.testTag("ft-message")) }
        Text(stringResource(R.string.ft_collection, inList.size), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.padding(top = 8.dp).testTag("ft-collection"))
        if (inList.isEmpty()) Text(stringResource(R.string.ft_collection_empty), color = c.textSecondary, style = FluentTheme.typography.caption)
        Column(Modifier.heightIn(max = 160.dp).verticalScroll(rememberScrollState())) {
            inList.forEach { f ->
                Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(f.name, color = c.textPrimary, modifier = Modifier.weight(1f).testTag("ft-item"))
                    ExplorerDialogButton(stringResource(R.string.ft_show), { onOpen(f.path) })
                    ExplorerDialogButton(stringResource(R.string.ft_remove), { collection.remove(f); tick++ })
                }
            }
        }
    }
}

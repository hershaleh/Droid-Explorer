package com.droidexplorer.feature.files

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What the preview pane shows for the selected file. Loaded off the main thread and kept small. */
private sealed interface Preview {
    data object None : Preview
    class Picture(val image: LoadedImage) : Preview
    class Text(val text: String, val cut: Boolean) : Preview
}

private const val PREVIEW_TEXT_LIMIT = 1_500
private const val PREVIEW_TEXT_MAX_FILE = 256 * 1024L

private fun loadPreview(path: String): Preview {
    val f = File(path)
    if (!f.isFile) return Preview.None
    if (ImageLoading.isViewable(f.name)) return ImageLoading.load(path, max = 640)?.let { Preview.Picture(it) } ?: Preview.None
    if (f.length() <= PREVIEW_TEXT_MAX_FILE && TextFile.canEdit(f)) {
        val text = runCatching { TextFile.read(f).text }.getOrNull() ?: return Preview.None
        return Preview.Text(text.take(PREVIEW_TEXT_LIMIT), text.length > PREVIEW_TEXT_LIMIT)
    }
    return Preview.None
}

/**
 * Windows' Preview pane: a column at the right of the list showing the one selected file. Pictures and short
 * text are previewed; anything else shows its icon and details. Wide screens only, off by default.
 */
@Composable
fun ExplorerPreviewPane(selected: List<ExplorerItem>, modifier: Modifier = Modifier) {
    val c = FluentTheme.colors
    Row(modifier.fillMaxHeight().width(280.dp).background(c.layer).testTag("preview-pane")) {
        Box(Modifier.width(1.dp).fillMaxHeight().background(c.controlStrokeSecondary))
        Column(Modifier.fillMaxSize().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            val one = selected.singleOrNull()
            when {
                selected.isEmpty() -> Hint(stringResource(R.string.preview_none))
                one == null -> Hint(stringResource(R.string.preview_many, selected.size))
                else -> OneItem(one)
            }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, style = FluentTheme.typography.body, color = FluentTheme.colors.textSecondary)
    }
}

@Composable
private fun OneItem(item: ExplorerItem) {
    val c = FluentTheme.colors
    var preview by remember(item.path) { mutableStateOf<Preview>(Preview.None) }
    LaunchedEffect(item.path) {
        preview = withContext(Dispatchers.IO) { runCatching { loadPreview(item.path) }.getOrDefault(Preview.None) }
    }
    when (val p = preview) {
        is Preview.Picture -> Image(
            p.image.bitmap.asImageBitmap(), item.name,
            Modifier.fillMaxWidth().height(180.dp).testTag("preview-picture"), contentScale = ContentScale.Fit,
        )
        is Preview.Text -> Column(Modifier.fillMaxWidth().height(180.dp).verticalScroll(rememberScrollState()).testTag("preview-text")) {
            Text(p.text + if (p.cut) "…" else "", style = FluentTheme.typography.caption, color = c.textPrimary)
        }
        Preview.None -> FileGlyph(item.kind, glyphSize = 64.dp)
    }
    Spacer(Modifier.height(16.dp))
    Text(item.name, style = FluentTheme.typography.bodyStrong, color = c.textPrimary, maxLines = 3, overflow = TextOverflow.Ellipsis)
    Spacer(Modifier.height(4.dp))
    Text(item.kind.typeLabel(), style = FluentTheme.typography.caption, color = c.textSecondary)
    item.sizeKb?.let { Text(formatSizeKb(it), style = FluentTheme.typography.caption, color = c.textSecondary) }
    Text(item.modified, style = FluentTheme.typography.caption, color = c.textSecondary)
}

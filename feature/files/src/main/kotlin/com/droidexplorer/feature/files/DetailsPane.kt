package com.droidexplorer.feature.files

import android.graphics.BitmapFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private fun imageSize(path: String): String? {
    val f = File(path)
    if (!f.isFile || !ImageLoading.isViewable(f.name)) return null
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, o)
    return if (o.outWidth > 0 && o.outHeight > 0) "${o.outWidth} x ${o.outHeight}" else null
}

/**
 * Windows' Details pane: the selected item's properties as label and value rows, at the right of the list.
 * Wide screens only, off by default.
 */
@Composable
fun ExplorerDetailsPane(selected: List<ExplorerItem>, modifier: Modifier = Modifier) {
    val c = FluentTheme.colors
    Row(modifier.fillMaxHeight().width(260.dp).background(c.layer).testTag("details-pane")) {
        Box(Modifier.width(1.dp).fillMaxHeight().background(c.controlStrokeSecondary))
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            val one = selected.singleOrNull()
            when {
                selected.isEmpty() -> Text(stringResource(R.string.details_none), style = FluentTheme.typography.body, color = c.textSecondary)
                one == null -> Text(stringResource(R.string.preview_many, selected.size), style = FluentTheme.typography.body, color = c.textSecondary)
                else -> OneDetails(one)
            }
        }
    }
}

@Composable
private fun OneDetails(item: ExplorerItem) {
    val c = FluentTheme.colors
    var dims by remember(item.path) { mutableStateOf<String?>(null) }
    var media by remember(item.path) { mutableStateOf(MediaInfo()) }
    LaunchedEffect(item.path) {
        dims = withContext(Dispatchers.IO) { runCatching { imageSize(item.path) }.getOrNull() }
        media = withContext(Dispatchers.IO) { MediaInfo.read(File(item.path)) }
    }
    FileGlyph(item.kind, glyphSize = 48.dp)
    Spacer(Modifier.height(12.dp))
    Text(item.name, style = FluentTheme.typography.bodyStrong, color = c.textPrimary)
    Spacer(Modifier.height(12.dp))
    Field(stringResource(R.string.col_type), item.kind.typeLabel())
    item.sizeKb?.let { Field(stringResource(R.string.col_size), formatSizeKb(it)) }
    val videoDims = if (media.width != null && media.height != null) "${media.width} x ${media.height}" else null
    (dims ?: videoDims)?.let { Field(stringResource(R.string.details_dimensions), it) }
    media.title?.let { Field(stringResource(R.string.details_title), it) }
    media.artist?.let { Field(stringResource(R.string.details_artist), it) }
    media.album?.let { Field(stringResource(R.string.details_album), it) }
    media.durationMillis?.let { Field(stringResource(R.string.details_length), MediaInfo.formatDuration(it)) }
    Field(stringResource(R.string.col_modified), item.modified)
    File(item.path).parent?.let { Field(stringResource(R.string.details_location), it) }
}

@Composable
private fun Field(label: String, value: String) {
    val c = FluentTheme.colors
    Text(label, style = FluentTheme.typography.caption, color = c.textSecondary)
    Text(value, style = FluentTheme.typography.body, color = c.textPrimary, modifier = Modifier.testTag("details-value"))
    Spacer(Modifier.height(10.dp))
}

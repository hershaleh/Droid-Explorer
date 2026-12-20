package com.droidexplorer.feature.files

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentShapes
import com.droidexplorer.ui.design.FluentTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Gallery view: a large preview of the selected item (the first when none) above a strip of previews to choose from. */
@Composable
fun GalleryView(items: List<ExplorerItem>, actions: ExplorerActions, modifier: Modifier = Modifier, emptyText: String? = null) {
    val c = FluentTheme.colors
    val focus = items.firstOrNull { it.selected } ?: items.firstOrNull()
    val strip = rememberLazyListState()
    LaunchedEffect(focus?.path) { focus?.let { f -> items.indexOfFirst { it.path == f.path }.takeIf { it >= 0 }?.let { strip.animateScrollToItem(it) } } }
    Column(modifier.fillMaxSize().testTag("view-gallery")) {
        Box(Modifier.weight(1f).fillMaxWidth().clickable(enabled = focus != null) { focus?.let(actions.onOpen) }.padding(8.dp), contentAlignment = Alignment.Center) {
            if (focus == null) {
                if (emptyText != null) Text(emptyText, style = FluentTheme.typography.body, color = c.textSecondary)
            } else GalleryPreview(focus)
        }
        LazyRow(Modifier.fillMaxWidth().height(112.dp).background(c.subtleFillSecondary), state = strip, horizontalArrangement = Arrangement.spacedBy(4.dp), contentPadding = androidx.compose.foundation.layout.PaddingValues(6.dp)) {
            items(items, key = { it.path }) { it ->
                val chosen = it.path == focus?.path
                Column(
                    Modifier.width(88.dp).clip(FluentShapes.control)
                        .background(if (chosen) c.accent.copy(alpha = if (c.isDark) 0.28f else 0.18f) else androidx.compose.ui.graphics.Color.Transparent)
                        .clickable { actions.onSelectNone(); actions.onToggleSelect(it) }.padding(4.dp).testTag("gallery-thumb"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Thumb(it, 64.dp) { Box(Modifier.height(64.dp), contentAlignment = Alignment.Center) { FileGlyph(it.kind, glyphSize = 44.dp) } }
                    Text(displayName(it, actions.hideExtensions), style = FluentTheme.typography.caption, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
private fun GalleryPreview(item: ExplorerItem) {
    val c = FluentTheme.colors
    val isPicture = item.kind != ItemKind.Folder && ImageLoading.isViewable(item.name)
    var big by remember(item.path) { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(item.path) { if (isPicture) big = withContext(Dispatchers.IO) { Thumbnails.load(item.path, 1024) } }
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val b = big
        if (b != null) {
            Image(b.asImageBitmap(), item.name, Modifier.weight(1f, fill = false).fillMaxWidth().testTag("gallery-preview"), contentScale = ContentScale.Fit)
        } else {
            Thumb(item, 160.dp, Modifier.testTag("gallery-preview")) { FileGlyph(item.kind, glyphSize = 96.dp) }
        }
        Text(item.name, style = FluentTheme.typography.body, color = c.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(
            listOfNotNull(item.kind.typeLabel(), item.sizeKb?.let { formatSizeKb(it) }, item.modified.takeIf { it.isNotBlank() }).joinToString(" · "),
            style = FluentTheme.typography.caption, color = c.textSecondary, maxLines = 1,
        )
    }
}

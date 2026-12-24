package com.droidexplorer.feature.files

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.focusable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.droidexplorer.ui.design.controls.FluentTextBox
import com.droidexplorer.ui.design.icons.FluentIcon
import com.droidexplorer.ui.design.icons.FluentIcons
import java.io.File
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Page sizes of an opened PDF are read once; pages are drawn on demand (one at a time: PdfRenderer allows no more). */
private class PdfDoc(val renderer: PdfRenderer, val fd: ParcelFileDescriptor) {
    val lock = Mutex()
    val sizes: List<Pair<Int, Int>> = (0 until renderer.pageCount).map { i -> renderer.openPage(i).use { it.width to it.height } }
    fun close() { runCatching { renderer.close() }; runCatching { fd.close() } }
}

/**
 * The built-in PDF viewer (spec 6.4's basics) on Android's own PdfRenderer: pages in a scrolling column,
 * zoom in/out, page position. Password-protected or damaged files show a message instead.
 */
@Composable
fun PdfViewer(path: String, settings: ExplorerSettings? = null, onClose: () -> Unit) {
    var doc by remember(path) { mutableStateOf<PdfDoc?>(null) }
    var failed by remember(path) { mutableStateOf(false) }
    var zoom by remember(path) { mutableFloatStateOf(1f) }
    LaunchedEffect(path) {
        val opened = withContext(Dispatchers.IO) {
            try {
                val fd = ParcelFileDescriptor.open(File(path), ParcelFileDescriptor.MODE_READ_ONLY)
                try { PdfDoc(PdfRenderer(fd), fd) } catch (e: Exception) { fd.close(); null }
            } catch (_: Exception) { null }
        }
        if (opened == null) failed = true else doc = opened
    }
    DisposableEffect(path) { onDispose { doc?.close() } }

    // Search inside the PDF: the words of every page are read once, when the search box is first opened.
    val context = androidx.compose.ui.platform.LocalContext.current
    val bookmarks = remember(path, settings) { PdfBookmarks(settings) }
    var marks by remember(path, settings) { mutableStateOf(bookmarks.pages(path)) }
    var rotation by remember(path) { mutableIntStateOf(0) }
    var searching by remember(path) { mutableStateOf(false) }
    var query by remember(path) { mutableStateOf("") }
    var pageTexts by remember(path) { mutableStateOf<List<String>?>(null) }
    var textLoaded by remember(path) { mutableStateOf(false) }
    var matchIndex by remember(path) { mutableIntStateOf(0) }
    val listState = rememberLazyListState()
    LaunchedEffect(path, searching) {
        if (searching && !textLoaded) {
            pageTexts = withContext(Dispatchers.IO) { PdfText.init(context); PdfText.pages(File(path)) }
            textLoaded = true
        }
    }
    val matches = remember(pageTexts, query) { pageTexts?.let { PdfText.matchingPages(it, PdfText.terms(query)) } ?: emptyList() }
    LaunchedEffect(matches) { matchIndex = 0 }
    LaunchedEffect(matches, matchIndex) { matches.getOrNull(matchIndex)?.let { runCatching { listState.scrollToItem(it - 1) } } }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val keyFocus = remember { androidx.compose.ui.focus.FocusRequester() }
        val keyScope = rememberCoroutineScope()
        LaunchedEffect(Unit) { runCatching { keyFocus.requestFocus() } }
        Column(
            Modifier.fillMaxSize().background(Color(0xFF3A3A3A))
                .focusRequester(keyFocus).focusable()
                .onKeyEvent { ev ->
                    if (ev.type != androidx.compose.ui.input.key.KeyEventType.KeyDown) return@onKeyEvent false
                    val to = PdfKeys.target(ev.key, ev.isCtrlPressed, listState.firstVisibleItemIndex, doc?.sizes?.size ?: 0)
                    if (to == null) false else { keyScope.launch { runCatching { listState.scrollToItem(to) } }; true }
                }
                .testTag("pdf-viewer"),
        ) {
            Row(
                Modifier.fillMaxWidth().background(Color(0xCC000000)).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PdfButton(FluentIcons.Close, stringResource(R.string.viewer_close), onClose)
                Text(File(path).name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                doc?.let { Text("${it.sizes.size}", color = Color(0xFFCCCCCC)) }
                val here = listState.firstVisibleItemIndex + 1
                PdfTextButton(if (here in marks) "★" else "☆", stringResource(R.string.pdf_bookmark), { marks = bookmarks.toggle(path, here) })
                PdfTextButton("⟳", stringResource(R.string.pdf_rotate), { rotation = (rotation + 1) % 4 })
                PdfTextButton("⎙", stringResource(R.string.pdf_print), { PdfPrint.print(context, File(path)) })
                PdfButton(FluentIcons.Search, stringResource(R.string.pdf_search), { searching = !searching })
                PdfButton(FluentIcons.Remove, stringResource(R.string.pdf_zoom_out), { zoom = (zoom / 1.25f).coerceAtLeast(0.5f) })
                PdfButton(FluentIcons.Add, stringResource(R.string.pdf_zoom_in), { zoom = (zoom * 1.25f).coerceAtMost(4f) })
            }
            if (searching) Row(
                Modifier.fillMaxWidth().background(Color(0xCC202020)).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FluentTextBox(query, { query = it }, Modifier.weight(1f).testTag("pdf-find"), placeholder = stringResource(R.string.pdf_find_placeholder))
                val status = when {
                    query.isBlank() -> ""
                    !textLoaded -> "…"
                    pageTexts == null -> stringResource(R.string.pdf_search_unavailable)
                    matches.isEmpty() -> stringResource(R.string.pdf_no_matches)
                    else -> stringResource(R.string.pdf_match_of, matches[matchIndex], matchIndex + 1, matches.size)
                }
                Text(status, color = Color(0xFFCCCCCC), maxLines = 1, modifier = Modifier.testTag("pdf-find-status"))
                PdfButton(FluentIcons.Up, stringResource(R.string.pdf_find_previous), { if (matches.isNotEmpty()) matchIndex = (matchIndex + matches.size - 1) % matches.size })
                PdfButton(FluentIcons.ChevronDown, stringResource(R.string.pdf_find_next), { if (matches.isNotEmpty()) matchIndex = (matchIndex + 1) % matches.size })
            }
            if (marks.isNotEmpty()) Row(
                Modifier.fillMaxWidth().background(Color(0xCC202020)).padding(horizontal = 8.dp, vertical = 4.dp).testTag("pdf-marks"),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(stringResource(R.string.pdf_bookmarks), color = Color(0xFFCCCCCC))
                val jump = rememberCoroutineScope()
                marks.forEach { m -> Text("$m", color = Color.White, modifier = Modifier.clickable { jump.launch { runCatching { listState.scrollToItem(m - 1) } } }.padding(6.dp).testTag("pdf-mark-$m")) }
            }
            val d = doc
            when {
                failed -> Text(stringResource(R.string.pdf_cannot_open), color = Color.White, modifier = Modifier.padding(24.dp))
                d == null -> Unit
                else -> BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                    val density = LocalDensity.current
                    val pageWidth = maxWidth * zoom
                    // Draw at screen density, capped so a zoomed page never needs an enormous bitmap.
                    val pixelWidth = with(density) { pageWidth.toPx() }.toInt().coerceIn(200, 2400)
                    Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                        LazyColumn(Modifier.width(pageWidth).padding(vertical = 8.dp), state = listState, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            itemsIndexed(d.sizes) { i, (w0, h0) ->
                                val turned = rotation % 2 == 1
                                val w = if (turned) h0 else w0
                                val h = if (turned) w0 else h0
                                var bmp by remember(d, i, pixelWidth, rotation) { mutableStateOf<Bitmap?>(null) }
                                LaunchedEffect(d, i, pixelWidth, rotation) {
                                    bmp = withContext(Dispatchers.IO) {
                                        d.lock.withLock {
                                            runCatching {
                                                // Draw the page upright at the right size, then turn the picture.
                                                val uw = if (turned) pixelWidth * h0 / w0 else pixelWidth
                                                val uh = (uw.toLong() * h0 / w0).toInt().coerceAtLeast(1)
                                                val b = Bitmap.createBitmap(uw.coerceAtLeast(1), uh, Bitmap.Config.ARGB_8888).apply { eraseColor(AndroidColor.WHITE) }
                                                d.renderer.openPage(i).use { it.render(b, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY) }
                                                if (rotation == 0) b else Bitmap.createBitmap(b, 0, 0, b.width, b.height, android.graphics.Matrix().apply { postRotate(rotation * 90f) }, true)
                                            }.getOrNull()
                                        }
                                    }
                                }
                                Box(Modifier.fillMaxWidth().aspectRatio(w.toFloat() / h).background(Color.White)) {
                                    bmp?.let { Image(it.asImageBitmap(), "${i + 1}", Modifier.fillMaxSize(), contentScale = ContentScale.FillWidth) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PdfButton(icon: FluentIcons, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clickable(onClick = onClick).semantics { contentDescription = label }.testTag("pdf-" + label),
        contentAlignment = Alignment.Center,
    ) { FluentIcon(icon, size = 20.dp, tint = Color.White) }
}

@Composable
private fun PdfTextButton(glyph: String, label: String, onClick: () -> Unit) {
    Box(
        Modifier.size(40.dp).clickable(onClick = onClick).semantics { contentDescription = label }.testTag("pdf-" + label),
        contentAlignment = Alignment.Center,
    ) { Text(glyph, color = Color.White) }
}

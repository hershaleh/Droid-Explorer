package com.droidexplorer.feature.files

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.droidexplorer.ui.design.icons.FluentIcon
import com.droidexplorer.ui.design.icons.FluentIcons
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The built-in picture viewer: the picture in the middle on black, a top bar with the name and position, and a bottom
 * bar with previous/next, rotate, fit/100% and delete. Pinch or double-tap to zoom, drag to move when zoomed.
 * Arrow keys move between pictures and Esc closes. [onDelete] is only offered when [canDelete] says it can be undone.
 */
@Composable
fun ImageViewer(
    images: List<String>,
    startIndex: Int,
    canDelete: Boolean,
    onDelete: (String) -> Unit,
    onClose: () -> Unit,
    /** When set, a Share button sends the picture on screen to another app. */
    onShare: ((String) -> Unit)? = null,
) {
    val list = remember(images) { mutableStateListOf<String>().also { it.addAll(images) } }
    var index by remember { mutableIntStateOf(startIndex.coerceIn(0, (images.size - 1).coerceAtLeast(0))) }
    if (list.isEmpty()) { LaunchedEffect(Unit) { onClose() }; return }
    index = index.coerceIn(0, list.lastIndex)
    val path = list[index]

    var wallpaperMessage by remember(path) { mutableStateOf<String?>(null) }
    var turns by remember(path) { mutableIntStateOf(0) }       // quarter turns clockwise added by the person
    var scale by remember(path) { mutableFloatStateOf(1f) }
    var offset by remember(path) { mutableStateOf(Offset.Zero) }
    var box by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    // The result carries its path so a slow load of the previous picture is never shown for the current one.
    var result by remember { mutableStateOf<Pair<String, LoadedImage?>?>(null) }
    LaunchedEffect(path) {
        val image = withContext(Dispatchers.IO) { ImageLoading.load(path) }
        result = path to image
    }
    val loaded = result?.takeIf { it.first == path }?.second
    wallpaperMessage?.let { m -> LaunchedEffect(m) { kotlinx.coroutines.delay(2500); wallpaperMessage = null } }
    // GIF and WebP that really move are played; the still bitmap above supplies the size and is the fallback.
    var animation by remember { mutableStateOf<Pair<String, android.graphics.drawable.Drawable?>?>(null) }
    LaunchedEffect(path) {
        val d = if (ImageLoading.canAnimate(path)) withContext(Dispatchers.IO) { ImageLoading.loadAnimation(path) } else null
        animation = path to d
    }
    val playing = animation?.takeIf { it.first == path }?.second
    var shape by remember(path) { mutableStateOf(ImageEditing.Shape.FREE) }
    var savedAs by remember(path) { mutableStateOf<String?>(null) }
    var saveFailed by remember(path) { mutableStateOf(false) }
    var adj by remember(path) { mutableStateOf(ImageEditing.Adjust()) }
    val adjHistory = remember(path) { mutableStateListOf(ImageEditing.Adjust()) }
    var adjPos by remember(path) { mutableIntStateOf(0) }
    var adjustOpen by remember { mutableStateOf(false) }
    fun commitAdjust(v: ImageEditing.Adjust) {
        adj = v
        if (v != adjHistory[adjPos]) {
            while (adjHistory.size > adjPos + 1) adjHistory.removeAt(adjHistory.lastIndex)
            adjHistory.add(v); adjPos = adjHistory.lastIndex
        }
    }
    val shown = remember(loaded, turns, shape, adj) {
        loaded?.let { l ->
            val turned = if (turns % 4 == 0) l.bitmap else ImageLoading.rotate(l.bitmap, 90 * (turns % 4))
            ImageEditing.adjust(ImageEditing.crop(turned, shape), adj)
        }
    }
    val edited = turns % 4 != 0 || shape != ImageEditing.Shape.FREE || !adj.isDefault
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var bars by remember { mutableStateOf(true) }
    var slideshow by remember { mutableStateOf(false) }
    var slideSeconds by remember { mutableIntStateOf(SlideshowSpeeds.DEFAULT) }
    var infoOpen by remember { mutableStateOf(false) }
    var stripOpen by remember { mutableStateOf(false) }
    val rtl = androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl

    fun go(delta: Int) { if (list.size > 1) index = (index + delta + list.size) % list.size }
    LaunchedEffect(slideshow, index, slideSeconds) { if (slideshow && list.size > 1) { kotlinx.coroutines.delay(slideSeconds * 1000L); go(1) } }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier.fillMaxSize().background(Color.Black).testTag("image-viewer")
                .focusRequester(focus)
                .onPreviewKeyEvent { ev ->
                    if (ev.type != KeyEventType.KeyDown) false else when (ev.key) {
                        Key.Escape -> { onClose(); true }
                        Key.DirectionRight -> { go(1); true }
                        Key.DirectionLeft -> { go(-1); true }
                        else -> false
                    }
                }
                .onSizeChanged { box = it },
        ) {
            if (playing != null && !edited) {
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { ctx ->
                        android.widget.ImageView(ctx).apply {
                            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
                            contentDescription = File(path).name
                        }
                    },
                    update = { v ->
                        v.setImageDrawable(playing)
                        ImageLoading.play(playing)
                    },
                    modifier = Modifier.fillMaxSize().testTag("viewer-animation"),
                )
            } else shown?.let { bmp ->
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = File(path).name,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                        .pointerInput(path) {
                            // Watches (without consuming) a one-finger horizontal drag, to move to the next or previous picture.
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                var dx = 0f; var multi = false
                                do {
                                    val ev = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                    if (ev.changes.size > 1) multi = true
                                    ev.changes.firstOrNull()?.let { dx += it.positionChange().x }
                                } while (ev.changes.any { it.pressed })
                                if (!multi) { val s = ViewerMath.swipe(dx, scale, box.width.toFloat(), rtl); if (s != 0) go(s) }
                            }
                        }
                        .pointerInput(path) {
                            detectTapGestures(onTap = { bars = !bars }, onDoubleTap = {
                                scale = ViewerMath.toggleZoom(scale); offset = Offset.Zero
                            })
                        }
                        .pointerInput(path) {
                            detectTransformGestures { _, pan, zoom, _ ->
                                scale = (scale * zoom).coerceIn(1f, 16f)
                                offset = ViewerMath.clampOffset(offset + pan, scale, box.width.toFloat(), box.height.toFloat())
                            }
                        }
                        .graphicsLayer(scaleX = scale, scaleY = scale, translationX = offset.x, translationY = offset.y),
                )
            }
            wallpaperMessage?.let { m -> Text(m, color = Color.White, modifier = Modifier.align(Alignment.BottomCenter).padding(24.dp).background(Color(0xCC202020)).padding(12.dp).testTag("viewer-wallpaper-msg")) }
            if (infoOpen) {
                val lines = remember(path, loaded) { ImageInfo.lines(File(path), loaded?.width ?: 0, loaded?.height ?: 0, { n -> android.text.format.Formatter.formatFileSize(null, n) }, ImageInfo.exifReader(path)) }
                val names = mapOf(
                    InfoKey.SIZE to stringResource(R.string.vi_size), InfoKey.MODIFIED to stringResource(R.string.vi_modified), InfoKey.DIMENSIONS to stringResource(R.string.vi_dimensions),
                    InfoKey.CAMERA to stringResource(R.string.vi_camera), InfoKey.TAKEN to stringResource(R.string.vi_taken), InfoKey.EXPOSURE to stringResource(R.string.vi_exposure),
                    InfoKey.ISO to stringResource(R.string.vi_iso), InfoKey.FOCAL to stringResource(R.string.vi_focal),
                )
                androidx.compose.foundation.layout.Column(
                    Modifier.align(Alignment.CenterEnd).padding(top = 56.dp, bottom = 56.dp, start = 8.dp, end = 8.dp).background(Color(0xCC000000)).padding(12.dp).testTag("viewer-info"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) { lines.forEach { (k, v) -> Text("${names[k]}: $v", color = Color.White) } }
            }
            val info = if (result?.first != path) "" else loaded?.let { "${it.width} × ${it.height}" } ?: stringResource(R.string.viewer_cannot_open)
            if (bars) Row(
                Modifier.fillMaxWidth().background(Color(0x99000000)).padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                ViewerButton(FluentIcons.Close, stringResource(R.string.viewer_close), onClose)
                Text(File(path).name, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                val note = when {
                    saveFailed -> stringResource(R.string.viewer_save_failed)
                    savedAs != null -> stringResource(R.string.viewer_saved_as, savedAs!!)
                    else -> null
                }
                if (note != null) Text(note, color = Color(0xFF9FE0A0), maxLines = 1, modifier = Modifier.testTag("viewer-note"))
                Text("${index + 1} / ${list.size}  ·  $info", color = Color(0xFFCCCCCC), maxLines = 1)
            }
            if (bars && stripOpen && list.size > 1) {
                val listState = androidx.compose.foundation.lazy.rememberLazyListState()
                LaunchedEffect(index) { listState.animateScrollToItem((index - 2).coerceAtLeast(0)) }
                androidx.compose.foundation.lazy.LazyRow(
                    state = listState,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 60.dp).fillMaxWidth().background(Color(0x99000000)).padding(6.dp).testTag("viewer-strip"),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items(list.size) { i ->
                        val p = list[i]
                        var bmp by remember(p) { mutableStateOf(Thumbnails.cached(p, 96)) }
                        LaunchedEffect(p) { if (bmp == null) bmp = withContext(Dispatchers.IO) { Thumbnails.load(p, 96) } }
                        Box(
                            Modifier.size(56.dp).background(Color(0xFF303030))
                                .then(if (i == index) Modifier.border(2.dp, Color(0xFF60CDFF)) else Modifier)
                                .clickable { index = i }.testTag("viewer-strip-item"),
                        ) { bmp?.let { Image(it.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) } }
                    }
                }
            }
            if (bars && adjustOpen) ImageAdjustPanel(
                value = adj, onLive = { adj = it }, onCommit = { commitAdjust(it) },
                canUndo = adjPos > 0, canRedo = adjPos < adjHistory.lastIndex,
                onUndo = { if (adjPos > 0) { adjPos--; adj = adjHistory[adjPos] } },
                onRedo = { if (adjPos < adjHistory.lastIndex) { adjPos++; adj = adjHistory[adjPos] } },
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 60.dp),
            )
            if (bars) Row(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().background(Color(0x99000000)).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
            ) {
                ViewerButton(FluentIcons.Back, stringResource(R.string.viewer_previous), { go(-1) }, enabled = list.size > 1)
                ViewerButton(FluentIcons.Forward, stringResource(R.string.viewer_next), { go(1) }, enabled = list.size > 1)
                ViewerButton(FluentIcons.Undo, stringResource(R.string.viewer_rotate_left), { turns = (turns + 3) % 4 })
                ViewerButton(FluentIcons.Refresh, stringResource(R.string.viewer_rotate_right), { turns = (turns + 1) % 4 })
                ViewerButton(FluentIcons.Picture, stringResource(R.string.viewer_crop), { shape = ImageEditing.nextShape(shape) })
                androidx.compose.foundation.layout.Box(Modifier.size(44.dp).clickable { adjustOpen = !adjustOpen }.testTag("viewer-adjust"), contentAlignment = Alignment.Center) { Text("◐", color = if (adjustOpen) Color(0xFF60CDFF) else Color.White) }
                if (edited) {
                    ViewerButton(FluentIcons.Download, stringResource(R.string.viewer_save_copy), {
                        val bmp = shown
                        if (bmp != null) scope.launch {
                            val out = withContext(Dispatchers.IO) { ImageEditing.saveCopy(path, bmp) }
                            savedAs = out?.name
                            saveFailed = out == null
                        }
                    })
                }
                if (list.size > 1) ViewerButton(if (slideshow) FluentIcons.Pause else FluentIcons.Play, stringResource(R.string.vi_slideshow), { slideshow = !slideshow })
                if (list.size > 1 && slideshow) androidx.compose.foundation.layout.Box(Modifier.size(44.dp).clickable { slideSeconds = SlideshowSpeeds.next(slideSeconds) }.testTag("viewer-slide-speed"), contentAlignment = Alignment.Center) { Text("${slideSeconds}s", color = Color.White) }
                if (list.size > 1) androidx.compose.foundation.layout.Box(Modifier.size(44.dp).clickable { stripOpen = !stripOpen }.testTag("viewer-strip-button"), contentAlignment = Alignment.Center) { Text("▦", color = if (stripOpen) Color(0xFF60CDFF) else Color.White) }
                androidx.compose.foundation.layout.Box(Modifier.size(44.dp).clickable { infoOpen = !infoOpen }.testTag("viewer-info-button"), contentAlignment = Alignment.Center) { Text("ⓘ", color = if (infoOpen) Color(0xFF60CDFF) else Color.White) }
                ViewerButton(FluentIcons.View, stringResource(if (scale > 1f) R.string.viewer_fit else R.string.viewer_zoom), {
                    if (scale > 1f) { scale = 1f; offset = Offset.Zero } else scale = 2.5f
                })
                run {
                    val ctx = androidx.compose.ui.platform.LocalContext.current
                    val okText = stringResource(R.string.viewer_wallpaper_done)
                    val failText = stringResource(R.string.viewer_wallpaper_failed)
                    androidx.compose.foundation.layout.Box(Modifier.size(44.dp).clickable(enabled = loaded != null) {
                        loaded?.let { img -> wallpaperMessage = if (Wallpapers.set(ctx, img.bitmap, turns)) okText else failText }
                    }.testTag("viewer-wallpaper"), contentAlignment = Alignment.Center) { Text("🖼", color = if (loaded != null) Color.White else Color(0xFF888888)) }
                }
                onShare?.let { share -> ViewerButton(FluentIcons.Share, stringResource(R.string.cmd_share), { share(path) }) }
                if (canDelete) {
                    ViewerButton(FluentIcons.Delete, stringResource(R.string.cmd_delete), {
                        val gone = path
                        onDelete(gone)
                        list.remove(gone)
                    })
                }
            }
        }
    }
}

@Composable
private fun ViewerButton(icon: FluentIcons, label: String, onClick: () -> Unit, enabled: Boolean = true) {
    Box(
        Modifier.size(44.dp)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label }
            .testTag("viewer-" + label),
        contentAlignment = Alignment.Center,
    ) { FluentIcon(icon, size = 20.dp, tint = if (enabled) Color.White else Color(0x66FFFFFF)) }
}

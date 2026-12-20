package com.droidexplorer.feature.files

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Small previews of pictures and videos for the icon, tile, content and gallery views. Kept in memory only. */
object Thumbnails {
    private val cache = object : LruCache<String, Bitmap>(300) {}

    fun canThumb(name: String) = ImageLoading.isViewable(name) || MediaKinds.video.contains(name.substringAfterLast('.', "").lowercase())

    private fun key(path: String, px: Int) = "$path|${File(path).lastModified()}|$px"

    fun cached(path: String, px: Int): Bitmap? = cache.get(key(path, px))

    /** A bitmap whose longer side is about [px]; null for anything that has no picture or cannot be read. */
    fun load(path: String, px: Int): Bitmap? {
        cached(path, px)?.let { return it }
        val f = File(path)
        if (!f.isFile) return null
        val bmp = if (ImageLoading.isViewable(f.name)) ImageLoading.load(path, px)?.bitmap else videoFrame(path, px)
        if (bmp != null) cache.put(key(path, px), bmp)
        return bmp
    }

    private fun videoFrame(path: String, px: Int): Bitmap? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(path)
            val frame = r.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC) ?: r.getFrameAtTime(0) ?: return null
            val scale = px.toFloat() / maxOf(frame.width, frame.height)
            if (scale >= 1f) frame else Bitmap.createScaledBitmap(frame, (frame.width * scale).toInt().coerceAtLeast(1), (frame.height * scale).toInt().coerceAtLeast(1), true)
        } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null } finally { runCatching { r.release() } }
    }
}

/** A picture or video's preview in a [size] square (cropped to fill); [fallback] (the usual glyph) is shown while it loads, or when there is none. */
@Composable
fun Thumb(item: ExplorerItem, size: Dp, modifier: Modifier = Modifier, fallback: @Composable () -> Unit) {
    val px = with(LocalDensity.current) { size.roundToPx() }.coerceAtLeast(32)
    if (item.kind == ItemKind.Folder || !Thumbnails.canThumb(item.name)) { fallback(); return }
    var bmp by remember(item.path, px) { mutableStateOf(Thumbnails.cached(item.path, px)) }
    LaunchedEffect(item.path, px) { if (bmp == null) bmp = withContext(Dispatchers.IO) { Thumbnails.load(item.path, px) } }
    val b = bmp
    if (b == null) fallback()
    else Image(b.asImageBitmap(), null, modifier.size(size).clip(RoundedCornerShape(4.dp)), contentScale = ContentScale.Crop)
}

package com.droidexplorer.feature.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.droidexplorer.ui.design.FluentTheme
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** How much two pictures of the same size differ. */
object ImageDiff {
    /** Share of pixels (0..1) where any colour channel differs by more than [tolerance]. Arrays hold ARGB pixels. */
    fun share(a: IntArray, b: IntArray, tolerance: Int = 24): Float {
        require(a.size == b.size) { "pictures must be the same size" }
        if (a.isEmpty()) return 0f
        var n = 0
        for (i in a.indices) {
            val x = a[i]; val y = b[i]
            if (abs((x shr 16 and 255) - (y shr 16 and 255)) > tolerance || abs((x shr 8 and 255) - (y shr 8 and 255)) > tolerance ||
                abs((x and 255) - (y and 255)) > tolerance || abs((x ushr 24) - (y ushr 24)) > tolerance) n++
        }
        return n.toFloat() / a.size
    }

    fun percent(share: Float): Int = if (share <= 0f) 0 else max(1, Math.round(share * 100f))
}

private class Loaded(val left: Bitmap, val right: Bitmap, val percent: Int)

private fun load(f: File, maxSide: Int): Bitmap? {
    val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(f.path, o)
    if (o.outWidth <= 0 || o.outHeight <= 0) return null
    var s = 1
    while (max(o.outWidth, o.outHeight) / s > maxSide * 2) s *= 2
    return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
}

/**
 * Two pictures on top of each other with a draggable divider (left of it the first picture, right of it the second),
 * and how many pixels differ. The second picture is stretched to the size of the first.
 */
@Composable
fun ImageCompareView(left: File, right: File) {
    val c = FluentTheme.colors
    var loaded by remember(left, right) { mutableStateOf<Loaded?>(null) }
    var failed by remember(left, right) { mutableStateOf(false) }
    var split by remember { mutableFloatStateOf(0.5f) }
    LaunchedEffect(left, right) {
        val r = withContext(Dispatchers.IO) {
            val a = load(left, 640); val b = load(right, 640)
            if (a == null || b == null) null else {
                val scaled = if (b.width == a.width && b.height == a.height) b else Bitmap.createScaledBitmap(b, a.width, a.height, true)
                val pa = IntArray(a.width * a.height).also { a.getPixels(it, 0, a.width, 0, 0, a.width, a.height) }
                val pb = IntArray(a.width * a.height).also { scaled.getPixels(it, 0, a.width, 0, 0, a.width, a.height) }
                Loaded(a, scaled, ImageDiff.percent(ImageDiff.share(pa, pb)))
            }
        }
        if (r == null) failed = true else loaded = r
    }
    Column {
        val l = loaded
        if (failed) Text(stringResource(R.string.cmp_image_failed), color = c.textSecondary, modifier = Modifier.testTag("cmp-image-failed"))
        if (l != null) {
            Text(stringResource(R.string.cmp_image_diff, l.percent), style = FluentTheme.typography.bodyStrong, color = c.textPrimary, modifier = Modifier.testTag("cmp-image-diff"))
            Text(stringResource(R.string.cmp_image_hint), color = c.textSecondary)
            val a = l.left.asImageBitmap(); val b = l.right.asImageBitmap()
            Canvas(
                Modifier.fillMaxWidth().height(240.dp).testTag("cmp-image-overlay").pointerInput(Unit) {
                    detectHorizontalDragGestures { change, _ -> change.consume(); split = (change.position.x / size.width).coerceIn(0f, 1f) }
                },
            ) {
                val scale = minOf(size.width / a.width, size.height / a.height)
                val w = (a.width * scale).toInt(); val h = (a.height * scale).toInt()
                val ox = ((size.width - w) / 2).toInt(); val oy = ((size.height - h) / 2).toInt()
                drawImage(a, dstOffset = IntOffset(ox, oy), dstSize = IntSize(w, h))
                val x = ox + w * split
                clipRect(left = x, top = oy.toFloat(), right = (ox + w).toFloat(), bottom = (oy + h).toFloat()) {
                    drawImage(b, dstOffset = IntOffset(ox, oy), dstSize = IntSize(w, h))
                }
                drawLine(Color.White, Offset(x, oy.toFloat()), Offset(x, (oy + h).toFloat()), strokeWidth = 3f)
            }
        }
    }
}

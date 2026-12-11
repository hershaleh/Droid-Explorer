package com.droidexplorer.feature.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface

/** A decoded picture: [bitmap] may be smaller than the file (see [ImageLoading.load]); [width]/[height] are the file's real size. */
class LoadedImage(val bitmap: Bitmap, val width: Int, val height: Int)

/** Reads pictures for the viewer with Android's own decoders (no extra libraries), shrinking big ones to fit memory. */
object ImageLoading {
    /** Formats Android can decode on every supported version, plus HEIF where the device supports it. */
    /** Camera "raw" files; only the preview picture stored inside them is shown (full raw development is not done). */
    val rawExtensions = setOf("dng", "nef", "cr2", "cr3", "arw", "orf", "rw2", "raf", "srw", "pef")
    val extensions = setOf("jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "avif", "svg", "tif", "tiff") + rawExtensions

    fun isViewable(name: String) = name.substringAfterLast('.', "").lowercase() in extensions

    /** The power-of-two shrink factor that brings the longer side down to at most [max] pixels. */
    fun sampleSize(width: Int, height: Int, max: Int): Int {
        var sample = 1
        while (maxOf(width, height) / sample > max) sample *= 2
        return sample
    }

    /** Decodes [path] (longer side at most [max] pixels) and applies the camera rotation from EXIF. Null when unreadable. */
    fun load(path: String, max: Int = 2048): LoadedImage? =
        if (path.endsWith(".svg", ignoreCase = true)) loadSvg(path, max)
        else loadBitmap(path, max) ?: if (needsPreview(path)) loadEmbeddedPreview(path) else null

    private fun needsPreview(path: String) = path.substringAfterLast('.', "").lowercase().let { it in rawExtensions || it == "tif" || it == "tiff" }

    /** The small picture many camera and TIFF files carry inside; null when there is none. */
    private fun loadEmbeddedPreview(path: String): LoadedImage? = try {
        val bytes = ExifInterface(path).thumbnailBytes
        val bmp = bytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        if (bmp == null) null else LoadedImage(bmp, bmp.width, bmp.height)
    } catch (_: Exception) { null } catch (_: OutOfMemoryError) { null }

    /** Draws an SVG picture at a size whose longer side is [max] pixels (smaller pictures are enlarged up to 1024). */
    private fun loadSvg(path: String, max: Int): LoadedImage? = try {
        java.io.File(path).inputStream().use { input ->
            val svg = com.caverock.androidsvg.SVG.getFromInputStream(input)
            var w = svg.documentWidth
            var h = svg.documentHeight
            if (w <= 0f || h <= 0f) svg.documentViewBox?.let { w = it.width(); h = it.height() }
            if (w <= 0f || h <= 0f) { w = 512f; h = 512f }
            val scale = minOf(max, 1024) / maxOf(w, h)
            val bw = (w * scale).toInt().coerceAtLeast(1)
            val bh = (h * scale).toInt().coerceAtLeast(1)
            val bmp = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bmp)
            canvas.drawColor(android.graphics.Color.WHITE)
            svg.renderToCanvas(canvas, android.graphics.RectF(0f, 0f, bw.toFloat(), bh.toFloat()))
            LoadedImage(bmp, w.toInt().coerceAtLeast(1), h.toInt().coerceAtLeast(1))
        }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    /** True for pictures that can move: GIF and WebP (API 28 and later decode them with ImageDecoder). */
    fun canAnimate(path: String): Boolean =
        android.os.Build.VERSION.SDK_INT >= 28 && (path.endsWith(".gif", ignoreCase = true) || path.endsWith(".webp", ignoreCase = true))

    /** An animated drawable for [path] when the file really has several frames, else null. */
    fun loadAnimation(path: String): android.graphics.drawable.Drawable? {
        if (android.os.Build.VERSION.SDK_INT < 28 || !canAnimate(path)) return null
        return try {
            val d = android.graphics.ImageDecoder.decodeDrawable(android.graphics.ImageDecoder.createSource(java.io.File(path)))
            if (d is android.graphics.drawable.AnimatedImageDrawable) d else null
        } catch (_: Exception) {
            null
        } catch (_: OutOfMemoryError) {
            null
        }
    }

    /** Starts [d] (looping) when it is an animated picture. */
    fun play(d: android.graphics.drawable.Drawable) {
        if (android.os.Build.VERSION.SDK_INT >= 28) startAnimated(d)
    }

    @androidx.annotation.RequiresApi(28)
    private fun startAnimated(d: android.graphics.drawable.Drawable) {
        (d as? android.graphics.drawable.AnimatedImageDrawable)?.apply {
            repeatCount = android.graphics.drawable.AnimatedImageDrawable.REPEAT_INFINITE
            start()
        }
    }

    private fun loadBitmap(path: String, max: Int): LoadedImage? = try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) null else {
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, max) }
            val raw = BitmapFactory.decodeFile(path, opts)
            if (raw == null) null else {
                val turn = exifDegrees(path)
                val bmp = if (turn == 0) raw else rotate(raw, turn)
                val swapped = turn == 90 || turn == 270
                LoadedImage(bmp, if (swapped) bounds.outHeight else bounds.outWidth, if (swapped) bounds.outWidth else bounds.outHeight)
            }
        }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    fun rotate(src: Bitmap, degrees: Int): Bitmap {
        val m = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
    }

    private fun exifDegrees(path: String): Int = try {
        when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (_: Exception) {
        0
    }
}

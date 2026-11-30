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
    val extensions = setOf("jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif")

    fun isViewable(name: String) = name.substringAfterLast('.', "").lowercase() in extensions

    /** The power-of-two shrink factor that brings the longer side down to at most [max] pixels. */
    fun sampleSize(width: Int, height: Int, max: Int): Int {
        var sample = 1
        while (maxOf(width, height) / sample > max) sample *= 2
        return sample
    }

    /** Decodes [path] (longer side at most [max] pixels) and applies the camera rotation from EXIF. Null when unreadable. */
    fun load(path: String, max: Int = 2048): LoadedImage? = try {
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

package com.droidexplorer.feature.files

import android.graphics.Bitmap
import java.io.File

/** Simple picture editing: crop to a shape and save the result as a new file next to the original. */
object ImageEditing {
    /** A crop shape as width:height. [FREE] means no crop. */
    enum class Shape(val w: Int, val h: Int) { FREE(0, 0), SQUARE(1, 1), FOUR_THREE(4, 3), SIXTEEN_NINE(16, 9), THREE_FOUR(3, 4), NINE_SIXTEEN(9, 16) }

    /** Colour, flip and size changes; every value at its default means "unchanged". Brightness, contrast and saturation run from -100 to 100. */
    data class Adjust(
        val brightness: Int = 0, val contrast: Int = 0, val saturation: Int = 0,
        val flipH: Boolean = false, val flipV: Boolean = false, val sizePercent: Int = 100,
    ) {
        val isDefault: Boolean get() = this == Adjust()
    }

    val SIZES = listOf(100, 75, 50, 25)
    fun nextSize(p: Int): Int = SIZES[(SIZES.indexOf(p).let { if (it < 0) 0 else it } + 1) % SIZES.size]

    /** A new bitmap with [a] applied; [src] itself when nothing changes. */
    fun adjust(src: Bitmap, a: Adjust): Bitmap {
        if (a.isDefault) return src
        val w = src.width; val h = src.height
        val out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(out)
        val sat = android.graphics.ColorMatrix().apply { setSaturation((1f + a.saturation / 100f).coerceAtLeast(0f)) }
        val scale = (1f + a.contrast / 100f).coerceAtLeast(0f)
        val shift = 128f * (1f - scale) + a.brightness * 2.55f
        val cb = android.graphics.ColorMatrix(floatArrayOf(
            scale, 0f, 0f, 0f, shift,
            0f, scale, 0f, 0f, shift,
            0f, 0f, scale, 0f, shift,
            0f, 0f, 0f, 1f, 0f,
        ))
        sat.postConcat(cb)
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply { colorFilter = android.graphics.ColorMatrixColorFilter(sat) }
        val m = android.graphics.Matrix().apply { postScale(if (a.flipH) -1f else 1f, if (a.flipV) -1f else 1f, w / 2f, h / 2f) }
        canvas.drawBitmap(src, m, paint)
        if (a.sizePercent >= 100) return out
        val nw = (w * a.sizePercent / 100).coerceAtLeast(1); val nh = (h * a.sizePercent / 100).coerceAtLeast(1)
        return Bitmap.createScaledBitmap(out, nw, nh, true)
    }

    fun nextShape(s: Shape): Shape = Shape.values()[(s.ordinal + 1) % Shape.values().size]

    /** The biggest centered part of [src] with the shape's proportions; the same bitmap for [Shape.FREE]. */
    fun crop(src: Bitmap, shape: Shape): Bitmap {
        if (shape == Shape.FREE) return src
        val target = shape.w.toDouble() / shape.h
        var w = src.width
        var h = src.height
        if (w.toDouble() / h > target) w = (h * target).toInt().coerceAtLeast(1) else h = (w / target).toInt().coerceAtLeast(1)
        if (w == src.width && h == src.height) return src
        return Bitmap.createBitmap(src, (src.width - w) / 2, (src.height - h) / 2, w, h)
    }

    /**
     * Writes [bitmap] as "name - Edited.ext" (numbered if that exists) beside [original]. JPEG and WebP keep their
     * format; everything else (PNG, GIF, SVG, ...) is saved as PNG. The original is never touched. Returns null if
     * the folder cannot be written.
     */
    fun saveCopy(original: String, bitmap: Bitmap): File? {
        val src = File(original)
        val ext = src.extension.lowercase()
        val (format, outExt) = when (ext) {
            "jpg", "jpeg" -> Bitmap.CompressFormat.JPEG to ext
            "webp" -> @Suppress("DEPRECATION") Bitmap.CompressFormat.WEBP to ext
            else -> Bitmap.CompressFormat.PNG to "png"
        }
        val dir = src.parentFile ?: return null
        var target = File(dir, "${src.nameWithoutExtension} - Edited.$outExt")
        var n = 2
        while (target.exists()) { target = File(dir, "${src.nameWithoutExtension} - Edited ($n).$outExt"); n++ }
        val part = File(dir, ".${target.name}.part")
        return try {
            part.outputStream().use { if (!bitmap.compress(format, 95, it)) return null }
            if (part.renameTo(target)) target else null
        } catch (e: java.io.IOException) {
            null
        } finally {
            part.delete()
        }
    }
}

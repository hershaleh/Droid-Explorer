package com.droidexplorer.feature.files

import android.graphics.Bitmap
import java.io.File

/** Simple picture editing: crop to a shape and save the result as a new file next to the original. */
object ImageEditing {
    /** A crop shape as width:height. [FREE] means no crop. */
    enum class Shape(val w: Int, val h: Int) { FREE(0, 0), SQUARE(1, 1), FOUR_THREE(4, 3), SIXTEEN_NINE(16, 9), THREE_FOUR(3, 4), NINE_SIXTEEN(9, 16) }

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

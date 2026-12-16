package com.droidexplorer.feature.files

import androidx.compose.ui.geometry.Offset
import java.io.File
import java.text.DateFormat
import java.util.Date

enum class InfoKey { SIZE, MODIFIED, DIMENSIONS, CAMERA, TAKEN, EXPOSURE, ISO, FOCAL }

/** The pure parts of the picture viewer: panning limits, swipe decisions and the information panel. */
object ViewerMath {
    /** Keeps a zoomed picture from being dragged out of view: at most half of the extra size on each side. */
    fun clampOffset(offset: Offset, scale: Float, widthPx: Float, heightPx: Float): Offset {
        if (scale <= 1f) return Offset.Zero
        val mx = widthPx * (scale - 1f) / 2f; val my = heightPx * (scale - 1f) / 2f
        return Offset(offset.x.coerceIn(-mx, mx), offset.y.coerceIn(-my, my))
    }

    /** +1 (next), -1 (previous) or 0 for a horizontal drag of [dx]; only when not zoomed and the drag is long enough. */
    fun swipe(dx: Float, scale: Float, widthPx: Float, rtl: Boolean = false): Int {
        if (scale > 1.01f || widthPx <= 0f || kotlin.math.abs(dx) < widthPx * 0.18f) return 0
        val forward = dx < 0 // dragging left reveals the next picture
        return if (forward != rtl) 1 else -1
    }

    /** Next position of a zoom button: back to fit when zoomed, otherwise 2.5x. */
    fun toggleZoom(scale: Float): Float = if (scale > 1f) 1f else 2.5f
}

/** Seconds between pictures in the slideshow; each tap on the speed label moves to the next one. */
object SlideshowSpeeds {
    val SECONDS = listOf(2, 3, 5, 10)
    const val DEFAULT = 3
    fun next(current: Int): Int = SECONDS[(SECONDS.indexOf(current).let { if (it < 0) SECONDS.indexOf(DEFAULT) else it } + 1) % SECONDS.size]
}

object ImageInfo {
    /** File facts plus camera facts from EXIF when the picture has them. [exif] returns a tag's text or null. */
    fun lines(file: File, width: Int, height: Int, format: (Long) -> String, exif: (String) -> String?): List<Pair<InfoKey, String>> {
        val out = ArrayList<Pair<InfoKey, String>>()
        out += InfoKey.SIZE to format(file.length())
        out += InfoKey.MODIFIED to DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(file.lastModified()))
        if (width > 0 && height > 0) out += InfoKey.DIMENSIONS to "$width × $height"
        val camera = listOfNotNull(exif("Make"), exif("Model")).map { it.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(" ")
        if (camera.isNotEmpty()) out += InfoKey.CAMERA to camera
        exif("DateTimeOriginal")?.takeIf { it.isNotBlank() }?.let { out += InfoKey.TAKEN to it.trim() }
        val exposure = listOfNotNull(exif("FNumber")?.let { "f/$it" }, exif("ExposureTime")?.let { exposureText(it) }).joinToString("  ")
        if (exposure.isNotEmpty()) out += InfoKey.EXPOSURE to exposure
        exif("ISOSpeedRatings")?.takeIf { it.isNotBlank() }?.let { out += InfoKey.ISO to it.trim() }
        exif("FocalLength")?.let { fraction(it) }?.let { out += InfoKey.FOCAL to "${trim(it)} mm" }
        return out
    }

    private fun trim(d: Double) = if (d == d.toLong().toDouble()) d.toLong().toString() else "%.1f".format(d)

    /** "1/250" style text for an exposure time given in seconds ("0.004"). */
    fun exposureText(seconds: String): String? {
        val s = seconds.toDoubleOrNull() ?: return null
        if (s <= 0) return null
        return if (s >= 1) "${trim(s)} s" else "1/${Math.round(1 / s)} s"
    }

    /** "50/1" or "4.2" as a number. */
    fun fraction(text: String): Double? {
        val p = text.split('/')
        return if (p.size == 2) { val a = p[0].toDoubleOrNull(); val b = p[1].toDoubleOrNull(); if (a != null && b != null && b != 0.0) a / b else null } else text.toDoubleOrNull()
    }

    /** Reads the EXIF tags through the system reader; empty when the file has none or cannot be read. */
    fun exifReader(path: String): (String) -> String? {
        val e = runCatching { android.media.ExifInterface(path) }.getOrNull() ?: return { null }
        return { tag -> runCatching { e.getAttribute(tag) }.getOrNull() }
    }
}

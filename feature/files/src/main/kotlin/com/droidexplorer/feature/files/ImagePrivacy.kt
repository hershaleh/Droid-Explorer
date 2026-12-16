package com.droidexplorer.feature.files

import android.media.ExifInterface
import java.io.File

/** What a JPEG gives away about where and with what it was taken, and a way to save a copy without it. */
object ImagePrivacy {
    private val LOCATION = listOf(
        ExifInterface.TAG_GPS_LATITUDE, ExifInterface.TAG_GPS_LATITUDE_REF, ExifInterface.TAG_GPS_LONGITUDE, ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE, ExifInterface.TAG_GPS_ALTITUDE_REF, ExifInterface.TAG_GPS_TIMESTAMP, ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_PROCESSING_METHOD, ExifInterface.TAG_GPS_SPEED, ExifInterface.TAG_GPS_SPEED_REF,
        ExifInterface.TAG_GPS_IMG_DIRECTION, ExifInterface.TAG_GPS_IMG_DIRECTION_REF, ExifInterface.TAG_GPS_DEST_LATITUDE, ExifInterface.TAG_GPS_DEST_LONGITUDE,
    )
    private val DEVICE = listOf(
        ExifInterface.TAG_MAKE, ExifInterface.TAG_MODEL, ExifInterface.TAG_SOFTWARE, ExifInterface.TAG_ARTIST, ExifInterface.TAG_COPYRIGHT,
        ExifInterface.TAG_DATETIME, ExifInterface.TAG_DATETIME_ORIGINAL, ExifInterface.TAG_DATETIME_DIGITIZED, ExifInterface.TAG_IMAGE_DESCRIPTION,
        ExifInterface.TAG_USER_COMMENT, ExifInterface.TAG_MAKER_NOTE, ExifInterface.TAG_LENS_MAKE, ExifInterface.TAG_LENS_MODEL,
        ExifInterface.TAG_BODY_SERIAL_NUMBER, ExifInterface.TAG_CAMERA_OWNER_NAME,
    )

    enum class Mode { LOCATION, ALL }

    data class Found(val hasLocation: Boolean, val deviceTags: Int)

    fun isJpeg(name: String) = name.lowercase().let { it.endsWith(".jpg") || it.endsWith(".jpeg") }

    /** Null when the file cannot be read as a picture with metadata. */
    fun inspect(file: File): Found? = try {
        val e = ExifInterface(file.path)
        Found(LOCATION.any { e.getAttribute(it) != null }, DEVICE.count { e.getAttribute(it) != null })
    } catch (ex: Exception) { null }

    /** "name - private.jpg" and then "name - private (2).jpg" when taken. */
    fun copyName(src: File): File {
        val base = src.nameWithoutExtension; val ext = src.extension
        var n = 1
        while (true) {
            val f = File(src.parentFile, base + " - private" + (if (n > 1) " ($n)" else "") + (if (ext.isEmpty()) "" else ".$ext"))
            if (!f.exists()) return f
            n++
        }
    }

    /** Saves a copy of [src] with the chosen metadata removed; the original is never changed. Returns null when it could not be done. */
    fun strip(src: File, mode: Mode): File? {
        if (!src.isFile || !isJpeg(src.name)) return null
        val dst = copyName(src)
        return try {
            src.copyTo(dst)
            val e = ExifInterface(dst.path)
            val tags = if (mode == Mode.ALL) LOCATION + DEVICE else LOCATION
            tags.forEach { e.setAttribute(it, null) }
            e.saveAttributes()
            dst
        } catch (ex: Exception) { dst.delete(); null }
    }
}

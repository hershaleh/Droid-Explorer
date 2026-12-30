package com.droidexplorer.feature.files

import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import java.io.File
import java.io.IOException

/** Facts stored inside a picture, song or video, and the few picture fields that can be edited (JPEG). */
object MediaTags {
    enum class Field { DESCRIPTION, ARTIST, COPYRIGHT, TITLE, ALBUM }

    /** One line to show. [key] is a stable name used for the label string. */
    data class Row(val key: String, val value: String)

    class Info(val rows: List<Row>, val editable: Map<Field, String>?)

    private val imageExt = setOf("jpg", "jpeg", "png", "webp", "heic", "heif", "dng", "gif", "bmp")
    private val mediaExt = setOf("mp3", "m4a", "aac", "flac", "ogg", "opus", "wav", "wma", "mp4", "m4v", "mkv", "webm", "3gp", "mov", "avi")

    fun isImage(f: File) = f.extension.lowercase() in imageExt
    fun isMedia(f: File) = f.extension.lowercase() in mediaExt
    fun isJpeg(f: File) = f.extension.lowercase().let { it == "jpg" || it == "jpeg" }
    fun supports(f: File) = f.isFile && (isImage(f) || isMedia(f))

    fun read(file: File): Info {
        val rows = ArrayList<Row>()
        var editable: Map<Field, String>? = null
        if (isImage(file)) {
            try {
                val e = ExifInterface(file.path)
                fun add(key: String, tag: String) { e.getAttribute(tag)?.trim()?.takeIf { it.isNotEmpty() }?.let { rows += Row(key, it) } }
                val w = e.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0); val h = e.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
                if (w > 0 && h > 0) rows += Row("dimensions", "$w × $h")
                add("camera_make", ExifInterface.TAG_MAKE); add("camera_model", ExifInterface.TAG_MODEL)
                add("taken", ExifInterface.TAG_DATETIME_ORIGINAL); if (rows.none { it.key == "taken" }) add("taken", ExifInterface.TAG_DATETIME)
                add("exposure", ExifInterface.TAG_EXPOSURE_TIME); add("aperture", ExifInterface.TAG_F_NUMBER)
                add("iso", ExifInterface.TAG_ISO_SPEED_RATINGS); add("focal", ExifInterface.TAG_FOCAL_LENGTH)
                add("software", ExifInterface.TAG_SOFTWARE)
                val ll = FloatArray(2)
                @Suppress("DEPRECATION")
                if (e.getLatLong(ll)) rows += Row("location", "%.5f, %.5f".format(ll[0], ll[1]))
                if (isJpeg(file)) {
                    editable = mapOf(
                        Field.DESCRIPTION to (e.getAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION).orEmpty()),
                        Field.ARTIST to (e.getAttribute(ExifInterface.TAG_ARTIST).orEmpty()),
                        Field.COPYRIGHT to (e.getAttribute(ExifInterface.TAG_COPYRIGHT).orEmpty()),
                    )
                } else {
                    add("description", ExifInterface.TAG_IMAGE_DESCRIPTION); add("artist", ExifInterface.TAG_ARTIST); add("copyright", ExifInterface.TAG_COPYRIGHT)
                }
            } catch (_: IOException) { } catch (_: RuntimeException) { }
        } else if (isMedia(file)) {
            editable = AudioTags.read(file)
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(file.path)
                fun add(key: String, code: Int, f: (String) -> String = { it }) { r.extractMetadata(code)?.trim()?.takeIf { it.isNotEmpty() }?.let { rows += Row(key, f(it)) } }
                add("title", MediaMetadataRetriever.METADATA_KEY_TITLE); add("artist", MediaMetadataRetriever.METADATA_KEY_ARTIST)
                add("album", MediaMetadataRetriever.METADATA_KEY_ALBUM); add("genre", MediaMetadataRetriever.METADATA_KEY_GENRE)
                add("year", MediaMetadataRetriever.METADATA_KEY_YEAR)
                add("duration", MediaMetadataRetriever.METADATA_KEY_DURATION) { ms -> ms.toLongOrNull()?.let(::clock) ?: ms }
                add("bitrate", MediaMetadataRetriever.METADATA_KEY_BITRATE) { b -> b.toLongOrNull()?.let { "${it / 1000} kbps" } ?: b }
                val w = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH); val h = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                if (w != null && h != null) rows += Row("dimensions", "$w × $h")
            } catch (_: RuntimeException) {
            } finally { try { r.release() } catch (_: Exception) { } }
        }
        return Info(rows, editable)
    }

    /** Saves the edited fields: ID3 tags for an MP3, EXIF for a JPEG. */
    fun write(file: File, values: Map<Field, String>): Boolean = if (AudioTags.supports(file)) AudioTags.write(file, values) else writeExif(file, values)

    fun clock(ms: Long): String {
        val s = ms / 1000
        return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
    }

    /**
     * Writes the fields into a JPEG. First keeps a copy of the untouched original beside it ("name (original).jpg"),
     * unless one is already there. Returns false when nothing was changed.
     */
    fun writeExif(file: File, values: Map<Field, String>, backup: Boolean = true): Boolean {
        if (!isJpeg(file) || !file.canWrite()) return false
        val dir = file.parentFile ?: return false
        try {
            if (backup) {
                val copy = File(dir, "${file.nameWithoutExtension} (original).${file.extension}")
                if (!copy.exists()) file.copyTo(copy)
            }
            val e = ExifInterface(file.path)
            values[Field.DESCRIPTION]?.let { e.setAttribute(ExifInterface.TAG_IMAGE_DESCRIPTION, it) }
            values[Field.ARTIST]?.let { e.setAttribute(ExifInterface.TAG_ARTIST, it) }
            values[Field.COPYRIGHT]?.let { e.setAttribute(ExifInterface.TAG_COPYRIGHT, it) }
            e.saveAttributes()
            return true
        } catch (_: IOException) {
            return false
        }
    }
}

package com.droidexplorer.feature.files

import android.media.MediaMetadataRetriever
import com.droidexplorer.storage.api.Sorting
import java.io.File

/** Properties of an audio or video file, shown in the Details pane. Every field is optional. */
data class MediaInfo(
    val title: String? = null,
    val artist: String? = null,
    val album: String? = null,
    val durationMillis: Long? = null,
    val width: Int? = null,
    val height: Int? = null,
) {
    val isEmpty get() = this == MediaInfo()

    companion object {
        private val MEDIA_EXTENSIONS = setOf("mp3", "m4a", "wav", "flac", "ogg", "aac", "mp4", "mkv", "avi", "mov", "webm", "3gp")

        /** 3:05 or 1:02:03, as Windows shows the length. */
        fun formatDuration(millis: Long): String {
            val total = millis / 1000
            val h = total / 3600
            val m = total % 3600 / 60
            val s = total % 60
            return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
        }

        /** Reads the tags of [file]; an unreadable or unsupported file gives an empty result. */
        fun read(file: File): MediaInfo {
            if (!file.isFile || Sorting.extension(file.name) !in MEDIA_EXTENSIONS) return MediaInfo()
            val r = MediaMetadataRetriever()
            return try {
                r.setDataSource(file.path)
                fun s(key: Int) = r.extractMetadata(key)?.trim()?.takeIf { it.isNotEmpty() }
                MediaInfo(
                    title = s(MediaMetadataRetriever.METADATA_KEY_TITLE),
                    artist = s(MediaMetadataRetriever.METADATA_KEY_ARTIST),
                    album = s(MediaMetadataRetriever.METADATA_KEY_ALBUM),
                    durationMillis = s(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull(),
                    width = s(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull(),
                    height = s(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull(),
                )
            } catch (_: Exception) {
                MediaInfo()
            } finally {
                runCatching { r.release() }
            }
        }
    }
}

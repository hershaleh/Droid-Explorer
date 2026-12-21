package com.droidexplorer.feature.files

import android.content.Context
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState

/** What a headset, a Bluetooth device or the lock screen can ask the player to do. */
class RemoteActions(
    val play: () -> Unit, val pause: () -> Unit, val next: () -> Unit, val previous: () -> Unit, val seekTo: (Long) -> Unit,
)

/** Connects the player to Android's media buttons (headset, Bluetooth, steering wheel) while the player window is open. */
class MediaRemote(context: Context, private val actions: RemoteActions) {
    internal val callback = object : MediaSession.Callback() {
        override fun onPlay() = actions.play()
        override fun onPause() = actions.pause()
        override fun onSkipToNext() = actions.next()
        override fun onSkipToPrevious() = actions.previous()
        override fun onSeekTo(pos: Long) = actions.seekTo(pos)
        override fun onStop() = actions.pause()
    }
    private val session = MediaSession(context.applicationContext, "DroidExplorerPlayer").apply {
        setCallback(callback)
        isActive = true
    }

    fun update(playing: Boolean, positionMs: Long, title: String, durationMs: Long) {
        runCatching {
            session.setMetadata(MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title).putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs).build())
            session.setPlaybackState(state(playing, positionMs))
        }
    }

    fun release() { runCatching { session.isActive = false; session.release() } }

    companion object {
        const val SUPPORTED = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
            PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or PlaybackState.ACTION_SEEK_TO or PlaybackState.ACTION_STOP

        fun state(playing: Boolean, positionMs: Long): PlaybackState = PlaybackState.Builder()
            .setActions(SUPPORTED)
            .setState(if (playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED, positionMs.coerceAtLeast(0), if (playing) 1f else 0f)
            .build()
    }
}

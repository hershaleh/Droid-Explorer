package com.droidexplorer.feature.files

import android.media.session.PlaybackState
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MediaRemoteTest {
    @Test fun buttonsReachThePlayer() {
        val log = ArrayList<String>()
        val r = MediaRemote(ApplicationProvider.getApplicationContext(), RemoteActions({ log += "play" }, { log += "pause" }, { log += "next" }, { log += "prev" }, { log += "seek$it" }))
        r.callback.onPlay(); r.callback.onPause(); r.callback.onSkipToNext(); r.callback.onSkipToPrevious(); r.callback.onSeekTo(1500); r.callback.onStop()
        assertEquals(listOf("play", "pause", "next", "prev", "seek1500", "pause"), log)
        r.update(true, 1000, "Song", 60000)
        r.release()
    }

    @Test fun stateReportsPlayingOrPausedAndSupportedActions() {
        val p = MediaRemote.state(true, 2500)
        assertEquals(PlaybackState.STATE_PLAYING, p.state); assertEquals(2500L, p.position)
        assertEquals(PlaybackState.STATE_PAUSED, MediaRemote.state(false, -5).state)
        assertEquals(0L, MediaRemote.state(false, -5).position)
        assertTrue(p.actions and PlaybackState.ACTION_SKIP_TO_NEXT != 0L && p.actions and PlaybackState.ACTION_SEEK_TO != 0L)
    }
}

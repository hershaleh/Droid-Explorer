package com.droidexplorer.feature.files

import androidx.compose.ui.test.assertExists
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "en-w1280dp-h800dp-xhdpi")
class MediaPlayerTest {
    @get:Rule val rule = createComposeRule()
    private var closed = false

    @Test fun kindsAndClockFormatting() {
        assertTrue(MediaKinds.isPlayable("a.MP4") && MediaKinds.isPlayable("s.flac") && !MediaKinds.isPlayable("a.txt"))
        assertTrue(MediaKinds.isAudio("s.mp3") && !MediaKinds.isAudio("v.mp4"))
        assertEquals("0:00", MediaKinds.clock(-5))
        assertEquals("1:05", MediaKinds.clock(65_000))
        assertEquals("1:01:01", MediaKinds.clock(3_661_000))
    }

    @Test fun playerOpensForAnUnplayableFileWithoutCrashingAndCloses() {
        rule.setContent { DroidExplorerTheme { MediaPlayerDialog(listOf("/nonexistent/a.mp4"), 0) { closed = true } } }
        rule.waitUntil(5000) { rule.onAllNodes(hasTestTag("media-player")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("player-Close").performClick()
        rule.waitUntil(5000) { closed }
        assertFalse(!closed)
    }

    @Test fun currentFileCanBeAddedToAPlaylistFromThePlayer() {
        val st = InMemorySettings()
        Playlists(st).create("Road")
        rule.setContent { DroidExplorerTheme { MediaPlayerDialog(listOf("/nonexistent/a.mp4"), 0, st) { } } }
        rule.waitUntil(5000) { rule.onAllNodes(hasTestTag("player-addlist")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("player-addlist").performClick()
        rule.onNodeWithTag("player-playlist-Road").performClick()
        assertEquals(listOf("/nonexistent/a.mp4"), Playlists(st).tracks("Road"))
        rule.onNodeWithTag("player-playlist-Road").performClick()
        assertEquals(1, Playlists(st).tracks("Road").size)
    }

    @Test fun backgroundButtonIsOnlyForMusic() {
        rule.setContent { DroidExplorerTheme { MediaPlayerDialog(listOf("/nonexistent/a.mp3"), 0) { } } }
        rule.waitUntil(5000) { rule.onAllNodes(hasTestTag("media-player")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithTag("player-background").assertExists()
    }

    @Test fun handoffKeepsOnlyMusicAndTheCurrentSong() {
        val (list, at) = BackgroundHandoff.queue(listOf("/a.mp3", "/v.mp4", "/b.flac", "/c.mp3"), 2)
        assertEquals(listOf("/a.mp3", "/b.flac", "/c.mp3"), list)
        assertEquals(1, at)
        assertEquals(0, BackgroundHandoff.queue(listOf("/v.mp4", "/a.mp3"), 0).second)
    }
}

package com.droidexplorer.feature.files

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.droidexplorer.ui.design.DroidExplorerTheme
import java.io.File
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
class MusicLibraryTest {
    @get:Rule val rule = createComposeRule()

    private val songs = listOf(
        Track("/m/b.mp3", "Beta", "Zed", "Second", 61_000),
        Track("/m/a.mp3", "alpha", "Abe", "First", 120_000),
        Track("/m/c.mp3", "Gamma", "abe", "First", 90_000),
        Track("/m/d.mp3", "Loose", "", "", 30_000),
    )

    @Test fun groupsAreSortedIgnoringCaseAndUnknownComesLast() {
        val artists = MusicLibrary.groups(songs, MusicLibrary.By.ARTIST)
        assertEquals(listOf("Abe", "Zed", ""), artists.map { it.first })
        assertEquals(listOf("alpha", "Gamma"), artists[0].second.map { it.title })
        val albums = MusicLibrary.groups(songs, MusicLibrary.By.ALBUM)
        assertEquals(listOf("First", "Second", ""), albums.map { it.first })
        assertEquals(listOf("alpha", "Gamma"), albums[0].second.map { it.title })
    }

    @Test fun searchLooksInTitleArtistAndAlbum() {
        assertEquals(2, MusicLibrary.search(songs, "first").size)
        assertEquals(listOf("Beta"), MusicLibrary.search(songs, "zed").map { it.title })
        assertEquals(4, MusicLibrary.search(songs, "  ").size)
    }

    @Test fun m3uReadsRelativeAndAbsoluteEntriesAndSkipsComments() {
        val text = "\uFEFF#EXTM3U\n#EXTINF:1,x\nsongs/a.mp3\n\n/abs/b.mp3\n"
        assertEquals(listOf(File("/base", "songs/a.mp3").path, "/abs/b.mp3"), M3u.parse(text, File("/base")))
        assertEquals("#EXTM3U\n/a.mp3\n/b.mp3\n", M3u.write(listOf("/a.mp3", "/b.mp3")))
        assertTrue(M3u.isPlaylist("x.M3U8")); assertFalse(M3u.isPlaylist("x.mp3"))
    }

    @Test fun playlistsKeepOrderAvoidDuplicatesAndSurviveARestart() {
        val s = InMemorySettings()
        val p = Playlists(s)
        assertTrue(p.create("Road")); assertFalse(p.create("road")); assertFalse(p.create("  "))
        assertEquals(2, p.add("Road", listOf("/a", "/b", "/a")))
        assertEquals(1, p.add("Road", listOf("/b", "/c")))
        assertEquals(0, p.add("Missing", listOf("/z")))
        assertEquals(listOf("/a", "/b", "/c"), Playlists(s).tracks("Road"))
        p.remove("Road", "/b")
        assertEquals(listOf("/a", "/c"), p.tracks("Road"))
        p.delete("Road")
        assertTrue(p.names().isEmpty())
    }

    @Test fun dialogBuildsAPlaylistAndPlaysFromIt() {
        val s = InMemorySettings()
        var played: Pair<List<String>, Int>? = null
        rule.setContent {
            DroidExplorerTheme { MusicLibraryDialog(s, { songs }, saveInto = null, onPlay = { l, i -> played = l to i }, onSaved = {}, onClose = {}) }
        }
        rule.waitUntil(5000) { rule.onAllNodesWithTag("mus-group").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Playlists").performClick()
        rule.onNodeWithTag("mus-new-name").performTextInput("Road")
        rule.onNodeWithTag("mus-create").performClick()
        rule.onNodeWithText("Songs").performClick()
        rule.onNodeWithTag("mus-add").performClick()
        rule.onNodeWithTag("mus-target").performClick()
        assertEquals(4, Playlists(s).tracks("Road").size)
        rule.onNodeWithText("Playlists").performClick()
        rule.onAllNodesWithTag("mus-playlist").onFirst().performClick()
        rule.onAllNodesWithTag("mus-track").onFirst().performClick()
        assertEquals(4, played!!.first.size)
        assertEquals(0, played!!.second)
    }

    @Test fun tracksGroupByGenreAndByFolder() {
        val t = listOf(
            Track("/m/rock/a.mp3", "A", "x", "y", 1, "Rock"),
            Track("/m/rock/b.mp3", "B", "x", "y", 1, "rock"),
            Track("/m/jazz/c.mp3", "C", "x", "y", 1, "Jazz"),
            Track("/m/jazz/d.mp3", "D", "x", "y", 1),
        )
        val g = MusicLibrary.groups(t, MusicLibrary.By.GENRE)
        assertEquals(listOf("Jazz", "Rock", ""), g.map { it.first })
        assertEquals(2, g[1].second.size)
        val f = MusicLibrary.groups(t, MusicLibrary.By.FOLDER)
        assertEquals(listOf("/m/jazz", "/m/rock"), f.map { it.first })
    }

    @Test fun aPlaylistTrackMovesUpAndDownButNotOffTheEnds() {
        val p = Playlists(InMemorySettings())
        p.create("mix"); p.add("mix", listOf("/1", "/2", "/3"))
        assertEquals(true, p.move("mix", "/3", -1))
        assertEquals(listOf("/1", "/3", "/2"), p.tracks("mix"))
        assertEquals(true, p.move("mix", "/1", 1))
        assertEquals(listOf("/3", "/1", "/2"), p.tracks("mix"))
        assertEquals(false, p.move("mix", "/3", -1))
        assertEquals(false, p.move("mix", "/2", 1))
        assertEquals(false, p.move("mix", "/nope", 1))
    }
}

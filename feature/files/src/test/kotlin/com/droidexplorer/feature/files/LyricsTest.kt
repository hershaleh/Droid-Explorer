package com.droidexplorer.feature.files

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsTest {
    @Test fun readsTimedLinesAndSkipsTags() {
        val c = Lyrics.parse("[ar:Someone]\n[00:01.50]First\n[00:05.00]Second\n[00:09.25]\n[00:12.00]Last")
        assertEquals(listOf("First", "Second", "Last"), c.map { it.text })
        assertEquals(1500L, c[0].startMs)
        assertEquals(5000L, c[0].endMs)
        assertEquals(9250L, c[1].endMs)
    }
    @Test fun oneLineCanRepeatAtSeveralTimes() {
        val c = Lyrics.parse("[00:10.00][00:30.00]Chorus\n[00:20.00]Verse")
        assertEquals(listOf("Chorus", "Verse", "Chorus"), c.map { it.text })
    }
    @Test fun currentLineFollowsPosition() {
        val c = Lyrics.parse("[00:01.00]A\n[00:03.00]B")
        assertNull(Subtitles.at(c, 500))
        assertEquals("A", Subtitles.at(c, 1500))
        assertEquals("B", Subtitles.at(c, 3500))
    }
}

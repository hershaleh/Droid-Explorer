package com.droidexplorer.feature.files

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerSupportTest {
    @Test fun parsesSrtAndVtt() {
        val srt = "1\n00:00:01,000 --> 00:00:03,500\nHello <i>there</i>\n\n2\n00:01:00,000 --> 00:01:02,000\nline one\nline two\n"
        val c = Subtitles.parse(srt)
        assertEquals(2, c.size); assertEquals(1000L, c[0].startMs); assertEquals(3500L, c[0].endMs); assertEquals("Hello there", c[0].text)
        assertEquals(60_000L, c[1].startMs); assertEquals("line one\nline two", c[1].text)
        val vtt = Subtitles.parse("WEBVTT\n\n00:02.000 --> 00:04.000\nShort form\n")
        assertEquals(2000L, vtt.single().startMs); assertEquals("Short form", vtt.single().text)
    }

    @Test fun cueForPosition() {
        val c = Subtitles.parse("1\n00:00:01,000 --> 00:00:02,000\nA\n")
        assertNull(Subtitles.at(c, 500)); assertEquals("A", Subtitles.at(c, 1500)); assertNull(Subtitles.at(c, 2000))
    }

    @Test fun findsSubtitleNextToVideo() {
        val d = java.nio.file.Files.createTempDirectory("sub").toFile()
        val v = File(d, "movie.mp4").apply { writeText("x") }
        assertNull(Subtitles.findFor(v))
        File(d, "movie.srt").writeText("1\n00:00:01,000 --> 00:00:02,000\nA\n")
        assertEquals("movie.srt", Subtitles.findFor(v)?.name)
    }

    @Test fun resumeRemembersMiddleButNotStartOrEnd() {
        val r = PlaybackResume(InMemorySettings())
        r.save("/a.mp4", 5_000, 100_000); assertEquals(0L, r.get("/a.mp4"))
        r.save("/a.mp4", 50_000, 100_000); assertEquals(50_000L, r.get("/a.mp4"))
        r.save("/a.mp4", 95_000, 100_000); assertEquals(0L, r.get("/a.mp4"))
    }

    @Test fun resumeKeepsLatestHundred() {
        val r = PlaybackResume(InMemorySettings())
        for (i in 1..105) r.save("/v$i.mp4", 20_000, 100_000)
        assertEquals(0L, r.get("/v1.mp4")); assertEquals(20_000L, r.get("/v105.mp4"))
    }

    @Test fun speedCyclesAndLabels() {
        assertEquals(1.25f, PlayerSpeeds.next(1f)); assertEquals(0.5f, PlayerSpeeds.next(2f))
        assertEquals("1.5×", PlayerSpeeds.label(1.5f)); assertEquals("2×", PlayerSpeeds.label(2f)); assertEquals("0.75×", PlayerSpeeds.label(0.75f))
    }
}

class PlayOrderTest {
    private val first: (Int) -> Int = { 0 }
    private val last: (Int) -> Int = { it - 1 }

    @Test fun manualMovesInOrderAndWraps() {
        assertEquals(2, PlayOrder.manual(1, 5, 1, false, first)); assertEquals(4, PlayOrder.manual(0, 5, -1, false, first))
        assertEquals(0, PlayOrder.manual(4, 5, 1, false, first)); assertEquals(0, PlayOrder.manual(0, 1, 1, false, first))
    }

    @Test fun shuffleNeverRepeatsTheSameTrackAndReachesAllOthers() {
        for (i in 0 until 4) {
            val a = PlayOrder.manual(i, 4, 1, true, first); val b = PlayOrder.manual(i, 4, 1, true, last)
            assertTrue(a != i && b != i && a in 0..3 && b in 0..3)
        }
        assertEquals(setOf(0, 1, 3), (0..2).map { r -> PlayOrder.manual(2, 4, 1, true) { r } }.toSet())
    }

    @Test fun afterEndFollowsTheRepeatMode() {
        assertEquals(3, PlayOrder.afterEnd(2, 5, RepeatMode.OFF, false, first)); assertNull(PlayOrder.afterEnd(4, 5, RepeatMode.OFF, false, first))
        assertEquals(0, PlayOrder.afterEnd(4, 5, RepeatMode.ALL, false, first)); assertEquals(4, PlayOrder.afterEnd(4, 5, RepeatMode.ONE, false, first))
        assertNull(PlayOrder.afterEnd(0, 1, RepeatMode.OFF, false, first)); assertEquals(0, PlayOrder.afterEnd(0, 1, RepeatMode.ALL, false, first))
        assertTrue(PlayOrder.afterEnd(4, 5, RepeatMode.OFF, true, first) != 4)
    }

    @Test fun repeatModeCycles() { assertEquals(RepeatMode.ALL, RepeatMode.OFF.next()); assertEquals(RepeatMode.ONE, RepeatMode.ALL.next()); assertEquals(RepeatMode.OFF, RepeatMode.ONE.next()) }
}

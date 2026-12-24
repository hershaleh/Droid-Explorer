package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayQueueTest {
    private fun songs(dir: File, n: Int) = (1..n).map { File(dir, "s$it.mp3").apply { writeText("x") }.path }

    @Test fun walksThroughTheListAndStopsAtTheEnd() {
        val dir = Files.createTempDirectory("de-q").toFile()
        try {
            val q = PlayQueue(songs(dir, 3), 1)
            assertEquals("s2", q.title)
            assertTrue(q.ended()); assertEquals("s3", q.title)
            assertFalse(q.ended()); assertEquals("s3", q.title)
            q.repeat = RepeatMode.ALL
            assertTrue(q.ended()); assertEquals("s1", q.title)
            q.previous(); assertEquals("s3", q.title)
            q.next(); assertEquals("s1", q.title)
            q.repeat = RepeatMode.ONE
            assertTrue(q.ended()); assertEquals("s1", q.title)
        } finally { dir.deleteRecursively() }
    }

    @Test fun missingFilesAreLeftOutAndAnEmptyQueueSaysSo() {
        val dir = Files.createTempDirectory("de-q2").toFile()
        try {
            val q = PlayQueue(songs(dir, 2) + File(dir, "gone.mp3").path, 5)
            assertEquals(2, q.paths.size); assertEquals("s2", q.title)
            val empty = PlayQueue(listOf(File(dir, "none.mp3").path))
            assertTrue(empty.isEmpty); assertNull(empty.current)
        } finally { dir.deleteRecursively() }
    }

    @Test fun shuffleNeverRepeatsTheSameSongInARow() {
        val dir = Files.createTempDirectory("de-q3").toFile()
        try {
            val q = PlayQueue(songs(dir, 4), 0, shuffle = true, random = { 0 })
            repeat(5) { val before = q.index; q.next(); assertTrue(q.index != before) }
        } finally { dir.deleteRecursively() }
    }
}

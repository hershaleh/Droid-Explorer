package com.droidexplorer.feature.files

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MediaInfoTest {
    @Test fun lengthIsShownLikeWindows() {
        assertEquals("0:05", MediaInfo.formatDuration(5_400))
        assertEquals("3:05", MediaInfo.formatDuration(185_000))
        assertEquals("1:02:03", MediaInfo.formatDuration(3_723_000))
    }

    @Test fun nonMediaAndBrokenFilesGiveAnEmptyResult() {
        val dir = Files.createTempDirectory("de-media").toFile()
        try {
            val text = File(dir, "a.txt").apply { writeText("x") }
            val fake = File(dir, "b.mp3").apply { writeText("not audio") }
            assertTrue(MediaInfo.read(text).isEmpty)
            assertTrue(MediaInfo.read(fake).isEmpty)
            assertTrue(MediaInfo.read(File(dir, "missing.mp3")).isEmpty)
        } finally {
            dir.deleteRecursively()
        }
    }
}

package com.droidexplorer.feature.files

import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class MediaTagsTest {
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-media").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun jpeg(name: String = "p.jpg"): File {
        val f = File(dir, name)
        val b = Bitmap.createBitmap(8, 6, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }
        f.outputStream().use { b.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        return f
    }

    @Test fun jpegFieldsCanBeWrittenReadBackAndTheOriginalIsKept() {
        val f = jpeg()
        val before = f.readBytes()
        assertEquals(mapOf(MediaTags.Field.DESCRIPTION to "", MediaTags.Field.ARTIST to "", MediaTags.Field.COPYRIGHT to ""), MediaTags.read(f).editable)
        assertTrue(MediaTags.writeExif(f, mapOf(MediaTags.Field.DESCRIPTION to "Sunset", MediaTags.Field.ARTIST to "Dana")))
        val after = MediaTags.read(f).editable!!
        assertEquals("Sunset", after[MediaTags.Field.DESCRIPTION]); assertEquals("Dana", after[MediaTags.Field.ARTIST])
        val copy = File(dir, "p (original).jpg")
        assertTrue(copy.exists()); assertTrue(before.contentEquals(copy.readBytes()))
        // a second edit keeps the first, untouched original
        assertTrue(MediaTags.writeExif(f, mapOf(MediaTags.Field.DESCRIPTION to "Again")))
        assertTrue(before.contentEquals(copy.readBytes()))
    }

    @Test fun onlyJpegIsEditableAndOtherFilesGiveNothingOrRows() {
        val png = File(dir, "x.png").also { it.writeBytes(byteArrayOf(1, 2, 3)) }
        assertFalse(MediaTags.writeExif(png, mapOf(MediaTags.Field.ARTIST to "a")))
        assertNull(MediaTags.read(png).editable)
        val txt = File(dir, "n.txt").also { it.writeText("hi") }
        assertFalse(MediaTags.supports(txt)); assertTrue(MediaTags.supports(jpeg("q.JPG")))
        assertNotNull(MediaTags.read(File(dir, "broken.mp3").also { it.writeText("not audio") }))
    }

    @Test fun clockFormatsMinutesAndHours() {
        assertEquals("3:05", MediaTags.clock(185_000)); assertEquals("1:01:01", MediaTags.clock(3_661_000))
    }
}

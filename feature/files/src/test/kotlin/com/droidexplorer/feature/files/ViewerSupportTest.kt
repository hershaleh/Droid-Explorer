package com.droidexplorer.feature.files

import androidx.compose.ui.geometry.Offset
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerSupportTest {
    @Test fun panIsKeptInsideThePicture() {
        assertEquals(Offset.Zero, ViewerMath.clampOffset(Offset(50f, 50f), 1f, 1000f, 800f))
        assertEquals(Offset(1000f, -800f), ViewerMath.clampOffset(Offset(5000f, -5000f), 3f, 1000f, 800f))
        assertEquals(Offset(10f, 20f), ViewerMath.clampOffset(Offset(10f, 20f), 3f, 1000f, 800f))
    }

    @Test fun swipeNeedsAFarEnoughDragAndNoZoom() {
        assertEquals(1, ViewerMath.swipe(-300f, 1f, 1000f))
        assertEquals(-1, ViewerMath.swipe(300f, 1f, 1000f))
        assertEquals(0, ViewerMath.swipe(-100f, 1f, 1000f))
        assertEquals(0, ViewerMath.swipe(-500f, 2f, 1000f))
        assertEquals(-1, ViewerMath.swipe(-300f, 1f, 1000f, rtl = true))
    }

    @Test fun zoomToggles() { assertEquals(2.5f, ViewerMath.toggleZoom(1f)); assertEquals(1f, ViewerMath.toggleZoom(2.5f)) }

    @Test fun infoLinesFromExif() {
        val f = File.createTempFile("infoimg", ".jpg").apply { writeBytes(ByteArray(2048)); deleteOnExit() }
        val tags = mapOf("Make" to "Canon", "Model" to "Canon EOS", "FNumber" to "2.8", "ExposureTime" to "0.004", "ISOSpeedRatings" to "200", "FocalLength" to "50/1", "DateTimeOriginal" to "2024:05:01 10:00:00")
        val lines = ImageInfo.lines(f, 4000, 3000, { "$it B" }, { tags[it] }).toMap()
        assertEquals("2048 B", lines[InfoKey.SIZE]); assertEquals("4000 × 3000", lines[InfoKey.DIMENSIONS])
        assertEquals("Canon EOS", lines[InfoKey.CAMERA]?.removePrefix("Canon "))
        assertEquals("f/2.8  1/250 s", lines[InfoKey.EXPOSURE]); assertEquals("200", lines[InfoKey.ISO]); assertEquals("50 mm", lines[InfoKey.FOCAL])
    }

    @Test fun infoWithoutExifHasOnlyFileFacts() {
        val f = File.createTempFile("infoimg", ".png").apply { deleteOnExit() }
        val lines = ImageInfo.lines(f, 0, 0, { "x" }, { null })
        assertEquals(listOf(InfoKey.SIZE, InfoKey.MODIFIED), lines.map { it.first })
    }

    @Test fun exposureAndFractionParsing() {
        assertEquals("1/1000 s", ImageInfo.exposureText("0.001")); assertEquals("2 s", ImageInfo.exposureText("2")); assertNull(ImageInfo.exposureText("abc"))
        assertEquals(0.5, ImageInfo.fraction("1/2")!!, 0.0001); assertNull(ImageInfo.fraction("1/0")); assertTrue(ImageInfo.fraction("4.2")!! > 4)
    }

    @Test fun slideshowSpeedCyclesThroughTheListAndWraps() {
        assertEquals(5, SlideshowSpeeds.next(3)); assertEquals(10, SlideshowSpeeds.next(5))
        assertEquals(2, SlideshowSpeeds.next(10)); assertEquals(3, SlideshowSpeeds.next(2))
        assertEquals(5, SlideshowSpeeds.next(99))   // unknown value starts from the default
    }
}

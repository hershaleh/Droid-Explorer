package com.droidexplorer.feature.files

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34])
class ImageEditingTest {
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("de-edit").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun bmp(w: Int, h: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

    @Test fun cropSquareTakesTheCenter() {
        val out = ImageEditing.crop(bmp(40, 20), ImageEditing.Shape.SQUARE)
        assertEquals(20, out.width); assertEquals(20, out.height)
    }

    @Test fun cropTallPictureToWide() {
        val out = ImageEditing.crop(bmp(20, 40), ImageEditing.Shape.SIXTEEN_NINE)
        assertEquals(20, out.width); assertEquals(11, out.height)
    }

    @Test fun freeKeepsThePicture() {
        val b = bmp(10, 10)
        assertTrue(ImageEditing.crop(b, ImageEditing.Shape.FREE) === b)
    }

    @Test fun shapesCycleBackToFree() {
        var s = ImageEditing.Shape.FREE
        repeat(ImageEditing.Shape.values().size) { s = ImageEditing.nextShape(s) }
        assertEquals(ImageEditing.Shape.FREE, s)
    }

    @Test fun saveCopyNeverTouchesTheOriginalAndNumbers() {
        val original = File(dir, "a.gif").apply { writeText("x") }
        val first = ImageEditing.saveCopy(original.path, bmp(8, 4))
        val second = ImageEditing.saveCopy(original.path, bmp(8, 4))
        assertEquals("a - Edited.png", first?.name)
        assertEquals("a - Edited (2).png", second?.name)
        assertEquals("x", original.readText())
        val read = BitmapFactory.decodeFile(first!!.path)
        assertNotNull(read); assertEquals(8, read.width)
        assertTrue(dir.listFiles()!!.none { it.name.endsWith(".part") })
    }

    @Test fun jpegStaysJpeg() {
        val original = File(dir, "p.JPG").apply { writeText("x") }
        assertEquals("p - Edited.jpg", ImageEditing.saveCopy(original.path, bmp(4, 4))?.name)
    }

    @Test fun adjustChangesBrightnessSaturationFlipAndSize() {
        val src = bmp(8, 4).apply { eraseColor(android.graphics.Color.rgb(100, 100, 100)) }
        assertTrue(ImageEditing.adjust(src, ImageEditing.Adjust()) === src)
        val brighter = ImageEditing.adjust(src, ImageEditing.Adjust(brightness = 50))
        assertTrue(android.graphics.Color.red(brighter.getPixel(1, 1)) > 100)
        val darker = ImageEditing.adjust(src, ImageEditing.Adjust(brightness = -50))
        assertTrue(android.graphics.Color.red(darker.getPixel(1, 1)) < 100)
        val grey = ImageEditing.adjust(bmp(2, 2).apply { eraseColor(android.graphics.Color.rgb(200, 50, 50)) }, ImageEditing.Adjust(saturation = -100)).getPixel(0, 0)
        assertEquals(android.graphics.Color.red(grey), android.graphics.Color.green(grey))
        val two = bmp(2, 1).apply { setPixel(0, 0, android.graphics.Color.RED); setPixel(1, 0, android.graphics.Color.BLUE) }
        val flipped = ImageEditing.adjust(two, ImageEditing.Adjust(flipH = true))
        assertEquals(android.graphics.Color.BLUE, flipped.getPixel(0, 0))
        val half = ImageEditing.adjust(bmp(40, 20), ImageEditing.Adjust(sizePercent = 50))
        assertEquals(20, half.width); assertEquals(10, half.height)
        assertEquals(75, ImageEditing.nextSize(100)); assertEquals(100, ImageEditing.nextSize(25))
    }
}

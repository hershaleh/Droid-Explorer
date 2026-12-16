package com.droidexplorer.feature.files

import android.graphics.Bitmap
import android.media.ExifInterface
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
class ImagePrivacyTest {
    private lateinit var dir: File
    @Before fun setUp() { dir = Files.createTempDirectory("img-priv").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    private fun photo(): File {
        val f = File(dir, "p.jpg")
        val bmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        f.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val e = ExifInterface(f.path)
        e.setAttribute(ExifInterface.TAG_GPS_LATITUDE, "31/1,46/1,0/1"); e.setAttribute(ExifInterface.TAG_GPS_LATITUDE_REF, "N")
        e.setAttribute(ExifInterface.TAG_GPS_LONGITUDE, "35/1,13/1,0/1"); e.setAttribute(ExifInterface.TAG_GPS_LONGITUDE_REF, "E")
        e.setAttribute(ExifInterface.TAG_MAKE, "Acme"); e.setAttribute(ExifInterface.TAG_MODEL, "Cam 1")
        e.saveAttributes()
        return f
    }

    @Test fun inspectSeesLocationAndDeviceTags() {
        val f = photo()
        val found = ImagePrivacy.inspect(f)!!
        assertTrue(found.hasLocation); assertTrue(found.deviceTags >= 2)
    }

    @Test fun removingLocationKeepsCameraTagsAndTheOriginal() {
        val f = photo(); val before = f.readBytes()
        val out = ImagePrivacy.strip(f, ImagePrivacy.Mode.LOCATION)
        assertNotNull(out); assertEquals("p - private.jpg", out!!.name)
        assertTrue(before.contentEquals(f.readBytes()))
        val e = ExifInterface(out.path)
        assertNull(e.getAttribute(ExifInterface.TAG_GPS_LATITUDE)); assertEquals("Acme", e.getAttribute(ExifInterface.TAG_MAKE))
    }

    @Test fun removingAllClearsCameraTagsToo() {
        val out = ImagePrivacy.strip(photo(), ImagePrivacy.Mode.ALL)!!
        val e = ExifInterface(out.path)
        assertNull(e.getAttribute(ExifInterface.TAG_GPS_LONGITUDE)); assertNull(e.getAttribute(ExifInterface.TAG_MAKE)); assertNull(e.getAttribute(ExifInterface.TAG_MODEL))
        val again = ImagePrivacy.strip(File(dir, "p.jpg"), ImagePrivacy.Mode.ALL)!!
        assertEquals("p - private (2).jpg", again.name)
    }

    @Test fun nonJpegIsRefused() {
        val f = File(dir, "a.png").apply { writeText("x") }
        assertFalse(ImagePrivacy.isJpeg(f.name)); assertNull(ImagePrivacy.strip(f, ImagePrivacy.Mode.ALL))
        assertTrue(ImagePrivacy.isJpeg("X.JPEG"))
    }
}

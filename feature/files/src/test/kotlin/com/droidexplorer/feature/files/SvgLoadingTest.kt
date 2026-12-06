package com.droidexplorer.feature.files

import androidx.test.ext.junit.runners.AndroidJUnit4
import java.io.File
import java.nio.file.Files
import org.junit.After
import org.junit.Assert.assertEquals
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
class SvgLoadingTest {
    private lateinit var dir: File

    @Before fun setUp() { dir = Files.createTempDirectory("svg").toFile() }
    @After fun tearDown() { dir.deleteRecursively() }

    @Test fun anSvgIsDrawnAtItsOwnProportions() {
        val f = File(dir, "a.svg").apply {
            writeText("""<svg xmlns="http://www.w3.org/2000/svg" width="200" height="100" viewBox="0 0 200 100"><rect width="200" height="100" fill="red"/></svg>""")
        }
        val img = ImageLoading.load(f.path)
        assertNotNull(img)
        assertEquals(200, img!!.width)
        assertEquals(100, img.height)
        assertEquals(2 * img.bitmap.height, img.bitmap.width)
        assertTrue(ImageLoading.isViewable("x.SVG"))
    }

    @Test fun brokenSvgGivesNull() {
        val f = File(dir, "b.svg").apply { writeText("not xml at all") }
        assertNull(ImageLoading.load(f.path))
    }

    @Test fun gifAndWebpMayAnimateOtherFormatsNot() {
        assertTrue(ImageLoading.canAnimate("a.gif"))
        assertTrue(ImageLoading.canAnimate("a.WEBP"))
        assertEquals(false, ImageLoading.canAnimate("a.png"))
    }
}
